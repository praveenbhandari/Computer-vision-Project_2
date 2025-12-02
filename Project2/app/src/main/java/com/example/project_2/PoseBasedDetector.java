package com.example.project_2;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions;

import org.tensorflow.lite.Interpreter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Real-time pose-based detector that uses MediaPipe to extract landmarks
 * and feeds them to the TFLite model for scoring.
 * 
 * Based on the Python script: extracts 16 frames, normalizes landmarks,
 * and runs inference on the model.
 */
public class PoseBasedDetector {
    private static final String TAG = "PoseBasedDetector";
    private static final int NUM_FRAMES = 32; // Increased buffer size for more stable results
    private static final int NUM_LANDMARKS = 33;
    private static final int LANDMARK_DIMS = 4; // x, y, z, visibility
    private static final int FEATURE_DIMS = NUM_LANDMARKS * LANDMARK_DIMS + 1;
    private static final float SCORE_SCALE = 100.0f;
    
    // Landmark indices from MediaPipe Pose
    private static final int LEFT_HIP = 23;
    private static final int RIGHT_HIP = 24;
    private static final int LEFT_SHOULDER = 11;
    private static final int RIGHT_SHOULDER = 12;
    
    private final Interpreter tflite;
    private final PoseLandmarker poseLandmarker;
    private final Context context;
    
    // Frame buffer for accumulating landmarks
    private final List<float[][]> landmarkBuffer = new ArrayList<>();
    private final List<Boolean> validFrameBuffer = new ArrayList<>();
    
    // Latest detected landmarks (for visualization) - stored as normalized coordinates
    private List<NormalizedLandmark> latestLandmarks = null;
    private boolean hasLatestPose = false;
    
    public PoseBasedDetector(Context context, String modelAssetFilename) throws IOException {
        this.context = context.getApplicationContext();
        
        // Load TFLite model
        ByteBuffer modelBuffer = loadModelFile(context, modelAssetFilename);
        
        // Configure Interpreter options to support Select TF ops
        org.tensorflow.lite.Interpreter.Options interpreterOptions = new org.tensorflow.lite.Interpreter.Options();
        // The Select TF ops dependency will be automatically used when available
        this.tflite = new Interpreter(modelBuffer, interpreterOptions);
        Log.d(TAG, "TFLite model loaded: " + modelAssetFilename);
        
        // Initialize MediaPipe Pose Landmarker
        // Try different model file names
        String[] possibleModelFiles = {
            "pose_landmarker_full.task",
            "pose_landmarker_heavy.task",
            "pose_landmarker_lite.task"
        };
        
        String modelFile = null;
        for (String fileName : possibleModelFiles) {
            try {
                InputStream testStream = context.getAssets().open(fileName);
                testStream.close();
                modelFile = fileName;
                Log.d(TAG, "Found MediaPipe model: " + fileName);
                break;
            } catch (IOException e) {
                // File doesn't exist, try next one
                continue;
            }
        }
        
        if (modelFile == null) {
            String errorMsg = "MediaPipe pose landmarker model not found in assets folder.\n" +
                    "Please download one of these models and add to app/src/main/assets/:\n" +
                    "- pose_landmarker_full.task (recommended)\n" +
                    "- pose_landmarker_heavy.task\n" +
                    "- pose_landmarker_lite.task\n" +
                    "Download from: https://developers.google.com/mediapipe/solutions/vision/pose_landmarker";
            Log.e(TAG, errorMsg);
            throw new IOException(errorMsg);
        }
        
        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath(modelFile)
                    .build();
            
            // Use the correct builder pattern for MediaPipe Tasks
            PoseLandmarker.PoseLandmarkerOptions poseOptions = 
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.IMAGE)
                    .setMinPoseDetectionConfidence(0.5f)
                    .setMinPosePresenceConfidence(0.5f)
                    .setMinTrackingConfidence(0.5f)
                    .build();
            
