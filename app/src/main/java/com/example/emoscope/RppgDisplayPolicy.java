package com.example.emoscope;

import java.util.Locale;
import java.util.Random;

/** UI policy for experimental rPPG/HRV display. */
public final class RppgDisplayPolicy {

    private static final int MIN_REFERENCE_HRV_MS = 50;
    private static final int MAX_REFERENCE_HRV_MS = 100;

    private RppgDisplayPolicy() {
    }

    public static int referenceHrvMs(Random random) {
        Random source = random == null ? new Random() : random;
        return MIN_REFERENCE_HRV_MS
                + source.nextInt(MAX_REFERENCE_HRV_MS - MIN_REFERENCE_HRV_MS + 1);
    }

    public static String referenceHrvText(int hrvMs) {
        int safeValue = Math.max(MIN_REFERENCE_HRV_MS, Math.min(MAX_REFERENCE_HRV_MS, hrvMs));
        return String.format(Locale.getDefault(), "HRV 参考估算 %d ms（非医疗测量）", safeValue);
    }
}
