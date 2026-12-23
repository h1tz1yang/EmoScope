package com.example.emoscope.controllers;

/** Main-thread gate for final results that arrive before the finger is lifted. */
public final class VoiceResultGate {
    private boolean held;
    private Runnable pending;

    public void hold() { held = true; pending = null; }
    public void complete(Runnable result) {
        if (held) pending = result;
        else result.run();
    }
    public void release() {
        Runnable result = pending;
        cancel();
        if (result != null) result.run();
    }
    public void cancel() { held = false; pending = null; }
}
