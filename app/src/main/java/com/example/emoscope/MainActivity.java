package com.example.emoscope;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.splashscreen.SplashScreen;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.example.emoscope.fragments.HistoryFragment;
import com.example.emoscope.fragments.RadarFragment;
import com.example.emoscope.fragments.SettingsFragment;
import com.example.emoscope.fragments.WorkshopFragment;
import com.example.emoscope.controllers.CameraOverlayCoordinator;
import com.example.emoscope.controllers.CameraSessionPolicy;
import com.example.emoscope.controllers.FaceCaptureRecord;
import com.example.emoscope.controllers.FaceCapturePersistenceController;
import com.example.emoscope.controllers.FaceCaptureScorePolicy;
import com.example.emoscope.controllers.SosOverlayCoordinator;
import com.example.emoscope.viewmodels.HistoryViewModel;
import com.example.emoscope.viewmodels.RadarViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;
import com.google.mediapipe.tasks.components.containers.Category;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * EmoScope 主 Activity — 应用中枢，管理 Fragment 导航、相机引擎、
 * 面容分析、语音识别、AI 调用和 SOS 呼吸急救。
 *
 * 架构: 单 Activity + 3 Fragment (Radar / History / Settings)
 *       数据通过 ViewModel 层在 Fragment 与 Activity 之间流转。
 */
