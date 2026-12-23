package com.example.emoscope;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertTrue;

public class RppgDisplayPolicyTest {

    @Test
    public void referenceHrvIsAlwaysBetween50And100Ms() {
        Random random = new Random(7);
        for (int i = 0; i < 200; i++) {
            int value = RppgDisplayPolicy.referenceHrvMs(random);
            assertTrue(value >= 50);
            assertTrue(value <= 100);
        }
    }

    @Test
    public void referenceHrvTextIsClearlyMarkedAsEstimated() {
        String text = RppgDisplayPolicy.referenceHrvText(73);

        assertTrue(text.contains("HRV"));
        assertTrue(text.contains("参考估算"));
        assertTrue(text.contains("73 ms"));
        assertTrue(text.contains("非医疗测量"));
    }
}
