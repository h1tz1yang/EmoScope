package com.example.emoscope.fragments;

import org.junit.Test;
import static org.junit.Assert.*;

public class GrowthProgressTest {
    @Test public void emptyHasNoEarnedProgress() {
        assertEquals(0f, GrowthProgress.forRecords(0).ratio, 0f);
    }

    @Test public void thresholdStartsNextLevel() {
        assertEquals(0.8f, GrowthProgress.forRecords(4).ratio, 0.001f);
        GrowthProgress level = GrowthProgress.forRecords(5);
        assertEquals("Lv2", level.message.badge);
        assertEquals(0f, level.ratio, 0f);
        assertEquals(0.4f, GrowthProgress.forRecords(11).ratio, 0.001f);
    }

    @Test public void highestLevelStaysFull() {
        assertEquals(1f, GrowthProgress.forRecords(100).ratio, 0f);
        assertEquals(1f, GrowthProgress.forRecords(101).ratio, 0f);
    }
}
