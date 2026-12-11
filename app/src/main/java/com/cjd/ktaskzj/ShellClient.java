package com.cjd.ktaskzj;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The app side of {@link ShellProtocol}: one conversation with a
 * privileged helper (root or Shizuku — the transport differs,
 * the conversation is the same).
 *
 * Not thread-safe on purpose: commands are strictly
 * request/response, so callers serialize through the backend,
 * which synchronizes its calls.
 */
public final class ShellClient {

    private final DataInputStream in;
    private final DataOutputStream out;
    private volatile boolean broken;
    private final long execTimeoutMs;
    private final long pingTimeoutMs;

    public ShellClient(InputStream rawIn, OutputStream rawOut) throws IOException {
        this(rawIn, rawOut, 75000, 15000);
    }

    /** Timeouts are a constructor seam for the desktop proof.
     *  A helper that stops answering must fail the call, not
     *  hang the screen forever: each call fails when it
     *  outlives its budget (the server itself caps
     *  one command at 60 seconds, so 75 leaves it room). */
    public ShellClient(InputStream rawIn, OutputStream rawOut,
                       long execTimeoutMs, long pingTimeoutMs) throws IOException {
        this.in = new DataInputStream(new BufferedInputStream(rawIn, 64 * 1024));
        this.out = new DataOutputStream(new BufferedOutputStream(rawOut, 64 * 1024));
        this.execTimeoutMs = execTimeoutMs;
        this.pingTimeoutMs = pingTimeoutMs;
        ShellProtocol.readHandshake(this.in);
    }

    /** One request/response exchange, run on a worker so the
     *  caller can give up on it: closing a pipe does not
     *  reliably wake a thread blocked reading it, so the
     *  timeout lives in the caller's join, not in a close.
     *  On timeout the client is broken and closed; the worker
     *  is a daemon left to die with its streams. */
    private interface Exchange<T> {
        T run() throws IOException;
    }

    private <T> T exchange(long timeoutMs, Exchange<T> work) throws IOException {
        final Object[] box = new Object[1];
        final IOException[] failure = new IOException[1];
        Thread worker = new Thread(() -> {
            try {
                box[0] = work.run();
            } catch (IOException e) {
                failure[0] = e;
            } catch (Throwable e) {
                failure[0] = new IOException("The helper answered unexpectedly.");
            }
        }, "ktaskzj-shell-io");
        worker.setDaemon(true);
        worker.start();
        try {
            worker.join(timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            broken = true;
            close();
            throw new IOException("Interrupted while waiting for the helper.");
        }
        if (worker.isAlive()) {
            broken = true;
            close();
            throw new IOException("The helper stopped answering. "
                    + "Check the access setup and try again.");
        }
        if (failure[0] != null) {
            broken = true;
            throw failure[0];
        }
        @SuppressWarnings("unchecked")
        T result = (T) box[0];
        return result;
    }

    public boolean isBroken() {
        return broken;
    }

    /** Proves the helper is alive and answering. */
    public void ping() throws IOException {
        exchange(pingTimeoutMs, () -> {
            out.writeByte(ShellProtocol.CMD_PING);
            out.flush();
            ShellProtocol.readStatus(in);
            return null;
        });
    }

    /** Runs one shell line in the helper and waits for its end. */
    public ShellProtocol.Result exec(String command) throws IOException {
        return exchange(execTimeoutMs, () -> {
            out.writeByte(ShellProtocol.CMD_EXEC);
            out.writeUTF(command);
            out.flush();
            ShellProtocol.readStatus(in);
            int exitCode = in.readInt();
            String output = in.readUTF();
            return new ShellProtocol.Result(exitCode, output);
        });
    }

    public void close() {
        broken = true;
        try { in.close(); } catch (Exception ignored) { }
        try { out.close(); } catch (Exception ignored) { }
    }
}
