package com.example.emoscope;

/** Keeps emergency messaging opt-in at the final SOS action. */
public final class SosActionPolicy {
    static final class Countdown {
        private int seconds = 3;
        int tick() { return seconds < 0 ? -1 : seconds--; }
        void cancel() { seconds = -1; }
    }

    static final class Throttle {
        private long nextAllowed;
        boolean available(long now) { return now >= nextAllowed; }
        void sent(long now) { nextAllowed = now + Constants.SOS_SMS_COOLDOWN_MS; }
    }

    private SosActionPolicy() {
    }

    public static boolean shouldSendEmergencySms(boolean userExplicitlyRequestedSms) {
        return userExplicitlyRequestedSms;
    }
}
