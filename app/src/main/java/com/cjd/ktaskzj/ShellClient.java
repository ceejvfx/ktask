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

    public ShellClient(InputStream rawIn, OutputStream rawOut) throws IOException {
        this.in = new DataInputStream(new BufferedInputStream(rawIn, 64 * 1024));
        this.out = new DataOutputStream(new BufferedOutputStream(rawOut, 64 * 1024));
        ShellProtocol.readHandshake(this.in);
    }

    public boolean isBroken() {
        return broken;
    }

    /** Proves the helper is alive and answering. */
    public void ping() throws IOException {
        try {
            out.writeByte(ShellProtocol.CMD_PING);
            out.flush();
            ShellProtocol.readStatus(in);
        } catch (IOException e) {
            broken = true;
            throw e;
        }
    }

    /** Runs one shell line in the helper and waits for its end. */
    public ShellProtocol.Result exec(String command) throws IOException {
        try {
            out.writeByte(ShellProtocol.CMD_EXEC);
            out.writeUTF(command);
            out.flush();
            ShellProtocol.readStatus(in);
            int exitCode = in.readInt();
            String output = in.readUTF();
            return new ShellProtocol.Result(exitCode, output);
        } catch (IOException e) {
            broken = true;
            throw e;
        }
    }

    public void close() {
        broken = true;
        try { in.close(); } catch (Exception ignored) { }
        try { out.close(); } catch (Exception ignored) { }
    }
}
