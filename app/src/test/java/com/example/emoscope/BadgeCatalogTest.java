package com.example.emoscope;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class BadgeCatalogTest {

    @Test
    public void grantsFourStarterBadgesToNewUsers() {
        BadgeCatalog.Progress progress = new BadgeCatalog.Progress(
                0, 0, 0, 0, 0, 0);

        List<BadgeCatalog.Badge> badges = BadgeCatalog.unlockedBadges(progress);

        assertEquals(4, badges.size());
        assertEquals("心镜启程", badges.get(0).name);
        assertEquals("已开启你的私人情绪空间", badges.get(0).description);
        assertEquals("安全守护", badges.get(1).name);
        assertEquals("本地保存，先保护自己的记录", badges.get(1).description);
        assertEquals("感受命名", badges.get(2).name);
        assertEquals("允许每一种情绪被看见", badges.get(2).description);
        assertEquals("自我陪伴", badges.get(3).name);
        assertEquals("从今天开始，把注意力还给自己", badges.get(3).description);
        assertEquals(12, BadgeCatalog.TOTAL_BADGE_COUNT);
    }

    @Test
    public void unlocksTheRemainingEightBadgesWithGentlerConditions() {
        BadgeCatalog.Progress progress = new BadgeCatalog.Progress(
                7, 2, 1, 1, 1, 5);

        List<BadgeCatalog.Badge> badges = BadgeCatalog.unlockedBadges(progress);

        assertEquals(12, badges.size());
        assertTrue(containsBadge(badges, "第一次记录", "完成 1 条情绪记录"));
        assertTrue(containsBadge(badges, "记录成形", "累计 3 条记录"));
        assertTrue(containsBadge(badges, "连续两天", "连续 2 天照顾自己的情绪"));
        assertTrue(containsBadge(badges, "一周节奏", "连续 5 天记录，已经形成节奏"));
        assertTrue(containsBadge(badges, "日记起步", "写下 1 篇情绪日记"));
        assertTrue(containsBadge(badges, "正念初体验", "完成 1 次正念冥想"));
        assertTrue(containsBadge(badges, "感恩练习", "写下 1 次感恩清单"));
        assertTrue(containsBadge(badges, "多方式探索", "尝试过至少 2 种记录方式"));
    }

    @Test
    public void doesNotUnlockProgressBadgesBeforeTheirThresholds() {
        BadgeCatalog.Progress progress = new BadgeCatalog.Progress(
                2, 1, 0, 0, 0, 1);

        List<BadgeCatalog.Badge> badges = BadgeCatalog.unlockedBadges(progress);

        assertEquals(5, badges.size());
        assertTrue(containsBadge(badges, "第一次记录", "完成 1 条情绪记录"));
    }

    private static boolean containsBadge(List<BadgeCatalog.Badge> badges, String name, String description) {
        for (BadgeCatalog.Badge badge : badges) {
            if (name.equals(badge.name) && description.equals(badge.description)) {
                return true;
            }
        }
        return false;
    }
}
