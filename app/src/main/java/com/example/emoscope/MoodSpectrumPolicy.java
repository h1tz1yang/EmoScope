package com.example.emoscope;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** UI-independent scale. Input samples are chronological, like the line chart. */
public final class MoodSpectrumPolicy {
    private static final int[] MOODS = {4, 3, 2, 1, 0};
    private static final int[] DAY = {0xff6366f1, 0xff38bdf8, 0xff2dd4bf, 0xff97d896, 0xfff59e0b};
    private static final int[] NIGHT = {0xff898bff, 0xff58caff, 0xff45e5cc, 0xffb7eba1, 0xffffbb46};
    public final int score, band, index, light, dark;
    public final String mood;
    public final boolean positive;

    public MoodSpectrumPolicy(int progress) {
        score = Math.max(0, Math.min(100, progress));
        band = Math.min(4, score / 20);
        index = MOODS[band];
        mood = Constants.MANUAL_MOOD_LABELS[index];
        positive = MoodSelectionPolicy.isPositiveMood(index);
        light = color(score, false);
        dark = color(score, true);
    }

    /** Only reformat a generated heading. Keep the original notes and stored text intact. */
    static String displayManualDetail(String detail) {
        return detail.replaceFirst("^心情[:：] *([^\\s]+) · 参考 (\\d+)(?=\\r?\\n|$)", "$1（参考 $2）");
    }

    /** Older records only carry a label. Slider entries also retain the exact reference. */
    public static int manualScore(String detail, int fallback) {
        if (detail == null) return fallback;
        String first = detail.split("\n", 2)[0].trim();
        boolean prefixed = first.startsWith("心情:") || first.startsWith("心情：");
        if (prefixed) first = first.substring(3).trim();
        for (int band = 0; band < MOODS.length; band++) {
            String mood = Constants.MANUAL_MOOD_LABELS[MOODS[band]];
            if (!first.startsWith(mood)) continue;
            String suffix = first.substring(mood.length());
            String reference = null;
            if (suffix.startsWith(" · 参考 ")) {
                reference = suffix.substring(" · 参考 ".length());
            } else if (suffix.startsWith("（参考 ") && suffix.endsWith("）")) {
                reference = suffix.substring("（参考 ".length(), suffix.length() - 1);
            } else if (!prefixed && !suffix.isEmpty() && !suffix.startsWith(" #")) {
                return fallback;
            }
            if (reference != null) {
                try {
                    int value = Integer.parseInt(reference);
                    if (value >= 0 && value <= 100) return value;
                } catch (NumberFormatException ignored) {
                    // Use the band midpoint for an incomplete imported reference.
                }
            }
            return band * 20 + 10;
        }
        return fallback;
    }

    public static int color(int score, boolean night) {
        int[] palette = night ? NIGHT : DAY;
        int p = Math.max(0, Math.min(100, score));
        int i = Math.min(3, p / 25);
        int result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = (palette[i] >> shift) & 255;
            int b = (palette[i + 1] >> shift) & 255;
            result |= (a + (b - a) * (p - i * 25) / 25) << shift;
        }
        return result;
    }

    public static final class Day {
        public final String date;
        public final List<Float> points = new ArrayList<>();
        public float min = 100, max, avg;
        private Day(String date) { this.date = date; }
        private void add(float value) {
            points.add(value);
            min = Math.min(min, value);
            max = Math.max(max, value);
            avg += (value - avg) / points.size();
        }
    }

    public static List<Day> group(List<String> dates, List<Float> scores) {
        Map<String, Day> days = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(dates.size(), scores.size()); i++) {
            String date = dates.get(i);
            if (date == null || scores.get(i) == null || !Float.isFinite(scores.get(i))) continue;
            String key = date.split(" ", 2)[0];
            days.computeIfAbsent(key, Day::new).add(Math.max(0, Math.min(100, scores.get(i))));
        }
        return new ArrayList<>(days.values());
    }
}