public class MainActivity extends AppCompatActivity
        implements SensorEventListener, RadarFragment.Callback {

    // ── 全局引擎 ──────────────────────────────────────────────────
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private ExecutorService backgroundExecutor;
    EmoDatabaseHelper dbHelper;
    private DeepSeekClient deepSeekClient;
    private FaceAnalyzer faceAnalyzer;
    private CameraEmotionController cameraController;
    private FaceCapturePersistenceController faceCapturePersistence;
    private BreathingEngine breathingEngine;
    private BreathingHapticController breathingHaptic;
    private SosInterventionController sosController;
    private VoiceRecognitionController voiceController;
    private TextToSpeech tts;
    private SensorManager sensorManager;
    private Sensor accelerometer;

    // ── ViewModels ────────────────────────────────────────────────
    private RadarViewModel radarVM;
    private HistoryViewModel historyVM;

    // ── Fragments ─────────────────────────────────────────────────
    private RadarFragment radarFragment;
    private WorkshopFragment workshopFragment;
    private HistoryFragment historyFragment;
    private SettingsFragment settingsFragment;
    private Fragment activeFragment;

    // ── Activity 级别视图 ─────────────────────────────────────────
    private BottomNavigationView bottomNav;
    private View layoutBreathing, layoutCameraMode, layoutVoiceMode;
    private PreviewView viewFinder;
    private ImageView tvCameraFaceEmoji;
    private TextView tvCameraFaceState, tvCameraProb1, tvCameraProb2, tvCameraProb3;
    private TextView tvBreathText;
    private View breathCircle, btnCloseBreath, btnCallHotline;
    private BreathingOverlayView breathOverlay;
    // 实验性 rPPG
    private View llRppgDisplay;
    private TextView tvRppgBpm, tvRppgQuality, tvRppgHrv;

    // ── 相机引擎 ──────────────────────────────────────────────────
    // ── 语音引擎 ──────────────────────────────────────────────────
    private final com.example.emoscope.controllers.VoiceResultGate voiceResult =
            new com.example.emoscope.controllers.VoiceResultGate();
    private volatile boolean isVoiceRecording = false;
    private long voiceRecordStartTime = 0;

    // ── 安全状态 ──────────────────────────────────────────────────
    private long lastShakeTime = 0;

    // ── 数据缓存 ──────────────────────────────────────────────────
    private String currentFaceTop3Desc = "平静专注 100%";
    private String currentLightDesc = "感知中...";
    private volatile FaceAnalyzer.EmotionResult latestEmotionResult = null;
    private volatile RppgAnalyzer.RppgResult latestRppgResult = null;
    private final Random physiologyRandom = new Random();

    // ── 拍照打分视图 ──────────────────────────────────────────────
    private View btnCaptureFace, cardFaceResult, btnSaveCapture, btnDiscardCapture;
    private TextView tvCaptureScore, tvCaptureEmotions;
    private View btnCloseVoice, btnVoiceStartStop;
    private TextView tvVoiceStatus, tvVoiceTranscript, tvVoiceHint, tvVoiceAction;
    // 语音不可用状态
    private View voiceAvailableGroup, voiceUnavailableGroup;
    private View btnVoiceAltRecord, btnVoiceUnavailableHint, tvVoiceHelpLink;
    private ImageView ivVoiceMic;
    private View cvVoiceInfo;
    private TextView tvVoiceInfoTitle;

    // ── UI 辅助 ───────────────────────────────────────────────────
    private android.os.Handler countdownHandler;
    private Runnable countdownRunnable;
    private int voiceCountdownSec = 0;

    // ═══════════════════════════════════════════════════════════════
    // 生命周期
    // ═══════════════════════════════════════════════════════════════
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        AppResources resources = AppResources.get(this);
        backgroundExecutor = resources.database;
        dbHelper = resources.helper;
        super.onCreate(savedInstanceState);
        CrashHandler.install(this);
        setContentView(R.layout.activity_main);
        // 处理系统栏内边距，避免内容被状态栏遮挡
        View fragmentContainer = findViewById(R.id.fragmentContainer);
        int baseContentPaddingTop = fragmentContainer.getPaddingTop();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(fragmentContainer, (v, insets) -> {
            int top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), baseContentPaddingTop + top,
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        View bottomNavigation = findViewById(R.id.bottomNav);
        int baseNavigationHeight = bottomNavigation.getLayoutParams().height;
        int baseNavigationBottomPadding = bottomNavigation.getPaddingBottom();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bottomNavigation, (v, insets) -> {
            int navigationInset = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            android.view.ViewGroup.LayoutParams params = v.getLayoutParams();
            int targetHeight = BottomNavigationInsetsPolicy.containerHeight(
                    baseNavigationHeight, navigationInset);
            if (params.height != targetHeight) {
                params.height = targetHeight;
                v.setLayoutParams(params);
            }
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                    BottomNavigationInsetsPolicy.bottomPadding(baseNavigationBottomPadding, navigationInset));
            return insets;
        });

        // 初始化 ViewModels
        radarVM = new ViewModelProvider(this).get(RadarViewModel.class);
        historyVM = new ViewModelProvider(this).get(HistoryViewModel.class);

        // 初始化 DeepSeek 客户端
        deepSeekClient = new DeepSeekClient(this, resources,
                new DeepSeekClient.AiCallback() {
                    @Override public void onAiStarted() {
                        runOnUiThread(() -> radarVM.setAiStarted());
                    }
                    @Override public void onAiResponse(String reply, String fp, String st,
                                                       String ld, boolean isPos) {
                        runOnUiThread(() -> {
                            if (radarFragment != null) radarFragment.showTypewriterEffect(reply);
                            if (isTtsEnabled() && tts != null && !isFinishing()) {
                                tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, null);
                            }
                            // 语音覆盖层中展示 AI 回应
                            if (layoutVoiceMode != null
                                    && layoutVoiceMode.getVisibility() == View.VISIBLE) {
                                if (tvVoiceStatus != null) tvVoiceStatus.setText(R.string.ai_status_reply);
                                if (tvVoiceTranscript != null) tvVoiceTranscript.setText(reply);
                                if (tvVoiceHint != null) tvVoiceHint.setText("");
                                if (tvVoiceInfoTitle != null) tvVoiceInfoTitle.setText(R.string.ai_title_reply);
                            }
                        });
                        saveAiRecord("自动分析",
                                "环境:" + ld + " | 面部:" + fp +
                                "\n原话:" + st + "\n回复: " + reply, isPos);
                    }
                    @Override public void onAiError(String msg) {
                        runOnUiThread(() -> {
                            radarVM.setAiError(msg);
                            // 语音覆盖层中展示错误，让用户能看到
                            if (layoutVoiceMode != null
                                    && layoutVoiceMode.getVisibility() == View.VISIBLE) {
                                if (tvVoiceStatus != null) tvVoiceStatus.setText(R.string.ai_status_missing);
                                if (tvVoiceTranscript != null) tvVoiceTranscript.setText(msg);
                                if (tvVoiceHint != null) tvVoiceHint.setText(R.string.ai_retry_hint);
                                if (tvVoiceInfoTitle != null) tvVoiceInfoTitle.setText("提示");
                            }
                            showUserMessage(msg);
                        });
                    }
                });

        // 加载偏好设置
        loadPreferences();

        // TTS
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS && !isFinishing()) {
                tts.setLanguage(Locale.CHINESE);
                tts.setPitch(1.1f);
            }
        });

        // 传感器
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        // 面容分析器
        faceAnalyzer = new FaceAnalyzer(new FaceAnalyzer.FaceCallback() {
            @Override public void onEmotionResult(FaceAnalyzer.EmotionResult r) {
                latestEmotionResult = r; // 缓存最新结果供拍照打分使用
                currentFaceTop3Desc = r.cameraState + " | " + r.confidenceMessage;
                radarVM.setFaceResult(R.drawable.ic_face_scan,
                        r.prob1, r.prob2, r.prob3,
                        R.drawable.ic_emotion_calm, r.moodLabel + "（" + r.confidenceMessage + "）");
                tvCameraFaceEmoji.setImageResource(R.drawable.ic_face_scan);
                tvCameraFaceState.setText(getString(R.string.camera_face_status, r.cameraState, r.moodLabel, r.confidenceMessage));
                if (tvCameraProb1 != null) {
                    tvCameraProb1.setText(getString(R.string.camera_rank_1, r.prob1));
                    tvCameraProb1.setVisibility(View.VISIBLE);
                }
                if (tvCameraProb2 != null) {
                    tvCameraProb2.setText(getString(R.string.camera_rank_2, r.prob2));
                    tvCameraProb2.setVisibility(View.VISIBLE);
                }
                if (tvCameraProb3 != null) {
                    tvCameraProb3.setText(getString(R.string.camera_rank_3, r.prob3));
                    tvCameraProb3.setVisibility(View.VISIBLE);
                }
                triggerSOSButton(r.isWarning);
            }
            @Override public void onNoFace() {
                radarVM.setNoFace();
                tvCameraFaceEmoji.setImageResource(R.drawable.ic_face_scan);
                tvCameraFaceState.setText(R.string.face_no_face);
                if (tvCameraProb1 != null) tvCameraProb1.setVisibility(View.GONE);
                if (tvCameraProb2 != null) tvCameraProb2.setVisibility(View.GONE);
                if (tvCameraProb3 != null) tvCameraProb3.setVisibility(View.GONE);
                triggerSOSButton(false);
            }
        });
        faceAnalyzer.setCalibrationProfile(EmotionCalibrationProfile.fromStorageString(
                getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                        .getString(Constants.KEY_EMOTION_CALIBRATION, "")));

        // 绑定 Activity 级别视图
        bindActivityViews();

        faceCapturePersistence = new FaceCapturePersistenceController(
                backgroundExecutor, dbHelper::saveRecord, record -> runOnUiThread(() -> {
            if (!canNavigate()) return;
            showUserMessage(record.successMessage());
            requestFaceCaptureAiFeedback(record);
            resetCaptureUI();
            if (radarFragment != null) {
                radarFragment.refreshDailyLoop();
            }
        }));

        cameraController = new CameraEmotionController(this, this, viewFinder,
                cameraExecutor, new CameraEmotionController.Callback() {
                    @Override public void onLightState(int iconRes, String description, int luminance) {
                        runOnUiThread(() -> {
                            currentLightDesc = description;
                            faceAnalyzer.setAmbientLuminance(luminance);
                            radarVM.setLightState(iconRes, description);
                        });
                    }

                    @Override public void onFaceBlendshapes(
                            List<List<Category>> blendshapes, long timestampMs) {
                        runOnUiThread(() -> faceAnalyzer.analyze(blendshapes, timestampMs));
                    }

                    @Override public void onNoFace() {
                        runOnUiThread(() -> faceAnalyzer.analyze(null, 0));
                        runOnUiThread(MainActivity.this::showReferenceHrvDisplay);
                    }

                    @Override public void onCameraError(String message) {
                        runOnUiThread(() -> {
                            radarVM.setNoFace();
                            closeCameraOverlay();
                            if (isFinishing() || isDestroyed()) return;
                            new com.google.android.material.dialog.MaterialAlertDialogBuilder(MainActivity.this)
                                    .setTitle("暂时无法分析面容")
                                    .setMessage(message)
                                    .setPositiveButton("重试", (d, w) -> onFaceCardClicked())
                                    .setNegativeButton("返回首页", null)
                                    .show();
                        });
                    }

                    @Override public void onRppgUpdate(RppgAnalyzer.RppgResult result) {
                        runOnUiThread(() -> updateRppgDisplay(result));
                    }
                });

        // 呼吸引擎
        breathingHaptic = new BreathingHapticController(this);
        breathingEngine = new BreathingEngine(breathCircle, new BreathingEngine.BreathCallback() {
            @Override public void onPhaseChange(String text) { tvBreathText.setText(text); }
            @Override
            public void onPhaseStart(int phaseIndex, long durationMs, String phaseText) {
                // 呼吸触觉引导 — 仿 Apple Watch 节奏
                if (breathingHaptic != null) {
                    breathingHaptic.playPhase(phaseIndex, durationMs);
                }
            }
            @Override public void onCycleEnd() { /* loop */ }
        });

        sosController = new SosInterventionController(this, breathingEngine, layoutBreathing,
                breathOverlay, new SosInterventionController.Host() {
                    @Override public void triggerHaptic(View view, int feedbackConstant) {
                        MainActivity.this.triggerHaptic(view, feedbackConstant);
                    }

                    @Override public boolean checkSmsPermission() {
                        return MainActivity.this.checkSmsPermission();
                    }

                    @Override public void requestSmsPermission() {
                        MainActivity.this.requestSmsPermission();
                    }

                    @Override public String emergencyContact() {
                        return secureStorage().get(Constants.KEY_CONTACT, "");
                    }

                    @Override public void setSosVisible(boolean visible) {
                        triggerSOSButton(visible);
                    }

                    @Override public void showMessage(String message) {
                        runOnUiThread(() -> showUserMessage(message));
                    }
                });

        voiceController = new VoiceRecognitionController(this, new VoiceRecognitionController.Callback() {
            @Override public void onFinalText(String text, VoiceFeatureAnalyzer.Result features) {
                runOnUiThread(() -> {
                    voiceResult.complete(() -> handleVoiceResult(text, features));
                });
            }

            @Override public void onNoSpeech() {
                runOnUiThread(() -> {
                    stopRecording();
                    radarVM.setVoiceNotHeard();
                    if (layoutVoiceMode.getVisibility() != View.VISIBLE) {
                        showUserMessage("没有听清，请靠近麦克风重试，或改用快速记录。");
                    }
                    if (tvVoiceStatus != null) tvVoiceStatus.setText("没有听清");
                    if (tvVoiceTranscript != null) tvVoiceTranscript.setText("可以靠近麦克风再试一次，或改用文字记录。");
                    if (tvVoiceAction != null) tvVoiceAction.setText("开始倾诉");
                });
            }

            @Override public void onRequestSystemVoice(Intent intent, int requestCode) {
                runOnUiThread(() -> {
                    try {
                        finishRecording();
                        startActivityForResult(intent, requestCode);
                    } catch (Exception e) {
                        stopRecording();
                        if (tvVoiceStatus != null) tvVoiceStatus.setText("语音识别暂不可用");
                        if (tvVoiceTranscript != null) tvVoiceTranscript.setText(
                                "此设备没有可用的语音识别服务。你可以使用文字记录替代。");
                        if (tvVoiceAction != null) tvVoiceAction.setText("开始倾诉");
                        showUserMessage("未找到语音识别服务，可先使用文字记录。");
                    }
                });
            }
        });

        // 初始化 Fragment
        initFragments(savedInstanceState);
        if (!resources.migrated) showUserMessage("旧版配置清理失败，请在我的空间清除密钥后重试");

        // 返回键：优先关闭覆盖层，再退出 App
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (layoutCameraMode != null && layoutCameraMode.getVisibility() == View.VISIBLE) {
                    closeCameraOverlay();
                } else if (layoutVoiceMode != null && layoutVoiceMode.getVisibility() == View.VISIBLE) {
                    closeVoiceOverlay();
                } else if (layoutBreathing != null && layoutBreathing.getVisibility() == View.VISIBLE) {
                    sosController.stopBreathingIntervention();
                } else if (activeFragment == workshopFragment && workshopFragment.closeMeditation()) {
                    return;
                } else if (activeFragment == settingsFragment) {
                    closeSettings();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        // 设置导航
        setupBottomNav();

        // 设置叠加层交互
        setupOverlayInteractions();

        setupBreathingCircleBackground();

        // 首次启动引导
        showFirstLaunchGuide();

        // 通知渠道
        NotificationHelper.createChannels(this);

        // 相机和麦克风均在用户主动进入对应功能时再申请，手动记录无需授权。
    }

    private int getTabIndex(Fragment f) {
        if (f == radarFragment) return 0;
        if (f == workshopFragment) return 1;
        if (f == historyFragment) return 2;
        return 3;
    }

    // ═══════════════════════════════════════════════════════════════
    // Fragment 管理
    // ═══════════════════════════════════════════════════════════════
    private int pendingNavigation;
    private int returnTab;

    public void openSettings() { navigate(R.id.navSettings); }

    public void closeSettings() {
        if (activeFragment == settingsFragment) navigate(navIds[returnTab]);
    }
    private final int[] navIds = {R.id.navRadar, R.id.navWorkshop, R.id.navHistory, R.id.navSettings};

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("returnTab", returnTab);
        out.putInt("selectedTab", getTabIndex(activeFragment));
        super.onSaveInstanceState(out);
    }

    private void initFragments(Bundle state) {
        androidx.fragment.app.FragmentManager manager = getSupportFragmentManager();
        FragmentTransaction ft = manager.beginTransaction();
        String[] tags = {"radar", "workshop", "history", "settings"};
        boolean privacy = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(Constants.KEY_PRIVACY_MODE, false);
        int selected = MainNavigationPolicy.restoredIndex(
                state == null ? 0 : state.getInt("selectedTab"), privacy);
        Fragment[] pages = new Fragment[tags.length];
        for (int i = 0; i < tags.length; i++) {
            Fragment page = manager.findFragmentByTag(tags[i]);
            if (page == null) {
                switch (i) {
                    case 0: page = new RadarFragment(); break;
                    case 1: page = new WorkshopFragment(); break;
                    case 2: page = new HistoryFragment(); break;
                    default: page = new SettingsFragment();
                }
                ft.add(R.id.fragmentContainer, page, tags[i]);
            }
            pages[i] = page;
            if (i == selected) ft.show(page);
            else ft.hide(page);
        }
        radarFragment = (RadarFragment) pages[0];
        workshopFragment = (WorkshopFragment) pages[1];
        historyFragment = (HistoryFragment) pages[2];
        settingsFragment = (SettingsFragment) pages[3];
        activeFragment = pages[selected];
        returnTab = MainNavigationPolicy.returnTab(selected == 3 && state != null
                ? state.getInt("returnTab") : selected, privacy);
        ft.commitNow();
    }

    private boolean canNavigate() {
        return MainNavigationPolicy.canNavigate(getSupportFragmentManager().isStateSaved(),
                isFinishing(), isDestroyed());
    }

    @Override protected void onResumeFragments() {
        super.onResumeFragments();
        if (pendingNavigation != 0 && canNavigate()) {
            int target = pendingNavigation;
            pendingNavigation = 0;
            if (target == R.id.navSettings) openSettings();
            else bottomNav.setSelectedItemId(target);
        }
    }

    private void setupBottomNav() {
        bottomNav.setSaveEnabled(false);
        bottomNav.setSelectedItemId(navIds[returnTab]);
        bottomNav.setVisibility(activeFragment == settingsFragment ? View.GONE : View.VISIBLE);
        bottomNav.setOnItemSelectedListener(item -> {
            triggerHaptic(bottomNav, HapticFeedbackConstants.VIRTUAL_KEY);
            return navigate(item.getItemId());
        });
    }

    private boolean navigate(int id) {
        if (!canNavigate()) {
            if (!isFinishing() && !isDestroyed()) pendingNavigation = id;
            return false;
        }
        Fragment target;
        switch (MainNavigationPolicy.destinationFor(id, R.id.navRadar, R.id.navWorkshop,
                R.id.navHistory, R.id.navSettings)) {
            case HOME:
                target = radarFragment;
                break;
            case GROWTH:
                target = workshopFragment;
                workshopFragment.refreshUI();
                break;
            case HISTORY:
                target = historyFragment;
                historyFragment.loadHistoryData();
                break;
            case SETTINGS:
            default:
                target = settingsFragment;
                settingsFragment.refreshUI();
                break;
        }

        if (target == activeFragment) return true;

        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        ft.hide(activeFragment);
        ft.show(target);
        ft.commitNow();

        activeFragment = target;
        if (target != settingsFragment) returnTab = getTabIndex(target);
        bottomNav.setVisibility(target == settingsFragment ? View.GONE : View.VISIBLE);
        return true;
    }

    // ═══════════════════════════════════════════════════════════════
    // RadarFragment.Callback 实现
    // ═══════════════════════════════════════════════════════════════
    @Override public void onFaceCardClicked() {
        triggerHaptic(getWindow().getDecorView(), HapticFeedbackConstants.VIRTUAL_KEY);
        if (!checkCameraPermission()) {
            showCameraPermissionDialog();
            return;
        }
        latestEmotionResult = null;
        cardFaceResult.setVisibility(View.GONE);
        if (llRppgDisplay != null) llRppgDisplay.setVisibility(View.GONE);
        fragmentContainer().setVisibility(View.GONE);
        bottomNav.setVisibility(View.GONE);
        layoutCameraMode.animate().cancel();
        layoutCameraMode.setAlpha(0f);
        layoutCameraMode.setVisibility(View.VISIBLE);
        layoutCameraMode.animate().alpha(1f).setDuration(300).start();
        startRequestedCameraSession();
    }

    @Override public void onSOSClicked() {
        lastShakeTime = System.currentTimeMillis();
        showSOSCountdown();
    }

    @Override public void onTtsToggled() {
        boolean ttsOn = !isTtsEnabled();
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putBoolean(Constants.KEY_TTS, ttsOn).apply();
        updateTtsState(ttsOn);
        if (!ttsOn && tts != null && tts.isSpeaking()) tts.stop();
    }

    // ═══════════════════════════════════════════════════════════════
    // 语音覆盖层 — 四态管理 (idle / listening / result / unavailable)
    // ═══════════════════════════════════════════════════════════════

    private void openVoiceOverlay() {
        triggerHaptic(getWindow().getDecorView(), HapticFeedbackConstants.VIRTUAL_KEY);
        fragmentContainer().setVisibility(View.GONE);
        bottomNav.setVisibility(View.GONE);
        layoutVoiceMode.setAlpha(0f);
        layoutVoiceMode.setVisibility(View.VISIBLE);
        layoutVoiceMode.animate().alpha(1f).setDuration(260).start();

        if (voiceController != null && !voiceController.isAvailable()) {
            enterVoiceUnavailableState();
        } else {
            enterVoiceIdleState();
        }
    }

    private void enterVoiceIdleState() {
        showVoiceAvailableViews(true);
        if (tvVoiceStatus != null) {
            tvVoiceStatus.setText("点按下方按钮，说出此刻的感受。");
        }
        if (tvVoiceTranscript != null) {
            tvVoiceTranscript.setText("还没有开始。");
        }
        if (tvVoiceHint != null) {
            tvVoiceHint.setText(R.string.voice_provider_hint);
        }
        if (tvVoiceAction != null) {
            tvVoiceAction.setText("开始倾诉");
            tvVoiceAction.setTextColor(getColor(R.color.home_entry_voice));
        }
        if (tvVoiceInfoTitle != null) tvVoiceInfoTitle.setText("识别内容");
        // 恢复麦克风按钮正常外观
        resetVoiceMicAppearance();
    }

    private void enterVoiceListeningState() {
        showVoiceAvailableViews(true);
        if (tvVoiceStatus != null) tvVoiceStatus.setText("正在聆听…");
        if (tvVoiceTranscript != null) tvVoiceTranscript.setText("请自然说出此刻的感受。");
        if (tvVoiceHint != null) tvVoiceHint.setText("点按按钮可结束本次倾诉。");
        if (tvVoiceAction != null) {
            tvVoiceAction.setText("结束倾诉");
            tvVoiceAction.setTextColor(getColor(R.color.glass_ink_soft));
        }
    }

    private void enterVoiceResultState(String text, String gentleHint) {
        showVoiceAvailableViews(true);
        if (tvVoiceStatus != null) tvVoiceStatus.setText("已听见你的表达");
        if (tvVoiceTranscript != null) tvVoiceTranscript.setText(text);
        if (tvVoiceHint != null) tvVoiceHint.setText(gentleHint);
        if (tvVoiceAction != null) {
            tvVoiceAction.setText("再说一次");
            tvVoiceAction.setTextColor(getColor(R.color.home_entry_voice));
        }
        if (tvVoiceInfoTitle != null) tvVoiceInfoTitle.setText("识别内容");
    }

    /** 语音服务不可用 — 显示替代路径，不弹 Snackbar 骚扰用户 */
    private void enterVoiceUnavailableState() {
        showVoiceAvailableViews(false);
        // 更新信息卡片
        if (tvVoiceStatus != null) {
            tvVoiceStatus.setText("当前设备暂未启用语音识别服务");
        }
        if (tvVoiceTranscript != null) {
            tvVoiceTranscript.setText(R.string.voice_service_help);
        }
        if (tvVoiceHint != null) {
            tvVoiceHint.setText("这不是麦克风故障，也不会影响手动记录、回顾和成长功能。");
        }
        if (tvVoiceInfoTitle != null) tvVoiceInfoTitle.setText("为什么暂不可用？");
    }

    /** 切换可用/不可用两组视图 */
    private void showVoiceAvailableViews(boolean available) {
        if (voiceAvailableGroup != null) {
            voiceAvailableGroup.setVisibility(available ? View.VISIBLE : View.GONE);
        }
        if (voiceUnavailableGroup != null) {
            voiceUnavailableGroup.setVisibility(available ? View.GONE : View.VISIBLE);
        }
    }

    /** 恢复麦克风按钮正常外观 */
    private void resetVoiceMicAppearance() {
        if (ivVoiceMic != null) {
            ivVoiceMic.setAlpha(1f);
            ivVoiceMic.setColorFilter(getColor(R.color.home_entry_voice));
        }
        if (btnVoiceStartStop != null) {
            btnVoiceStartStop.setClickable(true);
            btnVoiceStartStop.setAlpha(1f);
        }
    }

    private void closeVoiceOverlay() {
        stopRecording();
        layoutVoiceMode.animate().cancel();
        layoutVoiceMode.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            layoutVoiceMode.setVisibility(View.GONE);
            layoutVoiceMode.setAlpha(1f);
            fragmentContainer().setVisibility(View.VISIBLE);
            bottomNav.setVisibility(View.VISIBLE);
        }).start();
    }

    @Override public void onVoicePageRequested() { openVoiceOverlay(); }

    @Override public void onVoiceButtonPressed() {
        beginVoiceRecognitionFromVoicePage();
    }

    private void startVoicePageRecording() {
        RuntimePermissionPolicy.NextAction audioPermissionAction =
                RuntimePermissionPolicy.nextAction(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                                == PackageManager.PERMISSION_GRANTED,
                        ActivityCompat.shouldShowRequestPermissionRationale(
                                this, Manifest.permission.RECORD_AUDIO));
        if (audioPermissionAction != RuntimePermissionPolicy.NextAction.ALREADY_GRANTED) {
            if (tvVoiceStatus != null) tvVoiceStatus.setText("需要麦克风权限");
            if (tvVoiceTranscript != null) tvVoiceTranscript.setText("授权后才能把你的声音转成文字。");
            if (audioPermissionAction == RuntimePermissionPolicy.NextAction.SHOW_RATIONALE) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("需要麦克风权限")
                        .setMessage("语音倾诉需要访问麦克风，用于将你说的话转成文字。录音数据仅用于本次识别。")
                        .setPositiveButton("允许", (d, w) -> requestAudioPermission())
                        .setNegativeButton("取消", null)
                        .show();
            } else {
                requestAudioPermission();
            }
            return;
        }

        if (voiceController != null && !voiceController.isAvailable()) {
            enterVoiceUnavailableState();
            showUserMessage("语音识别服务暂不可用，可先使用文字记录。");
            return;
        }

        isVoiceRecording = true;
        triggerHaptic(btnVoiceStartStop, HapticFeedbackConstants.VIRTUAL_KEY);
        voiceRecordStartTime = System.currentTimeMillis();
        if (tts != null && tts.isSpeaking()) tts.stop();
        radarVM.setRecording(true);
        radarVM.setVoiceListening();
        enterVoiceListeningState();
        startWaveAnimation();
        animateVoiceButton(true);
        // 启动系统语音识别；优先使用系统 RecognitionService，必要时降级为系统语音对话框。
        startVoiceCountdown();
        startVoiceRecognition();
    }

    private void beginVoiceRecognitionFromVoicePage() {
        // 先检查录音权限 — 独立请求，不捆绑相机
        RuntimePermissionPolicy.NextAction audioPermissionAction =
                RuntimePermissionPolicy.nextAction(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                                == PackageManager.PERMISSION_GRANTED,
                        ActivityCompat.shouldShowRequestPermissionRationale(
                                this, Manifest.permission.RECORD_AUDIO));
        if (audioPermissionAction != RuntimePermissionPolicy.NextAction.ALREADY_GRANTED) {
            if (audioPermissionAction == RuntimePermissionPolicy.NextAction.SHOW_RATIONALE) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("需要麦克风权限")
                        .setMessage("语音情绪识别需要访问麦克风，用于将你说的话转成文字。录音数据仅在本地处理。")
                        .setPositiveButton("允许", (d, w) -> requestAudioPermission())
                        .setNegativeButton("取消", null)
                        .show();
            } else {
                requestAudioPermission();
            }
            return;
        }
        // 检查系统语音服务是否可用
        if (voiceController != null && !voiceController.isAvailable()) {
            openVoiceOverlay();
            return;
        }
        // 等松手再提交，识别服务可能提前返回结果。
        if (isVoiceRecording) return;
        voiceResult.hold();
        isVoiceRecording = true;
        triggerHaptic(findViewById(R.id.btnContainerMain), HapticFeedbackConstants.VIRTUAL_KEY);
        voiceRecordStartTime = System.currentTimeMillis();
        if (tts != null && tts.isSpeaking()) tts.stop();
        radarVM.setRecording(true);
        radarVM.setVoiceListening();
        startWaveAnimation();
        animateVoiceButton(true);
        startVoiceCountdown();
        startVoiceRecognition();
    }

    private void animateVoiceButton(boolean pressed) {
        View container = layoutVoiceMode != null && layoutVoiceMode.getVisibility() == View.VISIBLE
                ? btnVoiceStartStop : findViewById(R.id.btnContainerMain);
        if (container == null) return;
        if (pressed) {
            if (!isVoiceRecording) return;
            // 缩小 + 启动脉冲循环
            container.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120)
                    .withEndAction(() -> {
                        if (!isVoiceRecording) return;
                        container.animate().scaleX(1.03f).scaleY(1.03f).setDuration(600)
                                .withEndAction(() -> {
                                    if (!isVoiceRecording) return;
                                    container.animate().scaleX(0.97f).scaleY(0.97f)
                                            .setDuration(600)
                                            .withEndAction(() -> animateVoiceButton(true))
                                            .start();
                                }).start();
                    }).start();
        } else {
            container.animate().cancel();
            container.animate().scaleX(1f).scaleY(1f).setDuration(250)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void startWaveAnimation() {
        runOnUiThread(() -> {
            View wave = findViewById(R.id.voiceWaveView);
            View sonar = findViewById(R.id.sonarRipple);
            View voiceModeWave = findViewById(R.id.voiceModeWaveView);
            View voiceModeSonar = findViewById(R.id.voiceModeSonarRipple);
            if (wave instanceof VoiceWaveView) ((VoiceWaveView) wave).start();
            if (sonar instanceof SonarRippleView) ((SonarRippleView) sonar).start();
            if (voiceModeWave instanceof VoiceWaveView) {
                voiceModeWave.setAlpha(0.92f);
                voiceModeWave.setElevation(8f);
                voiceModeWave.bringToFront();
                ((VoiceWaveView) voiceModeWave).start();
            }
            if (voiceModeSonar instanceof SonarRippleView) ((SonarRippleView) voiceModeSonar).start();
        });
    }

    private void stopWaveAnimation() {
        runOnUiThread(() -> {
            View wave = findViewById(R.id.voiceWaveView);
            View sonar = findViewById(R.id.sonarRipple);
            View voiceModeWave = findViewById(R.id.voiceModeWaveView);
            View voiceModeSonar = findViewById(R.id.voiceModeSonarRipple);
            if (wave instanceof VoiceWaveView) ((VoiceWaveView) wave).stop();
            if (sonar instanceof SonarRippleView) ((SonarRippleView) sonar).stop();
            if (voiceModeWave instanceof VoiceWaveView) ((VoiceWaveView) voiceModeWave).stop();
            if (voiceModeSonar instanceof SonarRippleView) ((SonarRippleView) voiceModeSonar).stop();
        });
    }

    private void startVoiceCountdown() {
        voiceCountdownSec = Constants.VOICE_AUTO_STOP_SEC;
        if (countdownHandler == null) countdownHandler = new android.os.Handler(getMainLooper());
        countdownRunnable = new Runnable() {
            @Override
            public void run() {
                voiceCountdownSec--;
                if (voiceCountdownSec > 0 && isVoiceRecording) {
                    radarVM.setVoiceButtonText(String.format(
                            getString(R.string.voice_countdown), voiceCountdownSec));
                    countdownHandler.postDelayed(this, 1000);
                } else if (voiceCountdownSec <= 0 && isVoiceRecording) {
                    finishRecording();
                }
            }
        };
        countdownHandler.postDelayed(countdownRunnable, 1000);
    }

    private void cancelVoiceCountdown() {
        if (countdownHandler != null && countdownRunnable != null) {
            countdownHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
    }

    @Override public void onVoiceButtonReleased() {
        finishRecording();
    }

    @Override public void onVoiceButtonCancelled() {
        stopRecording();
    }

    @Override public void onQuickMoodClicked() {
        triggerHaptic(getWindow().getDecorView(), HapticFeedbackConstants.VIRTUAL_KEY);
        showQuickMoodDialog();
    }

    @Override public void onDailyCareSecondaryClicked() {
        triggerHaptic(getWindow().getDecorView(), HapticFeedbackConstants.VIRTUAL_KEY);
        if (bottomNav != null) bottomNav.setSelectedItemId(R.id.navWorkshop);
    }

    /** 快速心情记录弹窗 — 复用 HistoryFragment 的心情打卡逻辑 */
    public void showQuickMoodDialog() {
        showQuickMoodDialog(-1);
    }

    public void showQuickMoodDialog(int progress) {
        int initial = progress < 0 ? -1 : new MoodSpectrumPolicy(progress).index;
        MoodDialogHelper.showMoodPicker(this, false, initial >= 0, initial,
                getString(R.string.mood_picker_title), (index, label, tag, note) -> {
                    backgroundExecutor.execute(() -> {
                        String title = index == initial
                                ? getString(R.string.tidal_record_score, label, progress)
                                : getString(R.string.tidal_record_label, label);
                        boolean saved = dbHelper.saveRecord("手动记录", title + (note.isEmpty() ? "" : "\n" + note),
                                MoodSelectionPolicy.isPositiveMood(index));
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            if (!saved) {
                                showUserMessage(getString(R.string.record_write_failed));
                                return;
                            }
                            updateStreakFromMain();
                            refreshDailyLoopSoon();
                            showUserMessage(getString(R.string.mood_picker_saved, label));
                        });
                    });
                });
    }

    private void updateStreakFromMain() {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault());
        String today = sdf.format(new java.util.Date());
        android.content.SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        String lastDate = prefs.getString(Constants.KEY_LAST_RECORD_DATE, "");
        int streak = prefs.getInt(Constants.KEY_STREAK_COUNT, 0);

        if (today.equals(lastDate)) return;
        if (!lastDate.isEmpty()) {
            try {
                java.util.Date last = sdf.parse(lastDate);
                java.util.Date now = sdf.parse(today);
                long diff = (now.getTime() - last.getTime()) / (1000 * 60 * 60 * 24);
                if (diff == 1) streak++;
                else streak = 1;
            } catch (Exception e) { streak = 1; }
        } else {
            streak = 1;
        }
        prefs.edit().putString(Constants.KEY_LAST_RECORD_DATE, today)
                .putInt(Constants.KEY_STREAK_COUNT, streak).apply();
    }

    private void refreshDailyLoopSoon() {
        findViewById(android.R.id.content).postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (radarFragment != null) radarFragment.refreshDailyLoop();
            if (historyFragment != null) historyFragment.loadHistoryData();
            if (workshopFragment != null) workshopFragment.refreshUI();
        }, 250);
    }

    private void finishRecording() {
        if (!isVoiceRecording) return;
        resetRecordingUi();
        voiceResult.release();
        if (voiceController != null) voiceController.finish();
    }

    private void stopRecording() {
        voiceResult.cancel();
        stopVoiceRecognition();
        resetRecordingUi();
    }

    private void resetRecordingUi() {
        cancelVoiceCountdown();
        if (!isVoiceRecording) return;
        isVoiceRecording = false;
        stopWaveAnimation();
        triggerHaptic(btnVoiceStartStop, HapticFeedbackConstants.VIRTUAL_KEY);
        animateVoiceButton(false);
        radarVM.setRecording(false);
        enterVoiceIdleState();
    }

    // ═══════════════════════════════════════════════════════════════
    // 覆盖层交互 (Camera / Breathing)
    // ═══════════════════════════════════════════════════════════════
    private void setupOverlayInteractions() {
        new CameraOverlayCoordinator(new CameraOverlayCoordinator.Host() {
            @Override
            public void performActionHaptic(View source) {
                triggerHaptic(source, HapticFeedbackConstants.VIRTUAL_KEY);
            }

            @Override
            public void closeCameraOverlay() {
                MainActivity.this.closeCameraOverlay();
            }

            @Override
            public void flipCamera(View source) {
                source.animate().rotationBy(180).setDuration(300).start();
                latestEmotionResult = null;
                if (cameraController != null) cameraController.flipCamera();
            }

            @Override
            public void captureFaceScore() {
                MainActivity.this.captureFaceScore();
            }

            @Override
            public void saveCaptureResult() {
                MainActivity.this.saveCaptureResult();
            }

            @Override
            public void discardCaptureResult() {
                MainActivity.this.discardCaptureResult();
            }
        }).bind(findViewById(R.id.btnCloseCamera), findViewById(R.id.btnFlipCamera),
                btnCaptureFace, btnSaveCapture, btnDiscardCapture);

        if (btnCloseVoice != null) {
            btnCloseVoice.setOnClickListener(v -> closeVoiceOverlay());
        }
        if (btnVoiceStartStop != null) {
            btnVoiceStartStop.setOnClickListener(v -> {
                if (voiceController != null && !voiceController.isAvailable()) {
                    showUserMessage("语音识别服务暂不可用，可先使用文字记录。");
                    return;
                }
                if (isVoiceRecording) {
                    finishRecording();
                } else {
                    startVoicePageRecording();
                }
            });
        }
        // 语音不可用时的替代操作
        if (btnVoiceAltRecord != null) {
            btnVoiceAltRecord.setOnClickListener(v -> {
                closeVoiceOverlay();
                showQuickMoodDialog();
            });
        }
        if (tvVoiceHelpLink != null) {
            tvVoiceHelpLink.setOnClickListener(v -> {
                showUserMessage("请前往系统设置 → 语言与输入法 → 启用系统语音输入或语音助手");
            });
        }

        new SosOverlayCoordinator(new SosOverlayCoordinator.Host() {
            @Override
            public void performActionHaptic(View source) {
                triggerHaptic(source, HapticFeedbackConstants.VIRTUAL_KEY);
            }

            @Override
            public void stopBreathingIntervention() {
                MainActivity.this.stopBreathingIntervention();
            }

            @Override
            public void dialHotline() {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(MainActivity.this)
                        .setMessage("打开系统拨号界面？是否拨出由你决定。")
                        .setNegativeButton(R.string.dialog_cancel, null)
                        .setPositiveButton("打开拨号界面", (d, w) -> {
                            try {
                                startActivity(new Intent(Intent.ACTION_DIAL,
                                        Uri.parse("tel:" + Constants.HOTLINE_NUMBER)));
                            } catch (android.content.ActivityNotFoundException ignored) {
                                showUserMessage("设备没有可用的拨号应用。");
                            }
                        }).show();
            }
        }).bind(btnCloseBreath, btnCallHotline);
    }

    // ═══════════════════════════════════════════════════════════════
    // 拍照打分 — 核心功能
    // ═══════════════════════════════════════════════════════════════
    private void captureFaceScore() {
        FaceAnalyzer.EmotionResult r = latestEmotionResult;
        if (r == null) {
            showUserMessage("尚未检测到面部，请正对摄像头");
            return;
        }

        // 显示结果卡片
        int displayScore = FaceCaptureScorePolicy.displayScore(r.weightedScore);
        tvCaptureScore.setText(String.valueOf(displayScore));
        tvCaptureEmotions.setText(getString(R.string.capture_ranked, r.prob1, r.prob2, r.prob3));
        cardFaceResult.setVisibility(View.VISIBLE);
        cardFaceResult.setAlpha(0f);
        cardFaceResult.setScaleX(0.85f);
        cardFaceResult.setScaleY(0.85f);
        cardFaceResult.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(280)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        // 拍照按钮视觉反馈
        btnCaptureFace.animate()
                .scaleX(1.15f).scaleY(1.15f)
                .setDuration(120)
                .withEndAction(() ->
                    btnCaptureFace.animate().scaleX(1f).scaleY(1f).setDuration(150).start())
                .start();
    }

    private void closeCameraOverlay() {
        latestEmotionResult = null;
        if (cameraController != null) cameraController.release();
        if (llRppgDisplay != null) llRppgDisplay.setVisibility(View.GONE);
        layoutCameraMode.animate().cancel();
        layoutCameraMode.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            layoutCameraMode.setVisibility(View.GONE);
            layoutCameraMode.setAlpha(1f);
            fragmentContainer().setVisibility(View.VISIBLE);
            bottomNav.setVisibility(View.VISIBLE);
        }).start();
    }

    private void saveCaptureResult() {
        FaceAnalyzer.EmotionResult r = latestEmotionResult;
        if (r == null) return;

        FaceCaptureRecord record = FaceCaptureRecord.create(r.weightedScore,
                r.prob1, r.prob2, r.prob3);

        faceCapturePersistence.save(record);
    }

    private void discardCaptureResult() {
        showUserMessage("已丢弃");
        resetCaptureUI();
    }

    private void resetCaptureUI() {
        cardFaceResult.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            cardFaceResult.setVisibility(View.GONE);
            cardFaceResult.setAlpha(1f);
        }).start();
    }

    // ═══════════════════════════════════════════════════════════════
    // SOS / 呼吸 / 短信
    // ═══════════════════════════════════════════════════════════════
    private void triggerSOSButton(boolean show) {
        runOnUiThread(() -> radarVM.setSosVisible(show));
    }

    private void showSOSCountdown() {
        if (sosController != null) sosController.showCountdown();
    }

    private void stopBreathingIntervention() {
        lastShakeTime = System.currentTimeMillis();
        if (breathingHaptic != null) breathingHaptic.stop();
        if (sosController != null) sosController.stopBreathingIntervention();
    }

    // ═══════════════════════════════════════════════════════════════
    // 设置变更回调 (供 SettingsFragment 调用)
    // ═══════════════════════════════════════════════════════════════
    public void onTtsSettingChanged(boolean enabled) { updateTtsState(enabled); }
    public void stopAiPresentation() {
        radarVM.clearAiResponse();
        if (radarFragment != null) radarFragment.stopTyping();
        if (tts != null) tts.stop();
    }

    public void clearHistory() {
        aiSession().cancelActiveRequests();
        stopAiPresentation();
        backgroundExecutor.execute(dbHelper::clearAllRecords);
    }

    public AiSession aiSession() { return AppResources.get(this).ai; }
    public void onEmotionCalibrationChanged(String profileValue) {
        if (faceAnalyzer != null) {
            faceAnalyzer.setCalibrationProfile(
                    EmotionCalibrationProfile.fromStorageString(profileValue));
        }
        showUserMessage("表情校准已更新");
    }
    public void onPrivacyModeChanged() { applyPrivacyMode(); }

    /** B1: 为手动记录提供 AI 情绪解读 */
    public void requestManualMoodAnalysis(String moodDetail) {
        if (!aiSession().allowed()) {
            showUserMessage(getString(R.string.ai_local_hint));
            return;
        }
        deepSeekClient.call("手动记录 情绪分析", moodDetail, "手动记录", "室内环境");
    }

    public void requestWeeklyAiFeedback(String localReport,
                                        DeepSeekClient.SimpleAiCallback callback) {
        deepSeekClient.weekly(localReport, callback);
    }

    private void requestFaceCaptureAiFeedback(FaceCaptureRecord record) {
        if (!aiSession().allowed() || !canNavigate()) return;
        String physiologicalContext = currentPhysiologySummary();
        String faceAndPhysiologyDetail = record.detail + "\n生理趋势: " + physiologicalContext;
        deepSeekClient.face(faceAndPhysiologyDetail, currentLightDesc, new DeepSeekClient.SimpleAiCallback() {
            @Override
            public void onStarted() {
                runOnUiThread(() -> showUserMessage("AI 正在解读面容结果..."));
            }

            @Override
            public void onResponse(String replyText) {
                saveAiRecord("AI 面容反馈",
                        "面容结果: " + faceAndPhysiologyDetail + "\n回复: " + replyText,
                        record.isPositive);
                runOnUiThread(() -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(MainActivity.this)
                        .setTitle("AI 面容反馈")
                        .setMessage(replyText)
                        .setPositiveButton("知道了", null)
                        .show());
            }

            @Override
            public void onError(String errorMessage) {
                runOnUiThread(() -> showUserMessage(errorMessage));
            }
        });
    }

    private String currentPhysiologySummary() {
        RppgAnalyzer.RppgResult result = latestRppgResult;
        if (result == null || !result.hasBpm() || result.confidence <= 0.3f) {
            return RppgDisplayPolicy.referenceHrvText(
                    RppgDisplayPolicy.referenceHrvMs(physiologyRandom));
        }
        return result.summaryText();
    }

    private void updateTtsState(boolean enabled) {
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putBoolean(Constants.KEY_TTS, enabled).apply();
        radarVM.setTtsIcon(enabled ? R.drawable.ic_tts_on : R.drawable.ic_tts_off);
    }

    // ═══════════════════════════════════════════════════════════════
    // 公开访问器 (供 Fragments 获取共享资源)
    // ═══════════════════════════════════════════════════════════════
    public EmoDatabaseHelper getDbHelper() { return dbHelper; }
    public ExecutorService getBackgroundExecutor() { return backgroundExecutor; }
    private boolean isTtsEnabled() {
        return getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(Constants.KEY_TTS, Constants.DEFAULT_TTS);
    }
    private SecureStorage secureStorage() { return new SecureStorage(this); }
    private View fragmentContainer() { return findViewById(R.id.fragmentContainer); }

    // ═══════════════════════════════════════════════════════════════
    // 传感器
    // ═══════════════════════════════════════════════════════════════
    @Override protected void onResume() {
        super.onResume();
        if (accelerometer != null) sensorManager.registerListener(this, accelerometer,
                SensorManager.SENSOR_DELAY_NORMAL);
        applyPrivacyMode();
    }
    @Override protected void onPause() {
        if (voiceController != null && !voiceController.isUsingIntentFallback()) stopRecording();
        if (layoutCameraMode != null && layoutCameraMode.getVisibility() == View.VISIBLE) {
            closeCameraOverlay();
        }
        if (sosController != null) sosController.cancelCountdown();
        super.onPause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }
    @Override protected void onStop() {
        if (deepSeekClient != null) deepSeekClient.cancel();
        stopAiPresentation();
        super.onStop();
        // 隐私模式：切后台时自动返回 Radar 页
        if (getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(Constants.KEY_PRIVACY_MODE, false)) {
            if (bottomNav != null && (activeFragment != radarFragment || pendingNavigation != 0)) {
                if (canNavigate()) bottomNav.setSelectedItemId(R.id.navRadar);
                else pendingNavigation = R.id.navRadar;
            }
        }
    }

    private void applyPrivacyMode() {
        boolean enabled = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(Constants.KEY_PRIVACY_MODE, false);
        if (enabled) {
            getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
                    android.view.WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        if (layoutBreathing.getVisibility() == View.VISIBLE) return;

        float x = event.values[0], y = event.values[1], z = event.values[2];
        float gForce = (float) Math.sqrt(x*x + y*y + z*z) / SensorManager.GRAVITY_EARTH;

        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        float threshold = prefs.getFloat(Constants.KEY_SHAKE_THRESH, Constants.DEFAULT_SHAKE_THRESHOLD);

        if (gForce > threshold) {
            long now = System.currentTimeMillis();
            if (now - lastShakeTime > Constants.SHAKE_COOLDOWN_MS) {
                lastShakeTime = now;
                showSOSCountdown();
            }
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    // ═══════════════════════════════════════════════════════════════
    // 相机 + 面容分析
    // ═══════════════════════════════════════════════════════════════
    private void startCamera() {
        showReferenceHrvDisplay();
        latestEmotionResult = null;
        if (cameraController != null) cameraController.startCamera();
    }

    private void startRequestedCameraSession() {
        if (!CameraSessionPolicy.shouldStart(checkCameraPermission(), true)) {
            return;
        }
        startCamera();
    }

    private void startVoiceRecognition() {
        if (voiceController != null) voiceController.start();
    }

    private void stopVoiceRecognition() {
        if (voiceController != null) voiceController.stop();
    }

    private void handleVoiceResult(String text, VoiceFeatureAnalyzer.Result features) {
        if (!canNavigate()) return;
        if (text.isEmpty()) {
            radarVM.setVoiceNotHeard();
            return;
        }
        if (features == null) {
            float durationSec = Math.max(0.5f,
                    (System.currentTimeMillis() - voiceRecordStartTime) / 1000f);
            features = VoiceFeatureAnalyzer.analyze(text, durationSec, 0f, 0f, 0);
        }

        radarVM.setVoiceResult("\"" + text + "\"",
                features.summary);
        // 温和语速解读 — 供 UI 展示，不发往 AI
        String gentleHint = VoiceFeatureAnalyzer.gentleDescription(features);
        radarVM.setVoiceGentleHint(gentleHint);
        if (layoutVoiceMode.getVisibility() != View.VISIBLE) openVoiceOverlay();
        enterVoiceResultState(text, gentleHint);
        if (aiSession().allowed()) {
            deepSeekClient.call(currentFaceTop3Desc, text, features.summary, currentLightDesc);
        }
    }


    // ═══════════════════════════════════════════════════════════════
    // 权限
    // ═══════════════════════════════════════════════════════════════
    private boolean checkCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean checkSmsPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                Constants.PERM_AUDIO);
    }

    private void requestCameraPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.CAMERA}, Constants.PERM_CAMERA);
    }

    private void requestSmsPermission() {
        RuntimePermissionPolicy.NextAction smsPermissionAction = RuntimePermissionPolicy.nextAction(
                checkSmsPermission(), ActivityCompat.shouldShowRequestPermissionRationale(
                        this, Manifest.permission.SEND_SMS));
        if (smsPermissionAction == RuntimePermissionPolicy.NextAction.ALREADY_GRANTED) {
            return;
        }
        if (smsPermissionAction == RuntimePermissionPolicy.NextAction.SHOW_RATIONALE) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.perm_sms_title)
                    .setMessage(R.string.perm_sms_rationale)
                    .setPositiveButton(R.string.perm_authorize, (d, w) ->
                            ActivityCompat.requestPermissions(this,
                                    new String[]{Manifest.permission.SEND_SMS}, Constants.PERM_SMS))
                    .setNegativeButton(getString(R.string.dialog_cancel), null).show();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.SEND_SMS}, Constants.PERM_SMS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] perms,
                                           @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, perms, results);
        if (requestCode == Constants.PERM_AUDIO) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                showUserMessage("麦克风权限已开启，现在可以对语音按钮说话了");
            } else {
                if (results.length > 0) explainDenial(Manifest.permission.RECORD_AUDIO);
            }
        } else if (requestCode == Constants.PERM_CAMERA) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                onFaceCardClicked();
            } else {
                if (cameraController != null) cameraController.release();
                if (results.length > 0) explainDenial(Manifest.permission.CAMERA);
            }
        } else if (requestCode == Constants.PERM_SMS && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            showUserMessage("短信权限已开启。再次进入 SOS 并确认后才会发送。");
        } else if (requestCode == Constants.PERM_SMS) {
            showUserMessage("未获得短信权限，SOS 将只启动呼吸干预，不会发送短信");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VoiceRecognitionController.REQUEST_CODE_SYSTEM_VOICE
                && voiceController != null) {
            voiceController.handleActivityResult(resultCode, data);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 工具方法
    // ═══════════════════════════════════════════════════════════════
    private void bindActivityViews() {
        bottomNav = findViewById(R.id.bottomNav);
        layoutBreathing = findViewById(R.id.layoutBreathing);
        layoutCameraMode = findViewById(R.id.layoutCameraMode);
        layoutVoiceMode = findViewById(R.id.layoutVoiceMode);
        viewFinder = findViewById(R.id.viewFinder);
        tvCameraFaceEmoji = findViewById(R.id.tvCameraFaceEmoji);
        tvCameraFaceState = findViewById(R.id.tvCameraFaceState);
        tvCameraProb1 = findViewById(R.id.tvCameraProb1);
        tvCameraProb2 = findViewById(R.id.tvCameraProb2);
        tvCameraProb3 = findViewById(R.id.tvCameraProb3);
        tvBreathText = findViewById(R.id.tvBreathText);
        breathCircle = findViewById(R.id.breathCircle);
        breathOverlay = findViewById(R.id.breathOverlay);
        btnCloseBreath = findViewById(R.id.btnCloseBreath);
        btnCallHotline = findViewById(R.id.btnCallHotline);
        // 拍照打分
        btnCaptureFace = findViewById(R.id.btnCaptureFace);
        cardFaceResult = findViewById(R.id.cardFaceResult);
        btnSaveCapture = findViewById(R.id.btnSaveCapture);
        btnDiscardCapture = findViewById(R.id.btnDiscardCapture);
        tvCaptureScore = findViewById(R.id.tvCaptureScore);
        tvCaptureEmotions = findViewById(R.id.tvCaptureEmotions);
        btnCloseVoice = findViewById(R.id.btnCloseVoice);
        btnVoiceStartStop = findViewById(R.id.btnVoiceStartStop);
        tvVoiceStatus = findViewById(R.id.tvVoiceStatus);
        tvVoiceTranscript = findViewById(R.id.tvVoiceTranscript);
        tvVoiceHint = findViewById(R.id.tvVoiceHint);
        tvVoiceAction = findViewById(R.id.tvVoiceAction);
        // 语音不可用状态视图
        voiceAvailableGroup = findViewById(R.id.voiceAvailableGroup);
        voiceUnavailableGroup = findViewById(R.id.voiceUnavailableGroup);
        btnVoiceAltRecord = findViewById(R.id.btnVoiceAltRecord);
        btnVoiceUnavailableHint = findViewById(R.id.btnVoiceUnavailableHint);
        tvVoiceHelpLink = findViewById(R.id.tvVoiceHelpLink);
        ivVoiceMic = findViewById(R.id.ivVoiceMic);
        cvVoiceInfo = findViewById(R.id.cvVoiceInfo);
        tvVoiceInfoTitle = findViewById(R.id.tvVoiceInfoTitle);
        // 实验性 rPPG
        llRppgDisplay = findViewById(R.id.llRppgDisplay);
        tvRppgBpm = findViewById(R.id.tvRppgBpm);
        tvRppgQuality = findViewById(R.id.tvRppgQuality);
        tvRppgHrv = findViewById(R.id.tvRppgHrv);
    }

    /** 实验性 rPPG 心率显示更新 */
    private void updateRppgDisplay(RppgAnalyzer.RppgResult result) {
        if (llRppgDisplay == null || tvRppgBpm == null || tvRppgQuality == null) return;

        if (result.hasBpm() && result.confidence > 0.3f) {
            latestRppgResult = result;
            llRppgDisplay.setVisibility(View.VISIBLE);
            tvRppgBpm.setText(result.bpmText());
            if (tvRppgHrv != null) {
                tvRppgHrv.setText(getString(R.string.hrv_confidence, result.hrvText(), result.confidenceText()));
            }
            if (result.confidence > 0.6f) {
                tvRppgQuality.setText("信号好");
                tvRppgQuality.setTextColor(0xFF10B981);
            } else {
                tvRppgQuality.setText("实验性");
                tvRppgQuality.setTextColor(0xFF71717A);
            }
        } else if (result.signalQuality > 20) {
            latestRppgResult = null;
            llRppgDisplay.setVisibility(View.VISIBLE);
            tvRppgBpm.setText("...");
            tvRppgQuality.setText("采集中");
            tvRppgQuality.setTextColor(0xFF71717A);
            if (tvRppgHrv != null) {
                tvRppgHrv.setText(RppgDisplayPolicy.referenceHrvText(
                        RppgDisplayPolicy.referenceHrvMs(physiologyRandom)));
            }
        }
        // signalQuality太低时保持隐藏，避免闪烁不靠谱的数字
    }

    private void showReferenceHrvDisplay() {
        latestRppgResult = null;
        if (llRppgDisplay == null || tvRppgBpm == null || tvRppgQuality == null) return;
        llRppgDisplay.setVisibility(View.VISIBLE);
        tvRppgBpm.setText("--");
        tvRppgQuality.setText("参考");
        tvRppgQuality.setTextColor(0xFF71717A);
        if (tvRppgHrv != null) {
            tvRppgHrv.setText(RppgDisplayPolicy.referenceHrvText(
                    RppgDisplayPolicy.referenceHrvMs(physiologyRandom)));
        }
    }

    private void hideRppgDisplay() {
        if (llRppgDisplay != null) {
            llRppgDisplay.setVisibility(View.GONE);
        }
        latestRppgResult = null;
    }

    private void explainDenial(String permission) {
        boolean camera = Manifest.permission.CAMERA.equals(permission);
        boolean retry = RuntimePermissionPolicy.afterDenial(
                ActivityCompat.shouldShowRequestPermissionRationale(this, permission))
                == RuntimePermissionPolicy.Denial.RETRY;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(camera ? "相机未开启" : "麦克风未开启")
                .setMessage((camera ? "相机用于在本机分析面容。" : "麦克风用于通过系统语音服务转写文字。")
                        + (retry ? "你可以重新授权，也可以继续手动记录。" : "如需使用，请到系统设置中开启权限。手动记录仍可使用。"))
                .setPositiveButton(retry ? "重新授权" : "打开设置", (dialog, which) -> {
                    if (!retry) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (android.content.ActivityNotFoundException ignored) {
                            showUserMessage("请在系统设置的应用权限中开启。");
                        }
                    } else if (camera) requestCameraPermission();
                    else requestAudioPermission();
                })
                .setNegativeButton("暂不开启", null).show();
    }

    private void showCameraPermissionDialog() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("需要相机权限")
                .setMessage("相机仅用于本地面容状态分析，不会上传相机画面。不开启时，你仍可使用手动记录和语音倾诉。")
                .setPositiveButton("允许相机", (d, w) -> requestCameraPermission())
                .setNegativeButton("暂不授权", null)
                .show();
    }

    private void showUserMessage(String message) {
        if (message == null || message.trim().isEmpty() || isFinishing()) return;
        View rootView = findViewById(android.R.id.content);
        Snackbar snackbar = Snackbar.make(rootView, message, Snackbar.LENGTH_LONG)
                .setTextColor(getColor(R.color.tide_on_cta));
        if (bottomNav != null && bottomNav.getVisibility() == View.VISIBLE) {
            snackbar.setAnchorView(bottomNav);
        }
        snackbar.show();
    }

    private void setupBreathingCircleBackground() {
        GradientDrawable bthBg = new GradientDrawable();
        bthBg.setShape(GradientDrawable.OVAL);
        bthBg.setColor(ContextCompat.getColor(this, R.color.overlay_white));
        breathCircle.setBackground(bthBg);
    }

    private void loadPreferences() {
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        radarVM.setTtsIcon(prefs.getBoolean(Constants.KEY_TTS, Constants.DEFAULT_TTS)
                ? R.drawable.ic_tts_on : R.drawable.ic_tts_off);
        if (faceAnalyzer != null) {
            faceAnalyzer.setCalibrationProfile(EmotionCalibrationProfile.fromStorageString(
                    prefs.getString(Constants.KEY_EMOTION_CALIBRATION, "")));
        }
        // 同步呼吸触觉引导开关
        if (breathingHaptic != null) {
            breathingHaptic.setEnabled(
                    prefs.getBoolean(Constants.KEY_HAPTIC, Constants.DEFAULT_HAPTIC));
        }
    }

    private void triggerHaptic(View view, int feedbackConstant) {
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        if (prefs.getBoolean(Constants.KEY_HAPTIC, Constants.DEFAULT_HAPTIC) && view != null) {
            view.performHapticFeedback(feedbackConstant);
        }
    }

    private void saveAiRecord(String type, String detail, boolean positive) {
        AiSession ai = aiSession();
        EmoDatabaseHelper database = dbHelper;
        ai.enqueueWrite(backgroundExecutor, () -> database.saveRecord(type, detail, positive));
    }

    private void saveToDatabase(String type, String detail, boolean positive) {
        backgroundExecutor.execute(() -> dbHelper.saveRecord(type, detail, positive));
    }

    private int getEmotionIcon(String emoji) {
        switch (emoji) {
            case "😆": return R.drawable.ic_emotion_joy;
            case "😭": return R.drawable.ic_emotion_sad;
            case "😟": return R.drawable.ic_emotion_tense;
            case "😱": return R.drawable.ic_emotion_surprise;
            case "🥱": return R.drawable.ic_emotion_fatigue;
            case "😐": return R.drawable.ic_emotion_calm;
            default:   return R.drawable.ic_face_scan;
        }
    }

    private void showFirstLaunchGuide() {
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        if (prefs.getBoolean(Constants.KEY_FIRST_LAUNCH, false)) return;
        prefs.edit().putBoolean(Constants.KEY_FIRST_LAUNCH, true).apply();

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(OnboardingNarrative.title())
                .setMessage(OnboardingNarrative.message())
                .setPositiveButton(OnboardingNarrative.primaryActionLabel(),
                        (dialog, which) -> showFocusGoalDialog())
                .setCancelable(false)
                .show();
    }

    private void showFocusGoalDialog() {
        String[] goals = {"建立记录习惯", "减压", "睡眠前整理", "识别低落周期"};
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        String current = prefs.getString(Constants.KEY_FOCUS_GOAL, Constants.DEFAULT_FOCUS_GOAL);
        int checked = 0;
        for (int i = 0; i < goals.length; i++) {
            if (goals[i].equals(current)) {
                checked = i;
                break;
            }
        }

        final int[] selected = {checked};
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("这段时间你更想关注什么？")
                .setSingleChoiceItems(goals, checked, (dialog, which) -> selected[0] = which)
                .setPositiveButton("开始", (dialog, which) -> {
                    prefs.edit().putString(Constants.KEY_FOCUS_GOAL, goals[selected[0]]).apply();
                    if (radarFragment != null) radarFragment.refreshDailyLoop();
                    showUserMessage("已设置目标：" + goals[selected[0]]);
                })
                .setCancelable(false)
                .show();
    }

    @Override protected void onDestroy() {
        if (deepSeekClient != null) deepSeekClient.cancel();
        super.onDestroy();
        cancelVoiceCountdown();
        if (breathingEngine != null) breathingEngine.stop();
        if (breathingHaptic != null) breathingHaptic.stop();
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (cameraController != null) cameraController.release();
        cameraExecutor.shutdown();
        if (voiceController != null) voiceController.stop();
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }
}
