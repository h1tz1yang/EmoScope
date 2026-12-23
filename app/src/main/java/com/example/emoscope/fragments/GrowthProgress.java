package com.example.emoscope.fragments;

import com.example.emoscope.Constants;
import com.example.emoscope.GrowthJourneyMessage;

/** Progress within the current level. The view applies its own minimum fill width. */
final class GrowthProgress {
    final GrowthJourneyMessage message;
    final float ratio;

    private GrowthProgress(GrowthJourneyMessage message, float ratio) {
        this.message = message;
        this.ratio = ratio;
    }

    static GrowthProgress forRecords(int count) {
        int[] thresholds = Constants.LEVEL_THRESHOLDS;
        int level = 0;
        while (level + 1 < thresholds.length && count >= thresholds[level + 1]) {
            level++;
        }
        int current = thresholds[level];
        int next = level + 1 < thresholds.length ? thresholds[level + 1] : count;
        float ratio = next <= current ? 1f : (float) (count - current) / (next - current);
        return new GrowthProgress(GrowthJourneyMessage.forRecords(count, level,
                Constants.LEVEL_NAMES[level], next, next - count), ratio);
    }
}
