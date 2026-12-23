package com.example.emoscope;

/** Supplies the level-card copy for a user's current growth stage. */
public final class GrowthJourneyMessage {

    public final String badge;
    public final String title;
    public final String progress;

    private GrowthJourneyMessage(String badge, String title, String progress) {
        this.badge = badge;
        this.title = title;
        this.progress = progress;
    }

    public static GrowthJourneyMessage forRecords(int recordCount, int level,
                                                   String levelName, int nextThreshold,
                                                   int recordsNeeded) {
        if (recordCount <= 0) {
            return new GrowthJourneyMessage("开始", "从一次记录开始",
                    "想记的时候，写几句就好");
        }

        String progress = recordsNeeded > 0
                ? "已记录 " + recordCount + "/" + nextThreshold + " 条，再记 " + recordsNeeded + " 条升级"
                : "已记录 " + recordCount + " 条，已达最高等级";
        return new GrowthJourneyMessage("Lv" + (level + 1), levelName, progress);
    }

    public static String emptyJournalPreview() {
        return "写下此刻";
    }
}
