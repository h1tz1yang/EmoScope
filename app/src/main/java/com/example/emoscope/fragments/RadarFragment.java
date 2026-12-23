package com.example.emoscope.fragments;

import com.example.emoscope.MainActivity;
import com.example.emoscope.MoodOrbView;
import com.example.emoscope.MoodSpectrumPolicy;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.emoscope.R;
import com.example.emoscope.Constants;
import com.example.emoscope.viewmodels.RadarViewModel;


/**
 * 首页 — 只保留快速记录、语音倾诉、面容分析三个核心入口。
 */
public class RadarFragment extends Fragment {

    public interface Callback {
        void onFaceCardClicked();
        void onSOSClicked();
        void onTtsToggled();
        void onVoiceButtonPressed();
        void onVoicePageRequested();
        void onVoiceButtonReleased();
        void onVoiceButtonCancelled();
        void onQuickMoodClicked();
        void onDailyCareSecondaryClicked();
    }

    private Callback callback;
    private RadarViewModel vm;

    // ── 视图 ──
    private ImageView tvTtsIcon;
    private TextView tvAiTyping, btnSpeakMain;
    private CardView cvSOS, cvAiResponse;


    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof Callback) callback = (Callback) context;
        else throw new ClassCastException(context + " must implement RadarFragment.Callback");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_radar, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        vm = new ViewModelProvider(requireActivity()).get(RadarViewModel.class);
        bindViews(view);
        observeViewModel();
        setupClickListeners(view);

        MainActivity host = (MainActivity) requireActivity();
        view.findViewById(R.id.avatarNow).setOnClickListener(v -> host.openSettings());
        MoodOrbView orb = view.findViewById(R.id.moodOrb);
        android.widget.SeekBar scale = view.findViewById(R.id.moodScale);
        scale.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(android.widget.SeekBar bar) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar bar) { }
            @Override public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                renderMood(view, orb, value);
            }
        });
        renderMood(view, orb, scale.getProgress());
        view.findViewById(R.id.recordMood).setOnClickListener(v ->
                host.showQuickMoodDialog(scale.getProgress()));
        orb.setOnClickListener(v -> host.onQuickMoodClicked());
        orb.setOnLongClickListener(v -> {
            if (tapMode()) host.onVoicePageRequested();
            else {
                v.setActivated(true);
                host.onVoiceButtonPressed();
            }
            return true;
        });
        orb.setOnTouchListener((v, event) -> {
            if (v.isActivated() && (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
                v.setActivated(false);
                if (event.getActionMasked() == MotionEvent.ACTION_UP) host.onVoiceButtonReleased();
                else host.onVoiceButtonCancelled();
            }
            return false;
        });
    }

    @Override
    public void onDetach() {
        super.onDetach();
        callback = null;
    }

    // ═══════════════════════════ bindViews ═══════════════════════════
    private void bindViews(View v) {
        tvAiTyping = v.findViewById(R.id.tvAiTyping);
        btnSpeakMain = v.findViewById(R.id.btnSpeakMain);
        tvTtsIcon = v.findViewById(R.id.tvTtsIcon);
        cvSOS = v.findViewById(R.id.cvSOS);
        cvAiResponse = v.findViewById(R.id.cvAiResponse);
    }

    // ═══════════════════════════ ViewModel ═══════════════════════════
    private void observeViewModel() {
        vm.getAiResponse().observe(getViewLifecycleOwner(), text -> {
            if (text != null && !text.isEmpty()) {
                tvAiTyping.setText(text);
            }
        });
        vm.getAiCardVisible().observe(getViewLifecycleOwner(), visible -> {
            cvAiResponse.setVisibility(Boolean.TRUE.equals(visible) ? View.VISIBLE : View.GONE);
        });

        vm.getSosVisible().observe(getViewLifecycleOwner(), visible -> {
            cvSOS.setVisibility(Boolean.TRUE.equals(visible) ? View.VISIBLE : View.GONE);
        });

        vm.getTtsIcon().observe(getViewLifecycleOwner(), tvTtsIcon::setImageResource);

        vm.getVoiceButtonText().observe(getViewLifecycleOwner(), text -> {
            if (text != null) updateVoiceLabel(text);
        });
    }

    // ═══════════════════════════ 点击事件 ═══════════════════════════
    private boolean tapMode() {
        return requireContext().getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(Constants.KEY_VOICE_CLICK_MODE, Constants.DEFAULT_VOICE_CLICK_MODE);
    }

    private void updateVoiceLabel(String text) {
        if (tapMode()) btnSpeakMain.setText(R.string.voice_tap_start);
        else if ("按住说话".equals(text)) btnSpeakMain.setText(R.string.tidal_voice);
        else btnSpeakMain.setText(text);
    }

    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && btnSpeakMain != null) updateVoiceLabel(vm.getVoiceButtonText().getValue());
    }

    private void setupClickListeners(View v) {
        // SOS 点击绑定到整个卡片区域（含图标和文字）
        v.findViewById(R.id.cvSOS).setOnClickListener(view -> {
            if (callback != null) callback.onSOSClicked();
        });

        v.findViewById(R.id.btnTtsToggle).setOnClickListener(view -> {
            if (callback != null) callback.onTtsToggled();
        });

        // 面容分析大卡片
        v.findViewById(R.id.cvFaceAnalysis).setOnClickListener(view -> {
            if (callback != null) callback.onFaceCardClicked();
        });


        v.findViewById(R.id.btnQuickMood).setOnClickListener(view -> {
            if (callback != null) callback.onQuickMoodClicked();
        });

        tvAiTyping.setOnLongClickListener(view -> {
            ClipboardManager clipboard = (ClipboardManager) requireContext()
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("心镜",
                    tvAiTyping.getText().toString()));
            return true;
        });

        // 语音按钮 — 长按说话，松手停止，带波纹特效
        View btnContainer = v.findViewById(R.id.btnContainerMain);
        btnContainer.setOnClickListener(view -> {
            if (callback != null) callback.onVoicePageRequested();
        });
        btnContainer.setOnTouchListener((view, event) -> {
            if (tapMode()) return false;
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (callback != null) callback.onVoiceButtonPressed();
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (callback != null) callback.onVoiceButtonReleased();
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (callback != null) callback.onVoiceButtonCancelled();
                    return true;
            }
            return false;
        });
    }

    // ═══════════════════════════ 问候 + 打卡 ═════════════════════════
    private final android.os.Handler typing = new android.os.Handler(android.os.Looper.getMainLooper());

    public void stopTyping() {
        typing.removeCallbacksAndMessages(null);
        if (tvAiTyping != null) tvAiTyping.setText("");
    }

    @Override public void onDestroyView() {
        stopTyping();
        tvAiTyping = btnSpeakMain = null;
        tvTtsIcon = null;
        cvSOS = cvAiResponse = null;
        super.onDestroyView();
    }

    public void showTypewriterEffect(String text) {
        stopTyping();
        if (tvAiTyping == null || text == null || text.isEmpty()) return;
        tvAiTyping.setText("");
        final int[] index = {0};
        final long delay = 20;
        typing.post(new Runnable() {
            @Override
            public void run() {
                if (index[0] < text.length() && tvAiTyping != null) {
                    tvAiTyping.append(String.valueOf(text.charAt(index[0])));
                    index[0]++;
                    typing.postDelayed(this, delay);
                }
            }
        });
    }

    private void renderMood(View root, MoodOrbView orb, int progress) {
        MoodSpectrumPolicy mood = new MoodSpectrumPolicy(progress);
        orb.setMood(mood);
        boolean night = (getResources().getConfiguration().uiMode & 48) == 32;
        android.graphics.drawable.GradientDrawable glow = new android.graphics.drawable.GradientDrawable();
        glow.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(.5f, .36f);
        glow.setGradientRadius(getResources().getDisplayMetrics().widthPixels * .85f);
        glow.setColors(new int[]{((night ? mood.dark : mood.light) & 0xffffff) | 0x35000000, 0});
        root.setBackground(glow);
    }

    public RadarViewModel getViewModel() { return vm; }

    public void refreshDailyLoop() {
        if (btnSpeakMain != null) updateVoiceLabel(vm.getVoiceButtonText().getValue());
    }
}
