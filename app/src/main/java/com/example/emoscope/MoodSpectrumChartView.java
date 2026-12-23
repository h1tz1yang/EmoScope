package com.example.emoscope;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import java.util.List;

public final class MoodSpectrumChartView extends View {
    private final List<MoodSpectrumPolicy.Day> days;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final boolean night;
    private final int ink, rule, panel;
    private LinearGradient gradient;

    public MoodSpectrumChartView(Context context, List<String> dates, List<Float> scores) {
        super(context);
        days = MoodSpectrumPolicy.group(dates, scores);
        dp = getResources().getDisplayMetrics().density;
        night = (getResources().getConfiguration().uiMode & 48) == 32;
        ink = context.getColor(R.color.glass_ink_soft);
        rule = context.getColor(R.color.glass_stroke);
        panel = context.getColor(R.color.glass_panel);
        p.setTextSize(Math.min(16 * dp, 12 * getResources().getDisplayMetrics().scaledDensity));
        p.setTextAlign(Paint.Align.CENTER);
        p.setFontFeatureSettings("tnum");
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        gradient = new LinearGradient(0, 18 * dp, 0, h - 36 * dp,
                new int[]{MoodSpectrumPolicy.color(100, night), MoodSpectrumPolicy.color(50, night),
                        MoodSpectrumPolicy.color(0, night)}, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        if (days.isEmpty()) return;
        float top = 18 * dp, height = getHeight() - 54 * dp;
        float step = getWidth() / (float) days.size();
        float radius = Math.min(8 * dp, step * .28f);
        p.setColor(rule);
        p.setStrokeWidth(dp);
        for (int i = 0; i <= 4; i++) {
            float y = top + height * i / 4;
            c.drawLine(0, y, getWidth(), y, p);
        }
        float last = -1;
        for (int i = 0; i < days.size(); i++) {
            MoodSpectrumPolicy.Day day = days.get(i);
            float x = (i + .5f) * step;
            float high = top + height * (1 - day.max / 100);
            float low = top + height * (1 - day.min / 100);
            p.setShader(gradient);
            p.setAlpha(190);
            c.drawRoundRect(x - radius, high - radius, x + radius, low + radius, radius, radius, p);
            p.setShader(null);
            for (float value : day.points) {
                float y = top + height * (1 - value / 100);
                p.setColor(ink);
                c.drawCircle(x, y, radius * .61f, p);
                p.setColor(MoodSpectrumPolicy.color(Math.round(value), night));
                c.drawCircle(x, y, radius * .45f, p);
            }
            p.setColor(panel);
            c.drawCircle(x, top + height * (1 - day.avg / 100), radius * .36f, p);
            float half = p.measureText(day.date) / 2;
            float center = Math.max(half, Math.min(getWidth() - half, x));
            if (center - half >= last) {
                p.setColor(ink);
                c.drawText(day.date, center, getHeight() - 10 * dp, p);
                last = center + half + 5 * dp;
            }
        }
    }
}
