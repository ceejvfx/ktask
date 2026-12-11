package com.cjd.ktaskzj;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * The wire protocol between K-Task ZJ and its privileged helper.
 *
 * Putting an app to sleep means running `am force-stop`, which a
 * normal app may not do to other apps. Two helpers can:
 *
 *   - ROOT: a tiny helper process started through `su`, running
 *     this app's own code as root (see RootHelperMain).
 *   - SHIZUKU: a small service inside the Shizuku shell process
 *     (see ShellShizukuService), reached through two pipes.
 *
 * Both helpers run {@link ShellServer}, which speaks this
 * protocol over a pair of byte streams. The app side speaks it
 * through {@link ShellClient}. The protocol is plain Java on
 * purpose: the exact same classes run in the app, in the helper
 * processes, and in the desktop proof.
 *
 * Shape of the conversation (strictly request / response):
 *
 *   helper -> app : int MAGIC, int VERSION          (once, at start)
 *   app -> helper : byte command, then its arguments
 *   helper -> app : byte status (0 = fine, 1 = error + UTF message)
 *                   then the command's answer
 *
 * The one real command runs a shell line in the helper's process
 * and answers with its exit code and whatever it printed
 * (stdout and stderr together, capped so a chatty command cannot
 * flood the pipe).
 */
public final class ShellProtocol {

    public static final int MAGIC = 0x4B545A31; // "KTZ1"
    public static final int VERSION = 1;

    public static final byte CMD_EXEC = 1;
    public static final byte CMD_PING = 2;

    public static final byte STATUS_OK = 0;
    public static final byte STATUS_ERROR = 1;

    /** A command's combined output is capped at this many bytes. */
    public static final int MAX_OUTPUT = 64 * 1024;

    private ShellProtocol() {
    }

    /** One finished command: its exit code and combined output. */
    public static final class Result {
        public final int exitCode;
        public final String output;

        public Result(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output == null ? "" : output;
        }

        /** The output trimmed of trailing newlines, for checks. */
        public String trimmed() {
            return output.trim();
        }
    }

    /** Reads the helper's handshake, skipping any noise bytes that
     *  a process launcher may have printed before the helper
     *  started. */
    public static void readHandshake(DataInputStream in) throws IOException {
        int matched = 0;
        byte[] magicBytes = {
                (byte) (MAGIC >>> 24), (byte) (MAGIC >>> 16),
                (byte) (MAGIC >>> 8), (byte) MAGIC};
        int scanned = 0;
        while (matched < 4) {
            int b = in.read();
            if (b < 0) throw new IOException("The helper closed before it started.");
            scanned++;
            if (scanned > 8192) {
                throw new IOException("The helper did not answer in the expected way.");
            }
            if (b == (magicBytes[matched] & 0xFF)) {
                matched++;
            } else {
                matched = (b == (magicBytes[0] & 0xFF)) ? 1 : 0;
            }
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IOException("The helper speaks a different protocol version.");
        }
    }

    /** Writes a status byte; on error, follows it with the message. */
    public static void writeStatus(DataOutputStream out, String error) throws IOException {
        if (error == null) {
            out.writeByte(STATUS_OK);
        } else {
            out.writeByte(STATUS_ERROR);
            out.writeUTF(error);
        }
        out.flush();
    }

    /** Reads a status byte; throws with the helper's message on error. */
    public static void readStatus(DataInputStream in) throws IOException {
        byte status = in.readByte();
        if (status == STATUS_ERROR) {
            String message = in.readUTF();
            throw new IOException(message);
        }
        if (status != STATUS_OK) {
            throw new IOException("The helper answered in an unexpected way.");
        }
    }
}
