package com.example.emoscope;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GrowthJourneyMessageTest {

    @Test
    public void givesEmptyStateAHumanFirstStepInsteadOfLevelGamification() {
        GrowthJourneyMessage message = GrowthJourneyMessage.forRecords(0, 0,
                "情绪观察者", 5, 5);

        assertEquals("开始", message.badge);
        assertEquals("从一次记录开始", message.title);
        assertEquals("想记的时候，写几句就好", message.progress);
    }

    @Test
    public void keepsTheExistingLevelProgressForRecordedJourneys() {
        GrowthJourneyMessage message = GrowthJourneyMessage.forRecords(3, 0,
                "情绪观察者", 5, 2);

        assertEquals("Lv1", message.badge);
        assertEquals("情绪观察者", message.title);
        assertEquals("已记录 3/5 条，再记 2 条升级", message.progress);
    }

    @Test
    public void showsTotalAtHighestLevel() {
        assertEquals("已记录 100 条，已达最高等级",
                GrowthJourneyMessage.forRecords(100, 4, "最高等级", 100, 0).progress);
    }

    @Test
    public void givesTheJournalEntryAShortReadableEmptyInvitation() {
        assertEquals("写下此刻", GrowthJourneyMessage.emptyJournalPreview());
    }
}
