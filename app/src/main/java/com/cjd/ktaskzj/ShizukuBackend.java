package com.cjd.ktaskzj;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

import rikka.shizuku.Shizuku;

/**
 * The SHIZUKU backend: binds {@link ShellShizukuService} as a
 * Shizuku user service (it runs inside Shizuku's shell process),
 * opens one {@link ShellProtocol} conversation over the pipes the
 * service hands back, and speaks it through {@link ShellClient} —
 * exactly like the root backend, only the transport differs.
 *
 * Android-only. Connecting can block (binding takes a moment), so
 * every call happens off the main thread in practice.
 */
public final class ShizukuBackend implements PrivBackend {

    /** Bump when ShellShizukuService changes, so Shizuku replaces
     *  a stale running copy with the new one. */
    private static final int SERVICE_VERSION = 1;

    private final Context appContext;
    private Shizuku.UserServiceArgs args;
    private ServiceConnection connection;
    private IShellPipe service;
    private ShellClient client;
    private ShellPipeEnds ends;
    private volatile boolean binderGone = false;

    private final Shizuku.OnBinderDeadListener deadListener = () -> {
        binderGone = true;
        closeQuietly();
    };

    public ShizukuBackend(Context context) {
        this.appContext = context.getApplicationContext();
    }

    private synchronized ShellClient client() throws IOException {
        if (client != null && !client.isBroken() && !binderGone) return client;
        closeQuietly();
        binderGone = false;

        if (!Shizuku.pingBinder()) {
            throw new IOException("Shizuku is not running. Open the Shizuku app, "
                    + "start it, then come back and try again.");
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            throw new IOException("K-Task ZJ needs Shizuku's permission first. "
                    + "Tap Shizuku on the access screen and choose Allow.");
        }

        args = new Shizuku.UserServiceArgs(
                new ComponentName(appContext, ShellShizukuService.class))
                .daemon(false)
                .debuggable(false)
                .processNameSuffix("priv")
                .version(SERVICE_VERSION);

        final java.util.concurrent.CountDownLatch latch =
                new java.util.concurrent.CountDownLatch(1);
        final IBinder[] binderBox = new IBinder[1];
        connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                binderBox[0] = binder;
                latch.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                binderGone = true;
            }
        };
        Shizuku.addBinderDeadListener(deadListener);
        Shizuku.bindUserService(args, connection);
        try {
            if (!latch.await(20, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IOException("Shizuku did not answer in time. Please try again.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Connecting to Shizuku was interrupted.");
        }
        if (binderBox[0] == null) {
            throw new IOException("Shizuku could not start the helper. Please try again.");
        }
        service = IShellPipe.Stub.asInterface(binderBox[0]);
        if (service == null) {
            throw new IOException("Shizuku could not start the helper. Please try again.");
        }
        try {
            ends = service.connect();
            if (ends == null || ends.readEnd == null || ends.writeEnd == null) {
                throw new IOException("The Shizuku helper did not open its pipes.");
            }
            ParcelFileDescriptor readEnd = ends.readEnd;
            ParcelFileDescriptor writeEnd = ends.writeEnd;
            client = new ShellClient(
                    new FileInputStream(readEnd.getFileDescriptor()),
                    new FileOutputStream(writeEnd.getFileDescriptor()));
            client.ping();
        } catch (IOException e) {
            closeQuietly();
            throw e;
        } catch (Exception e) {
            closeQuietly();
            throw new IOException("The Shizuku helper could not be reached.", e);
        }
        return client;
    }

    private synchronized void closeQuietly() {
        if (client != null) {
            try { client.close(); } catch (Exception ignored) { }
            client = null;
        }
        if (ends != null) {
            try { if (ends.readEnd != null) ends.readEnd.close(); } catch (Exception ignored) { }
            try { if (ends.writeEnd != null) ends.writeEnd.close(); } catch (Exception ignored) { }
            ends = null;
        }
        service = null;
        if (connection != null && args != null) {
            try { Shizuku.unbindUserService(args, connection, true); } catch (Exception ignored) { }
        }
        connection = null;
        try { Shizuku.removeBinderDeadListener(deadListener); } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------
    // PrivBackend — everything delegates to the live conversation.
    // ------------------------------------------------------------------

    @Override
    public synchronized ShellProtocol.Result exec(String command) throws IOException {
        return client().exec(command);
    }

    @Override
    public void ping() throws IOException {
        client().ping();
    }

    @Override
    public void close() {
        closeQuietly();
    }
}
