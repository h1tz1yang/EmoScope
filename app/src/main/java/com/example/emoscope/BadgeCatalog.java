package com.example.emoscope;

import java.util.ArrayList;
import java.util.List;

/**
 * 成长页徽章规则。
 *
 * <p>保持为纯 Java 类，避免把成就条件继续散落在 Fragment 中，便于测试和后续调整。</p>
 */
public final class BadgeCatalog {

    public static final int TOTAL_BADGE_COUNT = 12;

    private BadgeCatalog() {
    }

    public static List<Badge> unlockedBadges(Progress progress) {
        return catalog(progress, false);
    }

    public static List<Badge> allBadges() {
        return catalog(null, true);
    }

    private static List<Badge> catalog(Progress progress, boolean includeLocked) {
        List<Badge> badges = new ArrayList<>();

        badges.add(new Badge("心镜启程", "已开启你的私人情绪空间"));
        badges.add(new Badge("安全守护", "本地保存，先保护自己的记录"));
        badges.add(new Badge("感受命名", "允许每一种情绪被看见"));
        badges.add(new Badge("自我陪伴", "从今天开始，把注意力还给自己"));

        if (includeLocked || progress.totalRecords >= 1) {
            badges.add(new Badge("第一次记录", "完成 1 条情绪记录"));
        }
        if (includeLocked || progress.totalRecords >= 3) {
            badges.add(new Badge("记录成形", "累计 3 条记录"));
        }
        if (includeLocked || progress.streakDays >= 2) {
            badges.add(new Badge("连续两天", "连续 2 天照顾自己的情绪"));
        }
        if (includeLocked || progress.streakDays >= 5) {
            badges.add(new Badge("一周节奏", "连续 5 天记录，已经形成节奏"));
        }
        if (includeLocked || progress.journalCount >= 1) {
            badges.add(new Badge("日记起步", "写下 1 篇情绪日记"));
        }
        if (includeLocked || progress.meditationCount >= 1) {
            badges.add(new Badge("正念初体验", "完成 1 次正念冥想"));
        }
        if (includeLocked || progress.gratitudeDays >= 1) {
            badges.add(new Badge("感恩练习", "写下 1 次感恩清单"));
        }
        if (includeLocked || progress.exploredMethodCount() >= 2) {
            badges.add(new Badge("多方式探索", "尝试过至少 2 种记录方式"));
        }

        return badges;
    }

    public static final class Badge {
        public final String name;
        public final String description;

        public Badge(String name, String description) {
            this.name = name;
            this.description = description;
        }
    }

    public static final class Progress {
        public final int totalRecords;
        public final int manualCount;
        public final int journalCount;
        public final int meditationCount;
        public final int gratitudeDays;
        public final int streakDays;

        public Progress(
                int totalRecords,
                int manualCount,
                int journalCount,
                int meditationCount,
                int gratitudeDays,
                int streakDays
        ) {
            this.totalRecords = Math.max(0, totalRecords);
            this.manualCount = Math.max(0, manualCount);
            this.journalCount = Math.max(0, journalCount);
            this.meditationCount = Math.max(0, meditationCount);
            this.gratitudeDays = Math.max(0, gratitudeDays);
            this.streakDays = Math.max(0, streakDays);
        }

        private int exploredMethodCount() {
            int count = 0;
            if (manualCount > 0) count++;
            if (journalCount > 0) count++;
            if (meditationCount > 0) count++;
            if (gratitudeDays > 0) count++;
            return count;
        }
    }
}
