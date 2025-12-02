package com.example.project_2;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GymAssistantActivity extends AppCompatActivity {
    private static final String TAG = "GymAssistantActivity";
    private static final int REQUEST_CODE_PERMISSIONS = 30;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA
    };

    private PreviewView previewView;
    private PoseOverlayView poseOverlayView;
    private TextView tvPostureStatus;
    private TextView tvRecommendation;
    private TextView tvStatusIndicator;
    private TextView tvScoreValue;
    private ImageView ivStatusIcon;
    private Button btnStartAssistant;
    private Button btnToggleCamera;
    private ScrollView scrollViewRecommendation;
    private ProgressBar progressBar;
    private ProgressBar progressBarScore;
    private ProgressBar progressBarCircular;
    
    private PoseBasedDetector poseBasedDetector;
    private GeminiService geminiService;
    private ExecutorService analysisExecutor;
    private Handler mainHandler;
    private ProcessCameraProvider cameraProvider;
    private boolean isAnalyzing = false;
    private String lastDetectedPosture = "";
    private String lastIssue = "";
    private int lensFacing = CameraSelector.LENS_FACING_FRONT;
    
    // Periodic recommendation timer (every 2 minutes - increased to allow more buffering)
    private static final long RECOMMENDATION_INTERVAL_MS = 2 * 60 * 1000; // 2 minutes
    private Runnable recommendationRunnable;
    private Float currentScore = null;

    // Replace with your Gemini API key
    private static final String GEMINI_API_KEY = "YOUR_GEMINI_API_KEY";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gym_assistant);

        initializeViews();
        initializeServices();
        
        if (allPermissionsGranted()) {
            setupCamera();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS);
        }

        btnStartAssistant.setOnClickListener(v -> toggleAssistant());
    }

    private void initializeViews() {
        previewView = findViewById(R.id.previewView);
        poseOverlayView = findViewById(R.id.poseOverlayView);
        tvPostureStatus = findViewById(R.id.tvPostureStatus);
        tvRecommendation = findViewById(R.id.tvRecommendation);
        tvStatusIndicator = findViewById(R.id.tvStatusIndicator);
        tvScoreValue = findViewById(R.id.tvScoreValue);
        ivStatusIcon = findViewById(R.id.ivStatusIcon);
        btnStartAssistant = findViewById(R.id.btnStartAssistant);
        btnToggleCamera = findViewById(R.id.btnToggleCamera);
        scrollViewRecommendation = findViewById(R.id.scrollViewRecommendation);
        progressBar = findViewById(R.id.progressBar);
        progressBarScore = findViewById(R.id.progressBarScore);
        progressBarCircular = findViewById(R.id.progressBarCircular);
        
        // Hide AI recommendations section
        scrollViewRecommendation.setVisibility(View.GONE);
        tvRecommendation.setVisibility(View.GONE);
        
        // Initialize score display
        tvScoreValue.setText("--");
        progressBarScore.setProgress(0);
        if (progressBarCircular != null) {
            progressBarCircular.setProgress(0);
        }
        
        btnToggleCamera.setOnClickListener(v -> toggleCamera());
        
        mainHandler = new Handler(Looper.getMainLooper());
        analysisExecutor = Executors.newSingleThreadExecutor();
    }

    private void initializeServices() {
        try {
            // Use PoseBasedDetector with my_model.tflite
            poseBasedDetector = new PoseBasedDetector(this, "my_model.tflite");
            geminiService = new GeminiService(GEMINI_API_KEY);
            Log.d(TAG, "Services initialized successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error initializing services", e);
            Toast.makeText(this, "Error initializing services: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                setupCamera();
            } else {
                Toast.makeText(this, "Permissions not granted", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    private void setupCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                bindCameraUseCases();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Error setting up camera", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCameraUseCases() {
        if (cameraProvider == null) {
            return;
        }

        try {
            cameraProvider.unbindAll();
                
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(analysisExecutor, new PostureImageAnalyzer());

                CameraSelector cameraSelector = new CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                        .build();

                Camera camera = cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        preview,
                        imageAnalysis
                );
        } catch (Exception e) {
            Log.e(TAG, "Error binding camera use cases", e);
            }
    }

    private void toggleCamera() {
        lensFacing = (lensFacing == CameraSelector.LENS_FACING_FRONT) ?
                CameraSelector.LENS_FACING_BACK : CameraSelector.LENS_FACING_FRONT;
        bindCameraUseCases();
    }

    private class PostureImageAnalyzer implements ImageAnalysis.Analyzer {
        @Override
        public void analyze(@NonNull ImageProxy image) {
            if (!isAnalyzing) {
                image.close();
                return;
            }

            try {
                Bitmap bitmap = imageProxyToBitmap(image);
                if (bitmap != null && poseBasedDetector != null) {
                    // Process frame and get score
                    Float score = poseBasedDetector.processFrame(bitmap);
                    
                    // Update landmarks overlay with proper transformation
                    int imageRotation = image.getImageInfo().getRotationDegrees();
                    boolean isFrontCamera = (lensFacing == CameraSelector.LENS_FACING_FRONT);
                    
                    mainHandler.post(() -> {
                        if (poseBasedDetector.hasPoseDetected()) {
                            poseOverlayView.setImageTransform(imageRotation, isFrontCamera);
                            poseOverlayView.updateLandmarks(poseBasedDetector.getLatestLandmarks());
                            tvPostureStatus.setText("Posture: Detected");
                            tvPostureStatus.setTextColor(ContextCompat.getColor(GymAssistantActivity.this, R.color.success_green));
                        } else {
                            poseOverlayView.clearLandmarks();
                            tvPostureStatus.setText("Posture: Not detected");
                            tvPostureStatus.setTextColor(ContextCompat.getColor(GymAssistantActivity.this, R.color.text_secondary));
                        }
                    });
                    
                    if (score != null) {
                        // We have a score from the model (only when pose is detected)
                        mainHandler.post(() -> updatePostureUI(score));
                    } else {
                        // Not enough frames yet or no pose detected
                        int bufferSize = poseBasedDetector.getBufferSize();
                        if (bufferSize > 0) {
                            mainHandler.post(() -> {
                                if (poseBasedDetector.hasPoseDetected()) {
                                    tvStatusIndicator.setText("Buffering: " + bufferSize + "/32 frames");
                                    tvStatusIndicator.setTextColor(ContextCompat.getColor(GymAssistantActivity.this, R.color.accent_blue));
                                } else {
                                    tvStatusIndicator.setText("Waiting for pose detection...");
                                    tvStatusIndicator.setTextColor(ContextCompat.getColor(GymAssistantActivity.this, R.color.text_secondary));
                                }
                            });
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error analyzing image", e);
            } finally {
                image.close();
            }
        }

        private Bitmap imageProxyToBitmap(ImageProxy image) {
            try {
                android.media.Image mediaImage = image.getImage();
                if (mediaImage != null) {
                    android.media.Image.Plane[] planes = mediaImage.getPlanes();
                    if (planes.length > 0) {
                        int width = image.getWidth();
                        int height = image.getHeight();
                        
                        // Convert YUV to RGB
                        ByteBuffer yBuffer = planes[0].getBuffer();
                        ByteBuffer uBuffer = planes.length > 1 ? planes[1].getBuffer() : null;
                        ByteBuffer vBuffer = planes.length > 2 ? planes[2].getBuffer() : null;
                        
                        int ySize = yBuffer.remaining();
                        int uSize = uBuffer != null ? uBuffer.remaining() : 0;
                        int vSize = vBuffer != null ? vBuffer.remaining() : 0;
                        
                        byte[] nv21 = new byte[ySize + uSize + vSize];
                        yBuffer.get(nv21, 0, ySize);
                        if (uBuffer != null) uBuffer.get(nv21, ySize, uSize);
                        if (vBuffer != null) vBuffer.get(nv21, ySize + uSize, vSize);
                        
                        // Use YuvImage to convert to JPEG then to Bitmap
                        android.graphics.YuvImage yuvImage = new android.graphics.YuvImage(
                            nv21, android.graphics.ImageFormat.NV21, width, height, null);
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        yuvImage.compressToJpeg(new android.graphics.Rect(0, 0, width, height), 100, out);
                        byte[] imageBytes = out.toByteArray();
                        return android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error converting ImageProxy to Bitmap", e);
            }
            return null;
        }
    }

    private void updatePostureUI(float score) {
        // Only update if pose is actually detected
        if (poseBasedDetector == null || !poseBasedDetector.hasPoseDetected()) {
            currentScore = null; // Clear score if no pose detected
            tvScoreValue.setText("--");
            animateProgress(progressBarScore, 0);
            if (progressBarCircular != null) {
                animateProgress(progressBarCircular, 0);
            }
            tvPostureStatus.setText("Position yourself in front of the camera");
            return; // Don't show score if no pose detected
        }
        
        // Store current score for periodic recommendations
        currentScore = score;
        
        // Update score display with animation
        int scoreInt = Math.round(score);
        tvScoreValue.setText(String.valueOf(scoreInt));
        animateProgress(progressBarScore, scoreInt);
        if (progressBarCircular != null) {
            animateProgress(progressBarCircular, scoreInt);
        }
        
        // Update status text
        String statusText = String.format("Posture score: %.1f", score);
        tvPostureStatus.setText(statusText);
        
        // Determine color based on score ranges
        int colorRes;
        String statusTextIndicator;
        int iconRes;
        
        if (score >= 85.0f) {
            // Excellent (85-100)
            colorRes = R.color.score_excellent;
            statusTextIndicator = "✓ Excellent Form";
            iconRes = android.R.drawable.ic_menu_revert;
        } else if (score >= 70.0f) {
            // Good (70-84)
            colorRes = R.color.score_good;
            statusTextIndicator = "✓ Good Form";
            iconRes = android.R.drawable.ic_menu_revert;
        } else if (score >= 50.0f) {
            // Fair (50-69)
            colorRes = R.color.score_fair;
            statusTextIndicator = "⚠ Needs Improvement";
            iconRes = android.R.drawable.ic_dialog_alert;
        } else {
            // Poor (0-49)
            colorRes = R.color.score_poor;
            statusTextIndicator = "⚠ Poor Form";
            iconRes = android.R.drawable.ic_dialog_alert;
        }
        
        int color = ContextCompat.getColor(this, colorRes);
        tvStatusIndicator.setText(statusTextIndicator);
        tvStatusIndicator.setTextColor(color);
        ivStatusIcon.setImageResource(iconRes);
        ivStatusIcon.setColorFilter(color);
        
        // Update progress bar colors
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            progressBarScore.setProgressTintList(ColorStateList.valueOf(color));
            if (progressBarCircular != null) {
                progressBarCircular.setProgressTintList(ColorStateList.valueOf(color));
            }
        } else {
            // For older API levels, use color filter
            if (progressBarScore.getProgressDrawable() != null) {
                progressBarScore.getProgressDrawable().mutate().setColorFilter(
                    color, android.graphics.PorterDuff.Mode.SRC_IN);
            }
            if (progressBarCircular != null && progressBarCircular.getProgressDrawable() != null) {
                progressBarCircular.getProgressDrawable().mutate().setColorFilter(
                    color, android.graphics.PorterDuff.Mode.SRC_IN);
            }
        }
    }
    
    /**
     * Animate progress bar smoothly
     */
    private void animateProgress(ProgressBar progressBar, int targetProgress) {
        android.animation.ObjectAnimator animator = android.animation.ObjectAnimator.ofInt(
            progressBar, "progress", progressBar.getProgress(), targetProgress);
        animator.setDuration(500);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.start();
    }

    private void requestRecommendation(float score) {
        progressBar.setVisibility(View.VISIBLE);
        scrollViewRecommendation.setVisibility(View.VISIBLE);
        tvRecommendation.setText("Analyzing your form...");
        
        String issueText = score < 85 ? "Score below 85, needs improvement" : "Good form";
        
        // Step 1: Check cache first (avoids API calls, but still from Gemini)
        String cached = RecommendationCache.getCached(score, issueText);
        if (cached != null) {
            Log.d(TAG, "Using cached Gemini recommendation");
            progressBar.setVisibility(View.GONE);
            tvRecommendation.setText(cached);
            return;
        }
        
        // Step 2: Try Gemini API FIRST (prioritize Gemini responses)
        if (GEMINI_API_KEY != null && !GEMINI_API_KEY.equals("YOUR_GEMINI_API_KEY") && !GEMINI_API_KEY.isEmpty()) {
            String postureText = "Squat quality score: " + String.format("%.1f", score);
            
            Log.d(TAG, "Requesting recommendation from Gemini for score: " + score);
        geminiService.getPostureRecommendation(
                postureText,
                issueText,
            new GeminiService.RecommendationCallback() {
                @Override
                public void onSuccess(String recommendation) {
                        Log.d(TAG, "Received recommendation from Gemini: " + recommendation);
                        // Cache the Gemini response to avoid future API calls
                        RecommendationCache.cache(score, issueText, recommendation);
                        
                    mainHandler.post(() -> {
                        progressBar.setVisibility(View.GONE);
                            if (recommendation != null && !recommendation.isEmpty()) {
                        tvRecommendation.setText(recommendation);
                            } else {
                                // Only fallback to local if Gemini returns empty
                                Log.w(TAG, "Gemini returned empty, using local fallback");
                                showLocalRecommendation(score, issueText);
                            }
                    });
                }

                @Override
                public void onError(String error) {
                        Log.e(TAG, "Gemini API error: " + error + ", using local fallback");
                        // Fallback to local recommendations only if Gemini fails
                        showLocalRecommendation(score, issueText);
                    }
                }
            );
        } else {
            // Step 3: Use local recommendations ONLY if no API key is configured
            Log.w(TAG, "Gemini API key not configured. Using local recommendations. " +
                "To get Gemini responses, set GEMINI_API_KEY in GymAssistantActivity.java");
            showLocalRecommendation(score, issueText);
        }
    }
    
    /**
     * Show local recommendation from your dataset (no API calls).
     */
    private void showLocalRecommendation(float score, String issueText) {
        String recommendation = LocalRecommendationService.getRecommendation(score, issueText);
        mainHandler.post(() -> {
            progressBar.setVisibility(View.GONE);
            tvRecommendation.setText(recommendation);
        });
    }


    private void toggleAssistant() {
        if (!isAnalyzing) {
            isAnalyzing = true;
            btnStartAssistant.setText("⏹ Stop Assistant");
            btnStartAssistant.setBackgroundResource(R.drawable.btn_stop_curved);
            tvStatusIndicator.setText("Analyzing...");
            tvStatusIndicator.setTextColor(ContextCompat.getColor(this, R.color.accent_blue));
            ivStatusIcon.setColorFilter(ContextCompat.getColor(this, R.color.accent_blue));
            tvPostureStatus.setText("Detecting your posture...");
            // Recommendations disabled - don't start periodic recommendations
        } else {
            isAnalyzing = false;
            btnStartAssistant.setText("▶ Start Assistant");
            btnStartAssistant.setBackgroundResource(R.drawable.btn_primary_curved);
            tvStatusIndicator.setText("Ready to analyze");
            tvStatusIndicator.setTextColor(ContextCompat.getColor(this, R.color.mineShaft));
            tvPostureStatus.setText("Position yourself in front of the camera");
            tvScoreValue.setText("--");
            animateProgress(progressBarScore, 0);
            if (progressBarCircular != null) {
                animateProgress(progressBarCircular, 0);
            }
            ivStatusIcon.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary));
            // Recommendations disabled - don't stop periodic recommendations (they're not running)
        }
    }
    
    /**
     * Start periodic recommendation requests (every 2 minutes).
     */
    private void startPeriodicRecommendations() {
        stopPeriodicRecommendations(); // Stop any existing timer
        
        recommendationRunnable = new Runnable() {
            @Override
            public void run() {
                if (isAnalyzing && currentScore != null && poseBasedDetector != null && poseBasedDetector.hasPoseDetected()) {
                    // Request recommendation every 2 minutes
                    Log.d(TAG, "Periodic recommendation request for score: " + currentScore);
                    requestRecommendation(currentScore);
                    
                    // Schedule next recommendation
                    mainHandler.postDelayed(this, RECOMMENDATION_INTERVAL_MS);
                } else if (isAnalyzing) {
                    // Still analyzing but no score yet, check again in 15 seconds (more time for buffering)
                    mainHandler.postDelayed(this, 15 * 1000);
                }
            }
        };
        
        // Start first recommendation after 2 minutes (allows more time for initial buffering)
        mainHandler.postDelayed(recommendationRunnable, RECOMMENDATION_INTERVAL_MS);
    }
    
    /**
     * Stop periodic recommendation requests.
     */
    private void stopPeriodicRecommendations() {
        if (recommendationRunnable != null) {
            mainHandler.removeCallbacks(recommendationRunnable);
            recommendationRunnable = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPeriodicRecommendations();
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        // Recommendations disabled - don't start periodic recommendations
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPeriodicRecommendations();
        if (poseBasedDetector != null) {
            poseBasedDetector.close();
        }
        if (analysisExecutor != null) {
            analysisExecutor.shutdown();
        }
    }
}

