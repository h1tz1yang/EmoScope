package com.example.emoscope;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Owns CameraX and MediaPipe wiring. The activity receives only UI-ready events.
 */
public class CameraEmotionController {

    public interface Callback {
        void onLightState(int iconRes, String description, int luminance);
        void onFaceBlendshapes(List<List<Category>> blendshapes, long timestampMs);
        void onNoFace();
        void onCameraError(String message);
        /** 实验性 rPPG 心率更新（每3秒触发一次） */
        void onRppgUpdate(RppgAnalyzer.RppgResult result);
    }

    private final Context context;
    private final LifecycleOwner lifecycleOwner;
    private final PreviewView viewFinder;
    private final ExecutorService backgroundExecutor;
    private final Callback callback;
    private final AtomicBoolean faceDetectionInFlight = new AtomicBoolean(false);

    private volatile long generation;
    private ProcessCameraProvider cameraProvider;
    private FaceLandmarker faceLandmarker;
    private int lensFacing = CameraSelector.LENS_FACING_FRONT;
    private long lastFaceDetectionMs = 0;
    private volatile long lastConfirmedFaceMs = 0;
    private final SignalUpdateGate lightUpdateGate = new SignalUpdateGate(450, 10);

    // ── 实验性 rPPG ──
    private final RppgAnalyzer rppgAnalyzer = new RppgAnalyzer();

    public CameraEmotionController(Context context, LifecycleOwner lifecycleOwner,
                                   PreviewView viewFinder,
                                   ExecutorService backgroundExecutor,
                                   Callback callback) {
        this.context = context.getApplicationContext();
        this.lifecycleOwner = lifecycleOwner;
        this.viewFinder = viewFinder;
        this.backgroundExecutor = backgroundExecutor;
        this.callback = callback;
    }

    private void setupVisualEngine(long session) {
        try {
            BaseOptions base = BaseOptions.builder()
                    .setModelAssetPath(Constants.FACELANDMARKER_MODEL).build();
            FaceLandmarker.FaceLandmarkerOptions options =
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                            .setBaseOptions(base)
                            .setRunningMode(RunningMode.LIVE_STREAM)
                            .setResultListener((result, image) -> dispatch(session,
                                    () -> onFaceAnalyzed(result, image)))
                            .setErrorListener(error -> dispatch(session,
                                    () -> faceDetectionInFlight.set(false)))
                            .setNumFaces(1)
                            .setOutputFaceBlendshapes(true)
                            .build();
            faceLandmarker = FaceLandmarker.createFromOptions(context, options);
        } catch (Throwable t) {
            Log.e(Constants.TAG, "FaceLandmarker init failed", t);
            callback.onCameraError("暂时无法加载面容分析模型。请重试，或使用快速记录。");
        }
    }

    private void dispatch(long session, Runnable action) {
        ContextCompat.getMainExecutor(context).execute(() -> {
            if (session == generation) action.run();
        });
    }