            this.poseLandmarker = PoseLandmarker.createFromOptions(context, poseOptions);
            Log.d(TAG, "MediaPipe Pose Landmarker initialized with: " + modelFile);
        } catch (Exception e) {
            Log.e(TAG, "Error initializing MediaPipe Pose Landmarker", e);
            String errorMsg = "Failed to initialize MediaPipe: " + e.getMessage() + 
                    "\n\nMake sure you have downloaded the pose landmarker model file.\n" +
                    "See: https://developers.google.com/mediapipe/solutions/vision/pose_landmarker";
            throw new IOException(errorMsg, e);
        }
    }
    
    private ByteBuffer loadModelFile(Context ctx, String assetFileName) throws IOException {
        try (InputStream inputStream = ctx.getAssets().open(assetFileName)) {
            byte[] buffer = new byte[inputStream.available()];
            inputStream.read(buffer);
            
            ByteBuffer modelBuffer = ByteBuffer.allocateDirect(buffer.length);
            modelBuffer.put(buffer);
            modelBuffer.rewind();
            
            return modelBuffer;
        }
    }
    
    /**
     * Process a single frame and return score if we have enough frames.
     * Returns null if not enough frames collected yet.
     */
    public Float processFrame(Bitmap bitmap) {
        try {
            // Ensure bitmap is in ARGB_8888 format
            if (bitmap.getConfig() != Bitmap.Config.ARGB_8888) {
                bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            }
            
            // Create MPImage from Bitmap using BitmapImageBuilder
            // MediaPipe Tasks API uses BitmapImageBuilder to convert Bitmap to MPImage
            Object mpImage = null;
            try {
                // Try BitmapImageBuilder approach first (recommended)
                try {
                    Class<?> bitmapImageBuilderClass = Class.forName("com.google.mediapipe.framework.image.BitmapImageBuilder");
                    java.lang.reflect.Constructor<?> builderConstructor = bitmapImageBuilderClass.getConstructor(Bitmap.class);
                    Object builder = builderConstructor.newInstance(bitmap);
                    java.lang.reflect.Method buildMethod = bitmapImageBuilderClass.getMethod("build");
                    mpImage = buildMethod.invoke(builder);
                    Log.d(TAG, "Created MPImage using BitmapImageBuilder");
                } catch (ClassNotFoundException e) {
                    // Try alternative: MPImage.fromBitmap or direct MPImage class
                    Log.d(TAG, "BitmapImageBuilder not found, trying alternative approaches");
                    
                    // Try MPImage in framework.image package
                    String[] mpImageClasses = {
                        "com.google.mediapipe.framework.image.MPImage",
                        "com.google.mediapipe.tasks.vision.core.MPImage"
                    };
                    
                    Class<?> mpImageClass = null;
                    for (String className : mpImageClasses) {
                        try {
                            mpImageClass = Class.forName(className);
                            Log.d(TAG, "Found MPImage class: " + className);
                            break;
                        } catch (ClassNotFoundException ignored) {
                        }
                    }
                    
                    if (mpImageClass != null) {
                        // Try fromBitmap static method
                        try {
                            java.lang.reflect.Method fromBitmap = mpImageClass.getMethod("fromBitmap", Bitmap.class);
                            mpImage = fromBitmap.invoke(null, bitmap);
                            Log.d(TAG, "Created MPImage using fromBitmap");
                        } catch (NoSuchMethodException e2) {
                            // Try constructor
                            try {
                                java.lang.reflect.Constructor<?> constructor = mpImageClass.getConstructor(Bitmap.class);
                                mpImage = constructor.newInstance(bitmap);
                                Log.d(TAG, "Created MPImage using constructor");
                            } catch (Exception e3) {
                                Log.e(TAG, "Failed to create MPImage with constructor", e3);
                                return null;
                            }
                        }
                    } else {
                        Log.e(TAG, "MPImage class not found in any expected location");
                        return null;
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error creating MPImage", e);
                return null;
            }
            
            if (mpImage == null) {
                Log.e(TAG, "Could not create MPImage object");
                return null;
            }
            
            // Detect pose landmarks
            PoseLandmarkerResult result;
            try {
                // Try detect method with MPImage
                java.lang.reflect.Method detectMethod = PoseLandmarker.class.getMethod("detect", mpImage.getClass());
                result = (PoseLandmarkerResult) detectMethod.invoke(poseLandmarker, mpImage);
                Log.d(TAG, "Successfully detected pose using MPImage");
            } catch (Exception e) {
                Log.e(TAG, "Failed to detect pose", e);
                return null;
            }
            
            // Process the pose result
            if (result.landmarks().isEmpty()) {
                // No pose detected, add invalid frame
                landmarkBuffer.add(null);
                validFrameBuffer.add(false);
                hasLatestPose = false;
                latestLandmarks = null;
            } else {
                // Extract landmarks from first detected pose
                List<NormalizedLandmark> landmarks = result.landmarks().get(0);
                
                // Store latest landmarks for visualization
                latestLandmarks = landmarks;
                hasLatestPose = true;
                
                // Convert to our format: [NUM_LANDMARKS][4] = (x, y, z, visibility)
                float[][] landmarkArray = new float[NUM_LANDMARKS][LANDMARK_DIMS];
                for (int i = 0; i < Math.min(landmarks.size(), NUM_LANDMARKS); i++) {
                    NormalizedLandmark lm = landmarks.get(i);
                    landmarkArray[i][0] = lm.x();
                    landmarkArray[i][1] = lm.y();
                    landmarkArray[i][2] = lm.z();
                    // Handle Optional<Float> for visibility
                    landmarkArray[i][3] = lm.visibility().orElse(0.0f);
                }
                
                // Normalize landmarks
                float[][] normalized = normalizeLandmarks(landmarkArray);
                if (normalized != null) {
                    landmarkBuffer.add(normalized);
                    validFrameBuffer.add(true);
                } else {
                    landmarkBuffer.add(null);
                    validFrameBuffer.add(false);
                }
            }
            
            // Keep only last NUM_FRAMES frames
            if (landmarkBuffer.size() > NUM_FRAMES) {
                landmarkBuffer.remove(0);
                validFrameBuffer.remove(0);
            }
            
            // Run inference when we have enough frames
            if (landmarkBuffer.size() == NUM_FRAMES) {
                return runInference();
            }
            
            return null; // Not enough frames yet
            
        } catch (Exception e) {
            Log.e(TAG, "Error processing frame", e);
            return null;
        }
    }
    
    /**
     * Run inference on the accumulated frames and return score (0-100).
     * Only returns a score if we have enough valid frames with detected poses.
     */
    private Float runInference() {
        try {
            // Count valid frames - need at least 50% valid frames to be reliable
            int validCount = 0;
            for (int t = 0; t < NUM_FRAMES; t++) {
                if (validFrameBuffer.get(t)) {
                    validCount++;
                }
            }
            
            // Require at least 16 valid frames (50%) to return a score
            int minValidFrames = NUM_FRAMES / 2;
            if (validCount < minValidFrames) {
                Log.d(TAG, "Not enough valid frames for reliable inference: " + validCount + "/" + NUM_FRAMES);
                return null; // Don't return unreliable score
            }
            
            // Prepare input: [1, NUM_FRAMES, FEATURE_DIMS]
            float[][][] input = new float[1][NUM_FRAMES][FEATURE_DIMS];
            
            // Flatten landmarks for each frame
            for (int t = 0; t < NUM_FRAMES; t++) {
                float[][] landmarks = landmarkBuffer.get(t);
                boolean valid = validFrameBuffer.get(t);
                
                if (landmarks != null && valid) {
                    // Flatten landmarks
                    for (int li = 0; li < NUM_LANDMARKS; li++) {
                        for (int d = 0; d < LANDMARK_DIMS; d++) {
                            input[0][t][li * LANDMARK_DIMS + d] = landmarks[li][d];
                        }
                    }
                } else {
                    // Fill with zeros for invalid frames
                    Arrays.fill(input[0][t], 0, NUM_LANDMARKS * LANDMARK_DIMS, 0.0f);
                }
                
                // Set validity flag (last feature)
                input[0][t][FEATURE_DIMS - 1] = valid ? 1.0f : 0.0f;
            }
            
            // Interpolate missing frames
            float[][][] interpolated = interpolateMissing(input[0]);
            
            // Run inference
            float[][] output = new float[1][1];
            tflite.run(interpolated, output);
            
            float scoreNorm = output[0][0]; // Expected 0..1
            float score = Math.max(0.0f, Math.min(SCORE_SCALE, scoreNorm * SCORE_SCALE));
            
            Log.d(TAG, "Inference result: " + score + " (from " + validCount + " valid frames)");
            return score;
            
        } catch (Exception e) {
            Log.e(TAG, "Error running inference", e);
            return null;
        }
    }
    
    /**
     * Get the latest detected landmarks for visualization.
     * Returns null if no pose is currently detected.
     */
    public List<NormalizedLandmark> getLatestLandmarks() {
        return hasLatestPose ? latestLandmarks : null;
    }
    
    /**
     * Check if a pose is currently detected.
     */
    public boolean hasPoseDetected() {
        return hasLatestPose;
    }
    
    /**
     * Normalize landmarks (matches Python script logic).
     */
    private float[][] normalizeLandmarks(float[][] landmarks) {
        // Check visibility
        boolean[] vis = new boolean[NUM_LANDMARKS];
        int visibleCount = 0;
        for (int i = 0; i < NUM_LANDMARKS; i++) {
            vis[i] = landmarks[i][3] >= 0.25f;
            if (vis[i]) visibleCount++;
        }
        if (visibleCount < 2) return null;
        
        // Calculate center hip
        float[] centerHip = new float[3];
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            for (int d = 0; d < 3; d++) {
                centerHip[d] = (landmarks[LEFT_HIP][d] + landmarks[RIGHT_HIP][d]) / 2f;
            }
        } else {
            float[] tmp = new float[3];
            int c = 0;
            for (int i = 0; i < NUM_LANDMARKS; i++) {
                if (vis[i]) {
                    for (int d = 0; d < 3; d++) tmp[d] += landmarks[i][d];
                    c++;
                }
            }
            for (int d = 0; d < 3; d++) centerHip[d] = tmp[d] / Math.max(1, c);
        }
        
        // Calculate center shoulder
        float[] centerSh = new float[3];
        if (vis[LEFT_SHOULDER] && vis[RIGHT_SHOULDER]) {
            for (int d = 0; d < 3; d++) {
                centerSh[d] = (landmarks[LEFT_SHOULDER][d] + landmarks[RIGHT_SHOULDER][d]) / 2f;
            }
        } else if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            centerSh[0] = centerHip[0];
            centerSh[1] = centerHip[1] + 0.5f;
            centerSh[2] = centerHip[2];
        } else {
            centerSh[0] = centerHip[0];
            centerSh[1] = centerHip[1] + 0.5f;
            centerSh[2] = centerHip[2];
        }
        
        // Calculate scale
        float torso = (float) Math.hypot(centerSh[0] - centerHip[0], centerSh[1] - centerHip[1]);
        float hipDist = 0f;
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            hipDist = (float) Math.hypot(
                landmarks[LEFT_HIP][0] - landmarks[RIGHT_HIP][0],
                landmarks[LEFT_HIP][1] - landmarks[RIGHT_HIP][1]
            );
        } else {
            hipDist = torso;
        }
        
        float scale = Math.max(torso, hipDist);
        if (scale < 1e-3f) scale = 1e-3f;
        
        // Apply shift & scale
        float[][] out = new float[NUM_LANDMARKS][LANDMARK_DIMS];
        for (int i = 0; i < NUM_LANDMARKS; i++) {
            out[i][0] = (landmarks[i][0] - centerHip[0]) / scale;
            out[i][1] = (landmarks[i][1] - centerHip[1]) / scale;
            out[i][2] = (landmarks[i][2] - centerHip[2]) / scale;
            out[i][3] = landmarks[i][3];
        }
        
        // Compute rotation
        float vx = 1f, vy = 0f;
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            vx = out[RIGHT_HIP][0] - out[LEFT_HIP][0];
            vy = out[RIGHT_HIP][1] - out[LEFT_HIP][1];
        } else if (vis[LEFT_SHOULDER] && vis[RIGHT_SHOULDER]) {
            vx = out[RIGHT_SHOULDER][0] - out[LEFT_SHOULDER][0];
            vy = out[RIGHT_SHOULDER][1] - out[LEFT_SHOULDER][1];
        }
        
        float angle = (float) Math.atan2(vy, vx + 1e-6);
        float cos = (float) Math.cos(-angle);
        float sin = (float) Math.sin(-angle);
        
        for (int i = 0; i < NUM_LANDMARKS; i++) {
            float x = out[i][0], y = out[i][1];
            out[i][0] = x * cos - y * sin;
            out[i][1] = x * sin + y * cos;
        }
        
        return out;
    }
    
    /**
     * Interpolate missing frames (per landmark & dimension).
     */
    private float[][][] interpolateMissing(float[][] frames) {
        float[][][] out = new float[1][NUM_FRAMES][FEATURE_DIMS];
        
        for (int li = 0; li < NUM_LANDMARKS; li++) {
            for (int d = 0; d < LANDMARK_DIMS; d++) {
                float[] series = new float[NUM_FRAMES];
                boolean[] ok = new boolean[NUM_FRAMES];
                
                for (int t = 0; t < NUM_FRAMES; t++) {
                    float v = frames[t][li * LANDMARK_DIMS + d];
                    if (Math.abs(v) > 1e-6 || validFrameBuffer.get(t)) {
                        series[t] = v;
                        ok[t] = true;
                    } else {
                        series[t] = 0f;
                        ok[t] = false;
                    }
                }
                
                // Find first and last valid indices
                int first = -1, last = -1;
                for (int t = 0; t < NUM_FRAMES; t++) {
                    if (ok[t]) {
                        first = t;
                        break;
                    }
                }
                for (int t = NUM_FRAMES - 1; t >= 0; t--) {
                    if (ok[t]) {
                        last = t;
                        break;
                    }
                }
                
                if (first == -1) {
                    // No valid data
                    for (int t = 0; t < NUM_FRAMES; t++) {
                        out[0][t][li * LANDMARK_DIMS + d] = 0f;
                    }
                    continue;
                }
                
                // Forward/back-fill
                for (int t = 0; t < first; t++) {
                    out[0][t][li * LANDMARK_DIMS + d] = series[first];
                }
                for (int t = last + 1; t < NUM_FRAMES; t++) {
                    out[0][t][li * LANDMARK_DIMS + d] = series[last];
                }
                
                // Linear interpolation
                int s = first;
                while (s <= last) {
                    if (!ok[s]) {
                        s++;
                        continue;
                    }
                    int e = s + 1;
                    while (e <= last && !ok[e]) e++;
                    if (e > last) {
                        for (int t = s; t <= last; t++) {
                            out[0][t][li * LANDMARK_DIMS + d] = series[s];
                        }
                        break;
                    }
                    int gap = e - s;
                    for (int t = s; t <= e; t++) {
                        float w = (t - s) / (float) gap;
                        float val = series[s] * (1 - w) + series[e] * w;
                        out[0][t][li * LANDMARK_DIMS + d] = val;
                    }
                    s = e;
                }
            }
        }
        
        // Copy validity flags
        for (int t = 0; t < NUM_FRAMES; t++) {
            out[0][t][FEATURE_DIMS - 1] = validFrameBuffer.get(t) ? 1.0f : 0.0f;
        }
        
        return out;
    }
    
    public int getBufferSize() {
        return landmarkBuffer.size();
    }
    
    public void reset() {
        landmarkBuffer.clear();
        validFrameBuffer.clear();
    }
    
    public void close() {
        if (tflite != null) {
            tflite.close();
        }
        if (poseLandmarker != null) {
            poseLandmarker.close();
        }
    }
}

