package com.example.emoscope;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RppgAnalyzerTest {

    @Test
    public void estimatesBpmFromStableGreenChannelWave() {
        RppgAnalyzer analyzer = new RppgAnalyzer();
        addSinusoidalSamples(analyzer, 72f, 18, 15f);

        RppgAnalyzer.RppgResult result = analyzer.process();

        assertTrue(result.hasBpm());
        assertEquals(72f, result.bpm, 8f);
        assertTrue(result.confidence > 0.35f);
        assertTrue(result.signalQuality > 20);
    }

    @Test
    public void doesNotReportBpmForFlatSignal() {
        RppgAnalyzer analyzer = new RppgAnalyzer();
        long timestamp = 0;
        for (int i = 0; i < 18 * 15; i++) {
            analyzer.addSample(128f, timestamp);
            timestamp += 1000L / 15L;
        }

        RppgAnalyzer.RppgResult result = analyzer.process();

        assertFalse(result.hasBpm());
        assertTrue(result.hint != null && !result.hint.isEmpty());
    }

    @Test
    public void exposesHrvTextWhenIntervalsAreAvailable() {
        RppgAnalyzer analyzer = new RppgAnalyzer();
        addSinusoidalSamples(analyzer, 80f, 24, 15f);

        RppgAnalyzer.RppgResult result = analyzer.process();

        assertTrue(result.hrvText().contains("SDNN"));
        assertTrue(result.hrvText().contains("RMSSD"));
        assertTrue(result.summaryText().contains("心率"));
        assertTrue(result.summaryText().contains("置信度"));
    }

    private static void addSinusoidalSamples(RppgAnalyzer analyzer, float bpm,
                                             int seconds, float sampleRate) {
        long timestamp = 0;
        int totalSamples = (int) (seconds * sampleRate);
        double frequencyHz = bpm / 60.0;
        for (int i = 0; i < totalSamples; i++) {
            double t = i / sampleRate;
            float green = (float) (128.0
                    + 8.0 * Math.sin(2.0 * Math.PI * frequencyHz * t)
                    + 1.2 * Math.sin(2.0 * Math.PI * 0.25 * t));
            analyzer.addSample(green, timestamp);
            timestamp += (long) (1000f / sampleRate);
        }
    }
}
