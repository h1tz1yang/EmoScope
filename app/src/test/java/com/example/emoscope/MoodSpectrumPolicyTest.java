package com.example.emoscope;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class MoodSpectrumPolicyTest {
    @Test public void clampsAndPreservesManualSemantics() {
        assertEquals(0, new MoodSpectrumPolicy(-1).score);
        assertEquals(100, new MoodSpectrumPolicy(110).score);
        for (int i = 0; i <= 100; i++) {
            MoodSpectrumPolicy p = new MoodSpectrumPolicy(i);
            assertEquals(4 - Math.min(4, i / 20), p.index);
            assertEquals(Constants.MANUAL_MOOD_LABELS[p.index], p.mood);
            assertEquals(i >= 40, p.positive);
            assertNotEquals(p.light, p.dark);
        }
    }

    @Test public void manualRecordsPreserveExactScoreAndLegacyFallbacks() {
        assertEquals(75, MoodSpectrumPolicy.manualScore("心情: 满足 · 参考 75\n散步", 25));
        assertEquals(50, MoodSpectrumPolicy.manualScore("心情：平静 #休息", 75));
        assertEquals(25, MoodSpectrumPolicy.manualScore("心情: 焦虑", 25));
        assertEquals(75, MoodSpectrumPolicy.manualScore("日记", 75));
        assertEquals(10, MoodSpectrumPolicy.manualScore("心情: 难过 · 参考 999", 25));
    }

    @Test public void readsLegacyAndCurrentReferencesWithOrWithoutMoodPrefix() {
        assertEquals(50, MoodSpectrumPolicy.manualScore("心情: 平静 · 参考 50", 25));
        for (String prefix : Arrays.asList("", "心情: ", "心情：")) {
            assertEquals(50, MoodSpectrumPolicy.manualScore(prefix + "平静（参考 50）", 25));
            assertEquals(47, MoodSpectrumPolicy.manualScore(prefix + "平静（参考 47）\n散步", 25));
        }
        assertEquals(53, MoodSpectrumPolicy.manualScore("心情：平静 · 参考 53", 25));
        assertEquals(50, MoodSpectrumPolicy.manualScore("平静 #休息", 25));
        assertEquals(50, MoodSpectrumPolicy.manualScore("平静（参考 101）", 25));
        assertEquals(25, MoodSpectrumPolicy.manualScore("平静的一天", 25));
    }

    @Test public void formatsOnlyTheGeneratedHeadingOfLegacyRecords() {
        assertEquals("平静（参考 47）\n散步 · 公园",
                MoodSpectrumPolicy.displayManualDetail("心情: 平静 · 参考 47\n散步 · 公园"));
        assertEquals("平静（参考 47）", MoodSpectrumPolicy.displayManualDetail("平静（参考 47）"));
    }

    @Test public void interpolatesPalette() {
        assertEquals(0xff6366f1, MoodSpectrumPolicy.color(0, false));
        assertEquals(0xff2dd4bf, MoodSpectrumPolicy.color(50, false));
        assertEquals(0xfff59e0b, MoodSpectrumPolicy.color(100, false));
    }

    @Test public void aggregatesWithoutSortingAcrossNewYear() {
        assertTrue(MoodSpectrumPolicy.group(Collections.emptyList(), Collections.emptyList()).isEmpty());
        java.util.List<MoodSpectrumPolicy.Day> days = MoodSpectrumPolicy.group(
                Arrays.asList("12-31 12:00", "12-31 15:00", "01-01 12:00"), Arrays.asList(10f, 80f, 50f));
        assertEquals(2, days.size());
        assertEquals(10, days.get(0).min, 0);
        assertEquals(80, days.get(0).max, 0);
        assertEquals(45, days.get(0).avg, 0);
        assertEquals(2, days.get(0).points.size());
    }
}
