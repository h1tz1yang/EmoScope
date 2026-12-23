package com.example.emoscope.fragments;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.emoscope.AppBrand;
import com.example.emoscope.BadgeCatalog;
import com.example.emoscope.Constants;
import com.example.emoscope.DeepSeekClient;
import com.example.emoscope.EmoDatabaseHelper;
import com.example.emoscope.GrowthInsightSummary;
import com.example.emoscope.GrowthInsightDisplayPolicy;
import com.example.emoscope.GrowthJourneyMessage;
import com.example.emoscope.MainActivity;
import com.example.emoscope.R;
import com.example.emoscope.StreakManager;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 成长页 — AI 今日洞察、情绪日记、正念冥想、感恩清单、AI 周报、成就系统。
 * 每日金句已删除（留存价值低），新增 AI 驱动的个性化洞察。
 */
public class WorkshopFragment extends Fragment {

    private EmoDatabaseHelper dbHelper;
    private java.util.concurrent.ExecutorService executor;
    private static final SimpleDateFormat SDF_DAY = new SimpleDateFormat("MM-dd", Locale.getDefault());

    private TextView tvAiInsight, tvInsightTitle, tvJournalPreview, tvGratitudeContent;
    private View llInsightDetails;
    private TextView tvBadgeSummary, tvReportHint;
    private TextView tvLevelBadge, tvLevelName, tvLevelProgress;
    private TextView tvInsightSample, tvInsightAverage, tvInsightPositive, tvInsightLow, tvInsightHigh;
    private LinearLayout llBadges;
    private com.google.android.material.progressindicator.CircularProgressIndicator levelRing;
    private MaterialCardView btnRefreshInsight, btnWriteJournal, btnEditGratitude;
    private MaterialCardView btnGenerateReport;
    private MaterialCardView btnMeditate3, btnMeditate5, btnMeditate10;
    private MaterialCardView cvAiInsight, cvWeeklyReport, cvLevel;
    private com.example.emoscope.ConfettiView confettiView;
    private View meditationOverlay;
    private android.os.Handler meditationHandler;
    private int lastBadgeCount = 0;

