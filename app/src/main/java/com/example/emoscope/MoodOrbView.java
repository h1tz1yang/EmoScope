package com.example.emoscope;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** The same flower is used without a label in the breathing card. */
public final class MoodOrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator motion = ValueAnimator.ofFloat(0, 1);
    private final ValueAnimator tint = new ValueAnimator();
    private final boolean night;
    private final float dp, sp;
    private final int ink;
    private float phase, radius;
    private int color, target;
    private String label, reference;
    private boolean visible;

    public MoodOrbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        night = (getResources().getConfiguration().uiMode & 48) == 32;
        dp = getResources().getDisplayMetrics().density;
        sp = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                16, getResources().getDisplayMetrics()) / 16;
        color = target = MoodSpectrumPolicy.color(50, night);
        ink = context.getColor(R.color.glass_ink);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFontFeatureSettings("tnum");
        motion.setDuration(18000);
        motion.setInterpolator(new LinearInterpolator());
        motion.setRepeatCount(ValueAnimator.INFINITE);
        motion.addUpdateListener(a -> {
            phase = a.getAnimatedFraction();
            invalidate();
        });
        tint.setIntValues(color, color);
        tint.setEvaluator(new android.animation.ArgbEvaluator());
        tint.setDuration(240);
        tint.addUpdateListener(a -> {
            color = (int) a.getAnimatedValue();
            invalidate();
        });
    }

    public void setMood(MoodSpectrumPolicy mood) {
        label = getResources().getStringArray(R.array.tidal_bands)[mood.band];
        reference = getResources().getString(R.string.tidal_score, mood.score);
        setContentDescription(label + " " + reference);
        target = night ? mood.dark : mood.light;
        tint.cancel();
        if (visible && enabled()) {
            tint.setIntValues(color, target);
            tint.start();
        } else color = target;
        invalidate();
    }

    private boolean enabled() {
        return android.os.Build.VERSION.SDK_INT >= 26 ? ValueAnimator.areAnimatorsEnabled()
                : android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0;
    }

    @Override public void onVisibilityAggregated(boolean shown) {
        super.onVisibilityAggregated(shown);
        visible = shown;
        if (shown && enabled()) {
            if (!motion.isStarted()) motion.start();
        } else stop();
    }

    private void stop() {
        motion.cancel();
        tint.cancel();
        color = target;
    }

    @Override protected void onDetachedFromWindow() {
        visible = false;
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int w, int h) {
        int width = resolveSize((int) (340 * dp), w);
        int height = (int) Math.min(width, 282 * dp);
        setMeasuredDimension(width, resolveSize(height, h));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        radius = Math.min(w, h) * .49f;
        if (radius > 0) paint.setShader(new RadialGradient(0, 0, radius,
                new int[]{0xffffffff, 0x85ffffff, 0x00ffffff}, new float[]{0,.52f,1}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        c.translate(getWidth() * .5f, getHeight() * .5f);
        float r = radius * (.94f + .045f * (float) Math.sin(phase * 6 * Math.PI));
        text.setColor(color);
        text.setAlpha(night ? 20 : 24);
        c.drawCircle(0, 0, radius, text);
        for (int layer = 0; layer < 3; layer++) {
            c.save();
            c.rotate(phase * (layer == 1 ? -90 : 90) + layer * 19);
            text.setColor(layer == 1 ? MoodSpectrumPolicy.color(24, night) : color);
            text.setAlpha(layer == 1 ? 44 : 56);
            float scale = 1 - layer * .10f;
            c.scale(scale, scale);
            for (int i = 0; i < 8; i++) {
                c.rotate(45);
                c.drawOval(-r * .43f, -r, r * .43f, r * .40f, text);
            }
            c.restore();
        }
        paint.setAlpha(night ? 80 : 190);
        c.drawCircle(0, 0, r, paint);
        if (label == null) return;
        text.setColor(night ? 0xf0163144 : 0xeaffffff);
        c.drawCircle(0, 0, r * .53f, text);
        text.setColor(ink);
        text.setFakeBoldText(true);
        text.setTextSize(Math.min(23 * sp, r * .218f));
        c.drawText(label, 0, 0, text);
        text.setFakeBoldText(false);
        text.setTextSize(Math.min(14 * sp, r * .15f));
        c.drawText(reference, 0, r * .245f, text);
    }
}
