package com.cjd.ktaskzj;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * The helper side of {@link ShellProtocol}: runs shell lines
 * with {@code /system/bin/sh} and reports how each one ended.
 *
 * Pure Java — it runs inside the root helper process, inside the
 * Shizuku service process, and on a desktop JVM in the proof.
 *
 * Safety: this server only ever receives commands from K-Task ZJ
 * itself, and K-Task ZJ only builds them from package names the
 * user picked in the app list (package names are validated
 * before they ever reach a command). As a second line of
 * defence, the server refuses any command line containing
 * characters a package name can never contain.
 */
public final class ShellServer {

    private static final long COMMAND_TIMEOUT_SECONDS = 60;

    /** Serves until the app side closes the streams. Always
     *  writes the handshake first. */
    public void serve(InputStream rawIn, OutputStream rawOut) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn, 64 * 1024));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(rawOut, 64 * 1024));
        out.writeInt(ShellProtocol.MAGIC);
        out.writeInt(ShellProtocol.VERSION);
        out.flush();
        try {
            while (true) {
                byte cmd = in.readByte();
                switch (cmd) {
                    case ShellProtocol.CMD_EXEC:
                        doExec(in, out);
                        break;
                    case ShellProtocol.CMD_PING:
                        ShellProtocol.writeStatus(out, null);
                        break;
                    default:
                        ShellProtocol.writeStatus(out, "Unknown command.");
                        break;
                }
            }
        } catch (IOException closed) {
            // The app went away (or was killed). Nothing to clean
            // up: every command is self-contained.
        }
    }

    private void doExec(DataInputStream in, DataOutputStream out) throws IOException {
        String command = in.readUTF();
        if (!isSafeCommand(command)) {
            ShellProtocol.writeStatus(out, "That command is not allowed.");
            return;
        }
        ShellProtocol.Result result;
        try {
            result = run(command);
        } catch (Exception e) {
            ShellProtocol.writeStatus(out, "The command could not be run.");
            return;
        }
        ShellProtocol.writeStatus(out, null);
        out.writeInt(result.exitCode);
        out.writeUTF(result.output);
        out.flush();
    }

    /** Runs one shell line, draining its combined output while it
     *  runs so a full pipe can never deadlock it. */
    static ShellProtocol.Result run(String command) throws IOException, InterruptedException {
        // On the phone the shell is /system/bin/sh; the desktop
        // proof points the property at the desktop's own shell.
        String shell = System.getProperty("ktaskzj.shell", "/system/bin/sh");
        Process process = new ProcessBuilder(shell, "-c", command)
                .redirectErrorStream(true)
                .start();
        StringBuilder sb = new StringBuilder();
        Thread drain = new Thread(() -> {
            try (InputStream in = process.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    synchronized (sb) {
                        if (sb.length() < ShellProtocol.MAX_OUTPUT) {
                            sb.append(new String(buf, 0,
                                    Math.min(n, ShellProtocol.MAX_OUTPUT - sb.length()),
                                    StandardCharsets.UTF_8));
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        });
        drain.setDaemon(true);
        drain.start();
        if (!process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            drain.join(1000);
            synchronized (sb) {
                return new ShellProtocol.Result(-1, sb.toString());
            }
        }
        drain.join(1000);
        synchronized (sb) {
            return new ShellProtocol.Result(process.exitValue(), sb.toString());
        }
    }

    /**
     * The commands K-Task ZJ sends are built from package names
     * and fixed words only. Anything with shell punctuation that
     * a package name cannot contain is refused outright.
     */
    static boolean isSafeCommand(String command) {
        if (command == null || command.isEmpty() || command.length() > 512) return false;
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-' || c == ' '
                    || c == '/' || c == '#';
            if (!ok) return false;
        }
        return true;
    }
}
