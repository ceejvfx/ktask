package com.cjd.ktaskzj;

import java.io.IOException;

/**
 * One way of running shell commands with more rights than a
 * normal app has — the rights `am force-stop` needs. Two
 * implementations:
 *
 *   - {@link RootBackend} — a helper process running as root.
 *   - {@link ShizukuBackend} — a helper service inside Shizuku's
 *     shell process.
 *
 * Both speak {@link ShellProtocol} through a {@link ShellClient};
 * only the transport differs. Implementations serialize their
 * calls; every call can block, so callers stay off the main
 * thread.
 */
public interface PrivBackend {

    /** Runs one shell line and reports how it ended. */
    ShellProtocol.Result exec(String command) throws IOException;

    /** Proves the helper is alive and answering. */
    void ping() throws IOException;

    /** Lets the helper go. Safe to call more than once. */
    void close();
}
