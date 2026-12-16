package com.fire17.genie;

// Worker -> app. One kind of event: a plain-text copy (<= 64 KiB UTF-8, non-empty, no NUL) + its IS_SENSITIVE flag.
// oneway: the worker never blocks on the app; nothing else ever crosses this interface.
oneway interface IGenieClipCallback {
    void onClip(String text, long createdMs, boolean sensitive) = 1;
}