    public void startCamera() {
        release();
        long session = generation;
        if (!context.getPackageManager().hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_CAMERA_ANY)) {
            callback.onCameraError("设备没有可用相机。你仍可使用快速记录。");
            return;
        }
        setupVisualEngine(session);
        if (faceLandmarker == null || session != generation) return;
        ListenableFuture<ProcessCameraProvider> future;
        try {
            future = ProcessCameraProvider.getInstance(context);
        } catch (RuntimeException error) {
            release();
            callback.onCameraError("相机暂不可用。请关闭其他占用相机的应用后重试。");
            return;
        }
        future.addListener(() -> {
            if (session != generation) return;
            try {
                cameraProvider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build();
                analysis.setAnalyzer(backgroundExecutor, proxy -> analyzeFrame(proxy, session));

                cameraProvider.bindToLifecycle(lifecycleOwner,
                        new CameraSelector.Builder().requireLensFacing(lensFacing).build(),
                        preview, analysis);
            } catch (Exception e) {
                release();
                Log.e(Constants.TAG, "Camera bind failed", e);
                callback.onCameraError("相机启动失败，请检查权限或确认没有其他应用正在使用相机");
            }
        }, ContextCompat.getMainExecutor(context));
    }

    public void flipCamera() {
        lensFacing = (lensFacing == CameraSelector.LENS_FACING_FRONT)
                ? CameraSelector.LENS_FACING_BACK : CameraSelector.LENS_FACING_FRONT;
        startCamera();
    }

    public synchronized void release() {
        generation++;
        if (cameraProvider != null) cameraProvider.unbindAll();
        cameraProvider = null;
        if (faceLandmarker != null) faceLandmarker.close();
        faceLandmarker = null;
        faceDetectionInFlight.set(false);
        lastConfirmedFaceMs = lastFaceDetectionMs = 0;
        rppgAnalyzer.reset();
    }

    private synchronized void analyzeFrame(androidx.camera.core.ImageProxy proxy, long session) {
        try {
            if (session != generation) return;
            ByteBuffer buffer = proxy.getPlanes()[0].getBuffer();
            int avgLuminance = averageLuminance(buffer);

            long now = System.currentTimeMillis();

            // ── 实验性 rPPG：仅在人脸近期稳定出现时采样，避免把背景误判为脉搏信号 ──
            if (now - lastConfirmedFaceMs <= 1800L) {
                float greenMean = sampleFaceRoiGreen(buffer, proxy.getWidth(), proxy.getHeight());
                rppgAnalyzer.addSample(greenMean, now);
                if (rppgAnalyzer.shouldProcess()) {
                    RppgAnalyzer.RppgResult rppgResult = rppgAnalyzer.process();
                    dispatch(session, () -> callback.onRppgUpdate(rppgResult));
                }
            } else {
                rppgAnalyzer.reset();
            }

            if (lightUpdateGate.shouldUpdate(now, avgLuminance)) {
                dispatch(session, () -> callback.onLightState(lightIcon(avgLuminance), lightDescription(avgLuminance), avgLuminance));
            }

            boolean canRunFaceDetection = faceLandmarker != null
                    && now - lastFaceDetectionMs >= Constants.FACE_DETECTION_INTERVAL_MS
                    && faceDetectionInFlight.compareAndSet(false, true);
            if (canRunFaceDetection) {
                lastFaceDetectionMs = now;
                Bitmap bitmap = proxy.toBitmap();
                if (bitmap != null) {
                    try {
                        faceLandmarker.detectAsync(
                                new BitmapImageBuilder(bitmap).build(),
                                proxy.getImageInfo().getTimestamp() / 1000000);
                    } catch (Throwable t) {
                        faceDetectionInFlight.set(false);
                        Log.e(Constants.TAG, "FaceLandmarker detectAsync failed", t);
                    }
                } else {
                    faceDetectionInFlight.set(false);
                }
            }
        } catch (Throwable t) {
            faceDetectionInFlight.set(false);
            Log.e(Constants.TAG, "Camera analysis failed", t);
        } finally {
            proxy.close();
        }
    }

    /**
     * 从RGBA帧的中央上部ROI（额头区域）采样绿色通道均值，用于实验性rPPG心率检测。
     * ROI: 水平居中30%宽度 × 垂直上方25%高度。
     */
    private float sampleFaceRoiGreen(ByteBuffer buffer, int width, int height) {
        try {
            // ROI 定义：中央上部（额头通常在此区域）
            int roiX = width * 35 / 100;
            int roiY = height * 10 / 100;
            int roiW = width * 30 / 100;
            int roiH = height * 25 / 100;

            int sampleStep = 3; // 每隔3个像素采样
            long total = 0;
            int count = 0;

            int bufferStart = buffer.position();
            for (int y = roiY; y < roiY + roiH && y < height; y += sampleStep) {
                for (int x = roiX; x < roiX + roiW && x < width; x += sampleStep) {
                    int pixelOffset = bufferStart + (y * width + x) * 4;
                    if (pixelOffset + 2 < buffer.limit()) {
                        // RGBA: offset+1 = Green
                        total += (buffer.get(pixelOffset + 1) & 0xFF);
                        count++;
                    }
                }
            }

            return count > 0 ? (float) total / count : 128f;
        } catch (Exception e) {
            return 128f;
        }
    }

    private int averageLuminance(ByteBuffer buffer) {
        int sampleStep = Constants.LUMINANCE_SAMPLE_STEP;
        long total = 0;
        int byteCount = buffer.remaining();
        int bufferStart = buffer.position();
        int samples = 0;
        for (int i = 0; i < byteCount; i += sampleStep) {
            total += (buffer.get(bufferStart + i) & 0xFF);
            samples++;
        }
        return samples > 0 ? (int) (total / samples) : 128;
    }

    private int lightIcon(int avgLuminance) {
        if (avgLuminance < Constants.LUMINANCE_LOW) return R.drawable.ic_light_moon;
        if (avgLuminance > Constants.LUMINANCE_HIGH) return R.drawable.ic_light_sun;
        return R.drawable.ic_light_cloud;
    }

    private String lightDescription(int avgLuminance) {
        if (avgLuminance < Constants.LUMINANCE_LOW) return "环境偏暗";
        if (avgLuminance > Constants.LUMINANCE_HIGH) return "光线较亮";
        return "光照适中";
    }

    private void onFaceAnalyzed(FaceLandmarkerResult result, MPImage inputImage) {
        faceDetectionInFlight.set(false);
        if (!result.faceBlendshapes().isPresent() || result.faceBlendshapes().get().isEmpty()) {
            lastConfirmedFaceMs = 0;
            rppgAnalyzer.reset();
            callback.onNoFace();
            return;
        }
        lastConfirmedFaceMs = System.currentTimeMillis();
        callback.onFaceBlendshapes(result.faceBlendshapes().get(), System.currentTimeMillis());
    }
}
