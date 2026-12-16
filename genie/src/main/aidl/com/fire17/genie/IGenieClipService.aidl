package com.fire17.genie;

import com.fire17.genie.IGenieClipCallback;

// App -> Shizuku UserService (ShizukuClipService, shell UID 2000). Deliberately narrow: no images,
// URIs, files, shell commands or network. start() is the only way to receive onClip.
interface IGenieClipService {
    // Called by the Shizuku server on unbindUserService(remove=true); id fixed by Shizuku (transaction 16777115).
    void destroy() = 16777114;

    boolean ping() = 1;
    void start(IGenieClipCallback cb) = 2;
    void stop() = 3;
}
