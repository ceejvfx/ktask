package com.cjd.ktaskzj;

import com.cjd.ktaskzj.ShellPipeEnds;

// The whole Shizuku surface of K-Task ZJ: connect() opens one
// ShellProtocol conversation over pipes (see ShellShizukuService).
// Everything else — every shell command the app runs — travels
// over that conversation, so this interface never changes when
// the app learns a new command.
interface IShellPipe {
    ShellPipeEnds connect() = 1;

    // Shizuku calls this (transaction 16777114 by convention) when
    // the service should shut down.
    void destroy() = 16777114;
}
