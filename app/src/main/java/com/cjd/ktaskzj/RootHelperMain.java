package com.cjd.ktaskzj;

import java.io.IOException;

/**
 * Entry point of the root helper process. RootBackend starts
 * this class with app_process under `su`; it serves
 * {@link ShellProtocol} over stdin/stdout until the app closes
 * the streams.
 *
 * Plain Java only — no Android classes — because app_process
 * gives us a bare JVM, and because the desktop proof runs this
 * exact class as a subprocess to test the whole root path.
 */
public final class RootHelperMain {

    private RootHelperMain() {
    }

    public static void main(String[] args) {
        try {
            new ShellServer().serve(System.in, System.out);
        } catch (IOException ignored) {
            // The app closed the pipe; nothing more to do.
        }
        System.exit(0);
    }
}