    @Override
    public void onDestroyView() {
        if (meditationOverlay != null && meditationOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) meditationOverlay.getParent()).removeView(meditationOverlay);
        }
        meditationOverlay = null;
        super.onDestroyView();
        if (meditationHandler != null) meditationHandler.removeCallbacksAndMessages(null);
        meditationHandler = null;
    }

    private void postToView(Runnable update) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (isAdded() && getView() != null && !getParentFragmentManager().isStateSaved()) update.run();
        });
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof MainActivity) {
            MainActivity act = (MainActivity) context;
            this.dbHelper = act.getDbHelper();
            this.executor = act.getBackgroundExecutor();
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_workshop, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        bindViews(view);
        view.findViewById(R.id.avatarCare).setOnClickListener(v -> ((MainActivity) requireActivity()).openSettings());
        view.findViewById(R.id.careSos).setOnClickListener(v -> ((MainActivity) requireActivity()).onSOSClicked());
        loadLevel();
        setupAiInsight();
        setupFaceAnalysis();
        setupJournal();
        setupMeditation(view);
        setupGratitude();
        setupWeeklyReport();
        setupBadges();
    }

    private void bindViews(View v) {
        tvAiInsight = v.findViewById(R.id.tvAiInsight);
        tvInsightTitle = v.findViewById(R.id.tvInsightTitle);
        llInsightDetails = v.findViewById(R.id.llInsightDetails);
        tvJournalPreview = v.findViewById(R.id.tvJournalPreview);
        tvGratitudeContent = v.findViewById(R.id.tvGratitudeContent);
        tvBadgeSummary = v.findViewById(R.id.tvBadgeSummary);
        tvReportHint = v.findViewById(R.id.tvReportHint);
        tvLevelBadge = v.findViewById(R.id.tvLevelBadge);
        tvLevelName = v.findViewById(R.id.tvLevelName);
        tvLevelProgress = v.findViewById(R.id.tvLevelProgress);
        levelRing = v.findViewById(R.id.levelRing);
        llBadges = v.findViewById(R.id.llBadges);
        btnRefreshInsight = v.findViewById(R.id.btnRefreshInsight);
        btnWriteJournal = v.findViewById(R.id.btnWriteJournal);
        btnEditGratitude = v.findViewById(R.id.btnEditGratitude);
        btnGenerateReport = v.findViewById(R.id.btnGenerateReport);
        btnMeditate3 = v.findViewById(R.id.btnMeditate3);
        btnMeditate5 = v.findViewById(R.id.btnMeditate5);
        btnMeditate10 = v.findViewById(R.id.btnMeditate10);
        cvAiInsight = v.findViewById(R.id.cvAiInsight);
        cvWeeklyReport = v.findViewById(R.id.cvWeeklyReport);
        cvLevel = v.findViewById(R.id.cvLevel);
        confettiView = v.findViewById(R.id.confettiView);
        bindMetricRow(v.findViewById(R.id.rowInsightSample), "分析样本",
                R.drawable.ic_workshop_prediction, R.drawable.bg_workshop_icon_purple,
                R.color.glass_violet);
        tvInsightSample = metricValue(v.findViewById(R.id.rowInsightSample));
        bindMetricRow(v.findViewById(R.id.rowInsightAverage), "近期概况",
                R.drawable.ic_mood_smile, R.drawable.bg_workshop_icon_green,
                R.color.positive_green);
        tvInsightAverage = metricValue(v.findViewById(R.id.rowInsightAverage));
        bindMetricRow(v.findViewById(R.id.rowInsightPositive), "积极占比",
                R.drawable.ic_workshop_quote, R.drawable.bg_workshop_icon_orange,
                R.color.glass_peach);
        tvInsightPositive = metricValue(v.findViewById(R.id.rowInsightPositive));
        bindMetricRow(v.findViewById(R.id.rowInsightLow), "波动较多记录",
                R.drawable.ic_filter_warning, R.drawable.bg_workshop_icon_purple,
                R.color.glass_violet);
        tvInsightLow = metricValue(v.findViewById(R.id.rowInsightLow));
        bindMetricRow(v.findViewById(R.id.rowInsightHigh), "较平稳记录",
                R.drawable.ic_workshop_prediction, R.drawable.bg_workshop_icon_green,
                R.color.positive_green);
        tvInsightHigh = metricValue(v.findViewById(R.id.rowInsightHigh));
    }

    private void bindMetricRow(View row, String label, int iconRes, int bgRes, int tintRes) {
        if (row == null) return;
        ImageView icon = row.findViewById(R.id.metricIcon);
        TextView labelView = row.findViewById(R.id.metricLabel);
        if (icon != null) {
            icon.setImageResource(iconRes);
            icon.setBackgroundResource(bgRes);
            icon.setColorFilter(ContextCompat.getColor(requireContext(), tintRes));
        }
        if (labelView != null) labelView.setText(label);
    }

    private TextView metricValue(View row) {
        return row == null ? null : row.findViewById(R.id.metricValue);
    }

    // ═══════════════════════════ 面容分析 ═══════════════════════════
    private void setupFaceAnalysis() {
        View v = getView();
        if (v == null) return;
        v.findViewById(R.id.btnOpenFaceCamera).setOnClickListener(view -> {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).onFaceCardClicked();
            }
        });
    }

    // ═══════════════════════════ AI 今日洞察 ═══════════════════════════
    private void setupAiInsight() {
        btnRefreshInsight.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            loadAiInsight();
        });
        loadAiInsight();
    }

    private void loadAiInsight() {
        if (tvAiInsight != null) tvAiInsight.setText("正在整理记录线索...");
        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                cursor = db.rawQuery("SELECT " + Constants.COL_TIME + ", "
                        + Constants.COL_POSITIVE + ", " + Constants.COL_DETAIL + " FROM " + Constants.TABLE_RECORDS
                        + " ORDER BY " + Constants.COL_ID + " DESC LIMIT 120", null);

                int total = 0;
                int positive = 0;
                int scoreSum = 0;
                int lowScore = Integer.MAX_VALUE;
                int highScore = Integer.MIN_VALUE;
                String lowTime = "--";
                String highTime = "--";

                while (cursor.moveToNext()) {
                    String time = cursor.getString(0);
                    if (!EmoDatabaseHelper.isWithinLastDays(time, 30)) continue;
                    boolean isPositive = cursor.getInt(1) == 1;
                    int score = com.example.emoscope.MoodSpectrumPolicy.manualScore(
                            cursor.getString(2), isPositive ? 75 : 25);
                    total++;
                    if (isPositive) positive++;
                    scoreSum += score;
                    if (score < lowScore) {
                        lowScore = score;
                        lowTime = formatInsightDay(time);
                    }
                    if (score > highScore) {
                        highScore = score;
                        highTime = formatInsightDay(time);
                    }
                }

                final int fTotal = total;
                final int avg = total == 0 ? 0 : Math.round((float) scoreSum / total);
                final int positiveRate = total == 0 ? 0 : Math.round((float) positive / total * 100);
                final String low = total == 0 ? "--" : lowTime + "（" + lowScore + "分）";
                final String high = total == 0 ? "--" : highTime + "（" + highScore + "分）";

                postToView(() -> {
                    setTextIfReady(tvInsightSample, "最近 30 天，共 " + fTotal + " 条记录");
                    setTextIfReady(tvInsightAverage, avg + " / 100");
                    setTextIfReady(tvInsightPositive, positiveRate + "%");
                    setTextIfReady(tvInsightLow, low);
                    setTextIfReady(tvInsightHigh, high);
                    if (tvAiInsight != null) {
                        tvAiInsight.setVisibility(View.VISIBLE);
                        tvAiInsight.setText(GrowthInsightSummary.build(fTotal, positiveRate));
                    }
                    applyInsightHeader(fTotal);
                    if (llInsightDetails != null) {
                        llInsightDetails.setVisibility(GrowthInsightDisplayPolicy
                                .showsDetailedMetrics(fTotal) ? View.VISIBLE : View.GONE);
                    }
                });
            } catch (Exception e) {
                postToView(() -> {
                    setTextIfReady(tvInsightSample, "最近 30 天，暂无记录");
                    setTextIfReady(tvInsightAverage, "-- / 100");
                    setTextIfReady(tvInsightPositive, "--");
                    setTextIfReady(tvInsightLow, "--");
                    setTextIfReady(tvInsightHigh, "--");
                    if (tvAiInsight != null) {
                        tvAiInsight.setVisibility(View.VISIBLE);
                        tvAiInsight.setText("分析暂时不可用，请稍后再试");
                    }
                    applyInsightHeader(3);
                    if (llInsightDetails != null) llInsightDetails.setVisibility(View.GONE);
                });
            } finally {
                if (cursor != null) cursor.close();
            }
        });
    }

    private void setTextIfReady(TextView view, String text) {
        if (view != null) view.setText(text);
    }

    private void applyInsightHeader(int recordCount) {
        setTextIfReady(tvInsightTitle, GrowthInsightDisplayPolicy.sectionTitle(recordCount));
        if (btnRefreshInsight != null) {
            btnRefreshInsight.setVisibility(GrowthInsightDisplayPolicy.showsRefreshAction(recordCount)
                    ? View.VISIBLE : View.GONE);
        }
    }

    private String formatInsightDay(String storedTime) {
        if (storedTime == null || storedTime.length() < 5) return "--";
        if (storedTime.length() >= 10 && storedTime.charAt(4) == '-') {
            return storedTime.substring(5, 10);
        }
        return storedTime.substring(0, 5);
    }

    // ═══════════════════════════ 情绪日记 ═══════════════════════════
    private void setupJournal() {
        loadJournalPreview();
        btnWriteJournal.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            showJournalDialog();
        });
    }

    private void loadJournalPreview() {
        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                String today;
                synchronized (SDF_DAY) { today = SDF_DAY.format(new Date()); }
                cursor = db.rawQuery("SELECT " + Constants.COL_DETAIL + " FROM " + Constants.TABLE_RECORDS
                        + " WHERE (" + Constants.COL_TIME + " LIKE ? OR "
                        + Constants.COL_TIME + " LIKE ?) AND "
                        + Constants.COL_TYPE + " = ? ORDER BY " + Constants.COL_ID + " DESC LIMIT 1",
                        new String[]{
                                today + "%",
                                EmoDatabaseHelper.legacyDayPrefix(new Date()) + "%",
                                "心灵日记"});
                final String preview;
                if (cursor.moveToFirst()) preview = cursor.getString(0);
                else preview = GrowthJourneyMessage.emptyJournalPreview();
                postToView(() -> tvJournalPreview.setText(preview));
            } finally {
                if (cursor != null) cursor.close();
            }
        });
    }

    private void showJournalDialog() {
        final EditText input = new EditText(requireContext());
        input.setMinLines(8);
        input.setMaxLines(16);
        input.setVerticalScrollBarEnabled(true);
        input.setHint("写写今天的心情、想法或任何想表达的事情...\n\n提示：\n• 今天发生了什么？\n• 它让我感觉如何？\n• 我从中学到了什么？");
        input.setPadding(24, 24, 24, 24);
        input.setGravity(android.view.Gravity.TOP);
        input.setTextSize(14);

        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                String today;
                synchronized (SDF_DAY) { today = SDF_DAY.format(new Date()); }
                cursor = db.rawQuery("SELECT " + Constants.COL_DETAIL + " FROM " + Constants.TABLE_RECORDS
                        + " WHERE (" + Constants.COL_TIME + " LIKE ? OR "
                        + Constants.COL_TIME + " LIKE ?) AND "
                        + Constants.COL_TYPE + " = ? ORDER BY " + Constants.COL_ID + " DESC LIMIT 1",
                        new String[]{
                                today + "%",
                                EmoDatabaseHelper.legacyDayPrefix(new Date()) + "%",
                                "心灵日记"});
                final String existing;
                if (cursor.moveToFirst()) existing = cursor.getString(0);
                else existing = "";
                postToView(() -> {
                    if (input.length() == 0 && !existing.isEmpty()) input.setText(existing);
                });
            } finally {
                if (cursor != null) cursor.close();
            }
        });

        showWritingDialog("情绪日记", input, this::saveJournal);
    }

    private void showWritingDialog(String title, EditText input, java.util.function.Consumer<String> save) {
        boolean compact = getResources().getConfiguration().screenHeightDp < 640;
        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext());
        if (compact) {
            int lines = getResources().getConfiguration().fontScale >= 1.8f ? 1 : 2;
            input.setMinLines(lines);
            input.setMaxLines(lines);
            input.setVerticalScrollBarEnabled(true);
            input.setHint(title);
            input.setIncludeFontPadding(false);
        } else {
            builder.setTitle(title);
        }
        androidx.appcompat.app.AlertDialog dialog = builder.setView(input)
                .setPositiveButton("保存", null)
                .setNegativeButton(R.string.dialog_cancel, null).create();
        dialog.show();
        if (compact) {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setIncludeFontPadding(false);
            dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setIncludeFontPadding(false);
            dialog.getWindow().setGravity(android.view.Gravity.TOP);
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String content = input.getText().toString().trim();
            if (content.isEmpty()) {
                input.setError("请先写下一点内容");
                return;
            }
            save.accept(content);
            dialog.dismiss();
        });
    }

    private void saveJournal(String content) {
        executor.execute(() -> {
            if (!dbHelper.saveRecord("心灵日记", content, true)) {
                postToView(() -> showSnackbar(getString(R.string.record_write_failed)));
                return;
            }
            postToView(() -> {
                showSnackbar("日记已保存");
                loadJournalPreview();
                loadBadges();
                loadLevel();
            });
        });
    }

    // ═══════════════════════════ 正念冥想 ═══════════════════════════
    private void setupMeditation(View root) {
        View.OnClickListener starter = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            int minutes = 3;
            if (v == btnMeditate5) minutes = 5;
            else if (v == btnMeditate10) minutes = 10;
            final int duration = minutes;
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.tidal_mode)
                    .setItems(new String[]{getString(R.string.tidal_box), getString(R.string.tidal_four)},
                            (dialog, mode) -> startMeditation(root, duration, mode))
                    .show();
        };
        btnMeditate3.setOnClickListener(starter);
        btnMeditate5.setOnClickListener(starter);
        btnMeditate10.setOnClickListener(starter);
    }

    /** 冥想触觉反馈 — 仅在用户启用触觉时触发，安全包裹 try-catch */
    private void meditationHaptic(long[] timings, int[] amplitudes) {
        try {
            if (getActivity() == null || getActivity().isFinishing()) return;
            SharedPreferences prefs = requireActivity()
                    .getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
            if (!prefs.getBoolean(Constants.KEY_HAPTIC, Constants.DEFAULT_HAPTIC)) return;

            Vibrator v = (Vibrator) requireActivity().getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1));
            } else {
                long total = 0;
                for (long t : timings) total += t;
                v.vibrate(total);
            }
        } catch (Exception ignored) {
            // 触觉失败不影响冥想功能
        }
    }

    private String breathCue(int mode, int elapsed) {
        long[] phases = Constants.BREATH_PHASES[mode];
        long cycle = 0;
        for (long ms : phases) cycle += ms;
        long offset = (elapsed * 1000L) % cycle;
        for (int i = 0; i < phases.length; i++) {
            if (offset < phases[i]) {
                int cue = i == 0 ? R.string.tidal_inhale : i == 2 ? R.string.tidal_exhale : R.string.tidal_hold;
                return getString(R.string.tidal_phase, getString(cue), (phases[i] - offset) / 1000);
            }
            offset -= phases[i];
        }
        return "";
    }

    private void startMeditation(View root, int minutes, int mode) {
        if (meditationOverlay != null && meditationOverlay.getVisibility() == View.VISIBLE) return;
        if (getActivity() == null || getActivity().isFinishing()) return;

        final Context ctx = requireContext();
        final ViewGroup rootView = (ViewGroup) requireActivity().findViewById(android.R.id.content);
        if (rootView == null) return;

        // 清理上一次可能残留的 handler
        if (meditationHandler != null) {
            meditationHandler.removeCallbacksAndMessages(null);
            meditationHandler = null;
        }

        android.widget.FrameLayout overlay = new android.widget.FrameLayout(ctx);
        overlay.setBackgroundResource(R.drawable.tide_canvas);
        overlay.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.setClickable(true);

        TextView guideText = new TextView(ctx);
        guideText.setText(breathCue(mode, 0));
        guideText.setTextColor(ctx.getColor(R.color.glass_violet));
        guideText.setGravity(android.view.Gravity.CENTER);
        guideText.setTextSize(18);
        guideText.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        guideText.setPadding(40, 0, 40, 0);

        final TextView timerText = new TextView(ctx);
        final int[] seconds = {minutes * 60};
        timerText.setText(String.format(Locale.getDefault(), "%d:%02d", seconds[0] / 60, seconds[0] % 60));
        timerText.setTextColor(ctx.getColor(R.color.glass_ink));
        timerText.setFontFeatureSettings("tnum");
        timerText.setTextSize(48);
        timerText.setTypeface(null, android.graphics.Typeface.BOLD);
        timerText.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);

        TextView closeBtn = new TextView(ctx);
        closeBtn.setId(R.id.endMeditation);
        closeBtn.setText(R.string.tidal_end_meditation);
        closeBtn.setGravity(android.view.Gravity.CENTER);
        closeBtn.setBackgroundResource(R.drawable.tide_cta);
        int dp = Math.round(getResources().getDisplayMetrics().density);
        closeBtn.setMinimumHeight(dp * 48);
        closeBtn.setTextColor(ctx.getColor(R.color.tide_on_cta));
        closeBtn.setTextSize(14);
        closeBtn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        closeBtn.setPadding(32 * dp, 10 * dp, 32 * dp, 10 * dp);

        LinearLayout overlayLayout = new LinearLayout(ctx);
        overlayLayout.setOrientation(LinearLayout.VERTICAL);
        overlayLayout.setGravity(android.view.Gravity.CENTER);
        overlayLayout.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        com.example.emoscope.MoodOrbView flower = new com.example.emoscope.MoodOrbView(ctx, null);
        overlayLayout.addView(flower, new LinearLayout.LayoutParams(148 * dp, 148 * dp));
        overlayLayout.addView(guideText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        overlayLayout.addView(timerText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        overlayLayout.addView(closeBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        overlay.addView(overlayLayout);

        rootView.addView(overlay);
        meditationOverlay = overlay;

        // 冥想开始触觉提示
        meditationHaptic(new long[]{20}, new int[]{120});

        meditationHandler = new android.os.Handler(requireActivity().getMainLooper());
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (meditationOverlay == null) return;
                seconds[0]--;
                if (seconds[0] <= 0) {
                    try { rootView.removeView(overlay); } catch (Exception ignored) {}
                    meditationOverlay = null;
                    meditationHaptic(
                            new long[]{15, 80, 15, 80, 15},
                            new int[]{180, 0, 180, 0, 180});
                    showSnackbar("冥想完成！感觉如何？");
                    saveMeditationLog(minutes);
                    loadBadges();
                    return;
                }
                timerText.setText(String.format(Locale.getDefault(), "%d:%02d", seconds[0] / 60, seconds[0] % 60));
                guideText.setText(breathCue(mode, minutes * 60 - seconds[0]));
                if (seconds[0] % 30 == 0) {
                    meditationHaptic(new long[]{15}, new int[]{100});
                }
                if (meditationHandler != null) {
                    meditationHandler.postDelayed(this, 1000);
                }
            }
        };
        meditationHandler.postDelayed(tick, 1000);

        closeBtn.setOnClickListener(v -> {
            if (meditationHandler != null) {
                meditationHandler.removeCallbacks(tick);
                meditationHandler = null;
            }
            try { rootView.removeView(overlay); } catch (Exception ignored) {}
            meditationOverlay = null;
            meditationHaptic(new long[]{10}, new int[]{60});
            showSnackbar("冥想已中断，下次继续");
        });
    }

    public boolean closeMeditation() {
        return meditationOverlay != null && meditationOverlay.findViewById(R.id.endMeditation).performClick();
    }

    private void saveMeditationLog(int minutes) {
        executor.execute(() -> {
            dbHelper.saveRecord("正念冥想", "完成 " + minutes + " 分钟正念冥想练习", true);
            postToView(() -> {
                loadBadges();
                loadLevel();
            });
        });
    }

    // ═══════════════════════════ 感恩清单 ═══════════════════════════
    private void setupGratitude() {
        loadGratitude();
        btnEditGratitude.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            showGratitudeDialog();
        });
    }

    private void loadGratitude() {
        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        String today;
        synchronized (SDF_DAY) { today = SDF_DAY.format(new Date()); }
        String saved = prefs.getString("gratitude_" + today, "");
        if (!saved.isEmpty()) {
            tvGratitudeContent.setText(saved);
        }
    }

    private void showGratitudeDialog() {
        final EditText input = new EditText(requireContext());
        input.setMinLines(6);
        input.setHint("写下今天值得感恩的 3 件事：\n\n1. \n2. \n3. \n\n可以是小事：一杯好喝的咖啡、朋友的一条消息、一个温暖的微笑...");
        input.setPadding(24, 24, 24, 24);
        input.setTextSize(14);

        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        String today;
        synchronized (SDF_DAY) { today = SDF_DAY.format(new Date()); }
        String existing = prefs.getString("gratitude_" + today, "");
        if (!existing.isEmpty()) input.setText(existing);

        showWritingDialog("感恩清单", input, content -> {
            prefs.edit().putString("gratitude_" + today, content).apply();
            tvGratitudeContent.setText(content);
            showSnackbar("感恩清单已更新");
            loadBadges();
        });
    }

    // ═══════════════════════════ AI 周报 ═══════════════════════════
    private void setupWeeklyReport() {
        btnGenerateReport.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            generateWeeklyReport();
        });
    }

    private void generateWeeklyReport() {
        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                cursor = db.rawQuery("SELECT " + Constants.COL_TIME + ", "
                        + Constants.COL_POSITIVE
                        + " FROM " + Constants.TABLE_RECORDS
                        + " ORDER BY " + Constants.COL_ID + " DESC LIMIT 80", null);

                int total = 0;
                int pos = 0, neg = 0;
                while (cursor.moveToNext()) {
                    if (!EmoDatabaseHelper.isWithinLastDays(cursor.getString(0), 7)) continue;
                    total++;
                    if (cursor.getInt(1) == 1) pos++; else neg++;
                }

                if (total < 3) {
                    postToView(() ->
                            showSnackbar("需要至少 3 条本周记录才能生成报告"));
                    return;
                }

                float avgScore = (float) pos / total * 100;
                StringBuilder report = new StringBuilder();
                report.append("本周记录回顾\n\n");
                report.append("记录总数：").append(total).append(" 条\n");
                report.append("近期概况：").append(String.format(Locale.getDefault(), "%.0f", avgScore)).append(" 条记录\n");
                report.append("积极占比：").append(String.format(Locale.getDefault(), "%.0f", (float) pos / total * 100)).append("%\n\n");

                // 温和表述，不使用诊断性标签
                if (avgScore >= 65) report.append("你可能注意到：本周整体状态比较平稳，保持当前节奏即可。\n");
                else if (avgScore >= 40) report.append("你可能注意到：本周有一些起伏，这在生活中很常见。可以考虑增加户外活动或做一些让你放松的事。\n");
                else report.append("你可能注意到：本周情绪偏低。这不是诊断，只是帮你回看。给自己多一些关爱和休息时间。\n");
                report.append("\n提醒：这份报告只反映记录的趋势，不是诊断。如果持续感到困扰，可以联系信任的人或专业资源。\n");

                final String finalReport = report.toString();
                postToView(() -> showWeeklyReportWithAi(finalReport));
            } finally {
                if (cursor != null) cursor.close();
            }
        });
    }

    private void showWeeklyReportWithAi(String localReport) {
        if (!(requireActivity() instanceof MainActivity)) {
            showWeeklyReportDialog(localReport);
            return;
        }
        MainActivity mainActivity = (MainActivity) requireActivity();
        if (!mainActivity.aiSession().allowed()) {
            showWeeklyReportDialog(localReport);
            return;
        }
        mainActivity.requestWeeklyAiFeedback(localReport, new DeepSeekClient.SimpleAiCallback() {
            @Override
            public void onStarted() {
                if (!isAdded()) return;
                postToView(() -> showSnackbar("AI 正在补充周报反馈..."));
            }

            @Override
            public void onResponse(String replyText) {
                if (!isAdded()) return;
                String reportWithAi = localReport + "\n\nAI 反馈\n" + replyText;
                showWeeklyReportDialog(reportWithAi);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isAdded()) return;
                postToView(() -> {
                    showSnackbar(errorMessage);
                    showWeeklyReportDialog(localReport);
                });
            }
        });
    }

    private void showWeeklyReportDialog(String reportText) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("本周记录回顾")
                .setMessage(reportText)
                .setPositiveButton("关闭", null)
                .setNeutralButton("分享文字", (d, w) -> {
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(Intent.EXTRA_TEXT, reportText);
                    startActivity(Intent.createChooser(share, "分享报告"));
                })
                .setNegativeButton("导出图片", (d, w) -> exportReportImage(reportText))
                .show();
    }

    // ═══════════════════════════ 成就系统 ═══════════════════════════
    private void setupBadges() {
        renderBadges(BadgeCatalog.unlockedBadges(new BadgeCatalog.Progress(
                0, 0, 0, 0, 0, 0)));
        loadBadges();
    }

    private void loadBadges() {
        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                cursor = db.rawQuery("SELECT " + Constants.COL_TYPE + " FROM " + Constants.TABLE_RECORDS, null);
                int totalRecords = cursor.getCount();
                cursor.close(); cursor = null;

                int journalCount = 0, meditationCount = 0, manualCount = 0;
                cursor = db.rawQuery("SELECT " + Constants.COL_TYPE + " FROM " + Constants.TABLE_RECORDS, null);
                while (cursor.moveToNext()) {
                    String type = cursor.getString(0);
                    if (type == null) continue;
                    if (type.contains("日记")) journalCount++;
                    else if (type.contains("冥想")) meditationCount++;
                    else if (type.contains("手动")) manualCount++;
                }
                cursor.close();

                int streak = prefs.getInt(Constants.KEY_STREAK_COUNT, 0);

                int gratitudeDays = 0;
                Calendar cal = Calendar.getInstance();
                for (int i = 0; i < 30; i++) {
                    String dateStr;
                    synchronized (SDF_DAY) { dateStr = SDF_DAY.format(cal.getTime()); }
                    if (!prefs.getString("gratitude_" + dateStr, "").isEmpty()) gratitudeDays++;
                    cal.add(Calendar.DAY_OF_MONTH, -1);
                }

                final List<BadgeCatalog.Badge> badges = BadgeCatalog.unlockedBadges(
                        new BadgeCatalog.Progress(
                                totalRecords,
                                manualCount,
                                journalCount,
                                meditationCount,
                                gratitudeDays,
                                streak
                        )
                );

                postToView(() -> {
                    renderBadges(badges);
                    // 新徽章解锁 → 彩带！
                    if (badges.size() > lastBadgeCount && lastBadgeCount > 0 && confettiView != null) {
                        confettiView.burst();
                    }
                    lastBadgeCount = badges.size();
                });
            } finally {
                if (cursor != null) cursor.close();
            }
        });
    }

    private void renderBadges(List<BadgeCatalog.Badge> badges) {
        if (llBadges == null) return;

        List<BadgeCatalog.Badge> all = BadgeCatalog.allBadges();
        llBadges.removeAllViews();
        int columns = getResources().getConfiguration().fontScale > 1.3f ? 2 : 4;
        LinearLayout row = null;
        int[] symbols = {R.drawable.tide_now, R.drawable.tide_shield, R.drawable.tide_face,
                R.drawable.tide_care, R.drawable.tide_quick, R.drawable.tide_rhythm,
                R.drawable.tide_sun, R.drawable.tide_calendar, R.drawable.tide_book,
                R.drawable.tide_leaf, R.drawable.tide_gift, R.drawable.tide_star};
        int index = 0;
        for (BadgeCatalog.Badge badge : all) {
            if (index++ % columns == 0) {
                row = new LinearLayout(requireContext());
                llBadges.addView(row);
            }
            boolean unlocked = false;
            for (BadgeCatalog.Badge earned : badges) {
                if (earned.name.equals(badge.name)) unlocked = true;
            }
            LinearLayout badgeView = new LinearLayout(requireContext());
            badgeView.setOrientation(LinearLayout.VERTICAL);
            badgeView.setGravity(android.view.Gravity.CENTER);
            badgeView.setPadding(2, 6, 2, 12);
            badgeView.setContentDescription(badge.name + "：" + badge.description);
            badgeView.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            MaterialCardView circle = new MaterialCardView(requireContext());
            circle.setCardBackgroundColor(ContextCompat.getColor(requireContext(),
                    R.color.glass_violet_soft));
            circle.setRadius(20 * getResources().getDisplayMetrics().density);
            int inset = Math.round(6 * getResources().getDisplayMetrics().density);
            circle.setContentPadding(inset, inset, inset, inset);
            circle.setCardElevation(0);
            circle.setAlpha(unlocked ? 1f : .32f);
            if (!unlocked) badgeView.setContentDescription(getString(R.string.tidal_unlock) + badge.name);
            circle.setStrokeWidth(1);
            circle.setStrokeColor(ContextCompat.getColor(requireContext(), R.color.glass_violet));

            ImageView icon = new ImageView(requireContext());
            icon.setImageResource(symbols[index - 1]);
            icon.setColorFilter(ContextCompat.getColor(requireContext(), R.color.glass_violet));
            circle.addView(icon);
            badgeView.addView(circle, inset * 6, inset * 6);

            TextView name = new TextView(requireContext());
            name.setText(badge.name);
            name.setTextSize(12);
            name.setIncludeFontPadding(false);
            name.setTextColor(MaterialColors.getColor(requireContext(),
                    com.google.android.material.R.attr.colorOnSurfaceVariant, 0));
            name.setGravity(android.view.Gravity.CENTER);
            name.setPadding(0, 4, 0, 0);
            badgeView.addView(name);
            row.addView(badgeView);
        }

        if (tvBadgeSummary != null) {
            tvBadgeSummary.setText(String.format(Locale.getDefault(),
                    "%d/%d", badges.size(), BadgeCatalog.TOTAL_BADGE_COUNT));
        }
    }

    // ═══════════════════════════ 成长等级 ═══════════════════════════
    private void loadLevel() {
        executor.execute(() -> {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor cursor = null;
            try {
                cursor = db.rawQuery("SELECT COUNT(*) FROM " + Constants.TABLE_RECORDS, null);
                int totalRecords = 0;
                if (cursor.moveToFirst()) totalRecords = cursor.getInt(0);

                GrowthProgress progress = GrowthProgress.forRecords(totalRecords);
                postToView(() -> {
                    GrowthJourneyMessage journey = progress.message;
                    if (tvLevelBadge != null)
                        tvLevelBadge.setText(journey.badge);
                    if (tvLevelName != null)
                        tvLevelName.setText(journey.title);
                    if (tvLevelProgress != null) tvLevelProgress.setText(journey.progress);
                    updateLevelProgress(progress.ratio);
                });
            } finally {
                if (cursor != null) cursor.close();
            }
        });
    }

    private void updateLevelProgress(float ratio) {
        levelRing.setProgress(Math.round(ratio * 100));
    }

    private void exportReportImage(String reportText) {
        float density = getResources().getDisplayMetrics().density;
        int width = (int) (320 * density);
        int padding = (int) (20 * density);
        int lineHeight = (int) (22 * density);

        // 计算高度
        String[] lines = reportText.split("\n");
        int height = padding * 2 + lines.length * lineHeight + (int) (60 * density);

        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width, height,
                android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);

        // 背景
        android.graphics.Paint bgPaint = new android.graphics.Paint();
        bgPaint.setColor(ContextCompat.getColor(requireContext(), R.color.md_theme_light_surface));
        canvas.drawRoundRect(0, 0, width, height, 24 * density, 24 * density, bgPaint);

        // 顶部色条
        android.graphics.Paint stripePaint = new android.graphics.Paint();
        stripePaint.setColor(ContextCompat.getColor(requireContext(), R.color.md_theme_light_primary));
        canvas.drawRoundRect(0, 0, width, 4 * density, 4 * density, 4 * density, stripePaint);

        // 标题
        android.graphics.Paint titlePaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(0xFF18181B);
        titlePaint.setTextSize(22 * density);
        titlePaint.setFakeBoldText(true);
        canvas.drawText("心镜情绪周报", padding, padding + 24 * density, titlePaint);

        // 正文
        android.graphics.Paint textPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(0xFF52525B);
        textPaint.setTextSize(13 * density);
        float y = padding + 60 * density;
        for (String line : lines) {
            canvas.drawText(line, padding, y, textPaint);
            y += lineHeight;
        }

        // 保存
        java.io.File dir = new java.io.File(requireContext().getExternalFilesDir(null), "Reports");
        if (!dir.exists()) dir.mkdirs();
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault()).format(new java.util.Date());
        java.io.File file = new java.io.File(dir, AppBrand.weeklyReportFileName(ts));
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();

            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(requireContext(),
                    requireContext().getPackageName() + ".fileprovider", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("image/png");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "分享周报图片"));
            showSnackbar("周报图片已生成");
        } catch (Exception e) {
            showSnackbar("导出失败: " + e.getMessage());
        }
    }

    // ═══════════════════════════ 公开方法 ═══════════════════════════
    public void refreshUI() {
        if (tvAiInsight == null) return;
        loadLevel();
        loadAiInsight();
        loadJournalPreview();
        loadGratitude();
        loadBadges();
    }

    private void showSnackbar(String msg) {
        View v = getView();
        if (v == null) return;
        Snackbar snackbar = Snackbar.make(v, msg, Snackbar.LENGTH_SHORT)
                .setTextColor(requireContext().getColor(R.color.tide_on_cta));
        View nav = requireActivity().findViewById(R.id.bottomNav);
        if (nav != null && nav.isShown()) snackbar.setAnchorView(nav);
        snackbar.show();
    }
}
