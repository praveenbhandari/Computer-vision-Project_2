/*
 * Android helper: BlazePose (MediaPipe) -> normalization -> TFLite regressor
 *
 * Notes:
 * - This file is a standalone Java helper that reproduces the notebook's pipeline:
 *   (video) -> sample NUM_FRAMES frames -> BlazePose -> normalize landmarks -> make input tensor -> run TFLite model -> rescale 0-100.
 *
 * - This example uses MediaMetadataRetriever to sample frames from a video URI.
 * - For pose detection use MediaPipe's Android PoseLandmarker (or Tasks API). The code below contains a `detectPose` placeholder — replace with your MediaPipe integration.
 * - TFLite model loading assumes a `.tflite` placed in app assets (e.g., assets/squat_scorer.tflite).
 * - Match constants to the notebook: NUM_FRAMES=16, NUM_LANDMARKS=33, LANDMARK_DIMS=4.
 *
 * Usage (high level):
 *   SquatScorer scorer = new SquatScorer(context, "squat_scorer.tflite");
 *   float score = scorer.scoreVideo(videoUri); // returns 0..100
 */

package com.example.project_2;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import org.tensorflow.lite.Interpreter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

public class SquatScorer {
    private static final int NUM_FRAMES = 16;
    private static final int NUM_LANDMARKS = 33;
    private static final int LANDMARK_DIMS = 4; // x,y,z,visibility
    private static final int FEATURE_DIMS = NUM_LANDMARKS * LANDMARK_DIMS + 1; // +1 for per-frame valid flag
    private static final float SCORE_SCALE = 100.0f;

    private final Interpreter tflite;
    private final Context ctx;

    public SquatScorer(Context context, String modelAssetFilename) throws IOException {
        this.ctx = context.getApplicationContext();
        ByteBuffer modelBuffer = loadModelFile(context, modelAssetFilename);
        this.tflite = new Interpreter(modelBuffer);
    }

    private static ByteBuffer loadModelFile(Context ctx, String assetFileName) throws IOException {
        try (InputStream inputStream = ctx.getAssets().open(assetFileName)) {
            // Read the model file into a byte array
            byte[] buffer = new byte[inputStream.available()];
            inputStream.read(buffer);
            
            // Convert to ByteBuffer
            ByteBuffer modelBuffer = ByteBuffer.allocateDirect(buffer.length);
            modelBuffer.put(buffer);
            modelBuffer.rewind();
            
            return modelBuffer;
        }
    }

    // High-level entry: takes a content Uri for a video and returns score 0..100
    public float scoreVideo(Uri videoUri) throws Exception {
        Bitmap[] frames = sampleFramesFromVideo(videoUri, NUM_FRAMES);
        float[][] landmarksPerFrame = new float[NUM_FRAMES][NUM_LANDMARKS * LANDMARK_DIMS];
        boolean[] validPerFrame = new boolean[NUM_FRAMES];

        for (int i = 0; i < NUM_FRAMES; i++) {
            Bitmap bmp = frames[i];
            if (bmp == null) {
                validPerFrame[i] = false;
                Arrays.fill(landmarksPerFrame[i], Float.NaN);
                continue;
            }

            float[][] lm = detectPose(bmp); // returns [NUM_LANDMARKS][4] or null
            if (lm == null) {
                validPerFrame[i] = false;
                Arrays.fill(landmarksPerFrame[i], Float.NaN);
                continue;
            }

            float[][] normalized = normalizeLandmarks(lm);
            if (normalized == null) {
                validPerFrame[i] = false;
                Arrays.fill(landmarksPerFrame[i], Float.NaN);
                continue;
            }

            validPerFrame[i] = true;
            // flatten
            float[] flat = new float[NUM_LANDMARKS * LANDMARK_DIMS];
            for (int li = 0; li < NUM_LANDMARKS; li++) {
                for (int d = 0; d < LANDMARK_DIMS; d++) {
                    flat[li * LANDMARK_DIMS + d] = normalized[li][d];
                }
            }
            landmarksPerFrame[i] = flat;
        }

        // Interpolate missing frames (per landmark & dimension)
        float[][] interpolated = interpolateMissing(landmarksPerFrame, validPerFrame);

        // Prepare input tensor: shape [1, NUM_FRAMES, FEATURE_DIMS]
        float[][][] input = new float[1][NUM_FRAMES][FEATURE_DIMS];
        for (int t = 0; t < NUM_FRAMES; t++) {
            System.arraycopy(interpolated[t], 0, input[0][t], 0, NUM_LANDMARKS * LANDMARK_DIMS);
            input[0][t][FEATURE_DIMS - 1] = validPerFrame[t] ? 1.0f : 0.0f; // last feature
        }

        float[][] output = new float[1][1];
        tflite.run(input, output);
        float scoreNorm = output[0][0]; // expected 0..1
        return Math.max(0.0f, Math.min(SCORE_SCALE, scoreNorm * SCORE_SCALE));
    }

    // Helper: sample NUM_FRAMES uniformly from video using MediaMetadataRetriever
    private Bitmap[] sampleFramesFromVideo(Uri videoUri, int numTarget) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        retriever.setDataSource(ctx, videoUri);

        String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        long durationMs = durStr == null ? 0 : Long.parseLong(durStr);

        Bitmap[] out = new Bitmap[numTarget];
        if (durationMs <= 0) {
            // fallback: grab frames at default times (may be null)
            for (int i = 0; i < numTarget; i++) {
                out[i] = retriever.getFrameAtTime(i * 1000 * 1000); // microseconds
            }
            retriever.release();
            return out;
        }

        for (int i = 0; i < numTarget; i++) {
            long t = (long) (i * (durationMs / (double) numTarget) * 1000); // microseconds
            out[i] = retriever.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST);
        }
        retriever.release();
        return out;
    }

    // Placeholder: run BlazePose / MediaPipe on a single Bitmap
    // Replace this with your actual MediaPipe PoseLandmarker integration.
    // Should return landmarks[NUM_LANDMARKS][4] in (x,y,z,visibility) normalized coords
    private float[][] detectPose(Bitmap bmp) {
        // Example: using MediaPipe Tasks / PoseLandmarker
        // PoseLandmarkerOptions opts = PoseLandmarkerOptions.builder()... build();
        // PoseLandmarker landmarker = PoseLandmarker.createFromOptions(ctx, opts);
        // List<PoseLandmarkerResult> results = landmarker.detect(bmp);
        // Convert results[0].worldLandmarks() / .landmark() into float[NUM_LANDMARKS][4]

        // For now return null so callers know to replace this.
        return null;
    }

    // Normalize single-frame landmarks (mirrors the notebook normalization)
    // Input: landmarks[NUM_LANDMARKS][4] -> x,y,z,visibility
    // Return same shape normalized or null if insufficient visibility
    private float[][] normalizeLandmarks(float[][] landmarks) {
        boolean[] vis = new boolean[NUM_LANDMARKS];
        int visibleCount = 0;
        for (int i = 0; i < NUM_LANDMARKS; i++) {
            vis[i] = landmarks[i][3] >= 0.25f;
            if (vis[i]) visibleCount++;
        }
        if (visibleCount < 2) return null;

        final int LEFT_HIP = 23, RIGHT_HIP = 24, LEFT_SHOULDER = 11, RIGHT_SHOULDER = 12;

        float[] centerHip = new float[3];
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            for (int d = 0; d < 3; d++) centerHip[d] = (landmarks[LEFT_HIP][d] + landmarks[RIGHT_HIP][d]) / 2f;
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

        float[] centerSh = new float[3];
        if (vis[LEFT_SHOULDER] && vis[RIGHT_SHOULDER]) {
            for (int d = 0; d < 3; d++) centerSh[d] = (landmarks[LEFT_SHOULDER][d] + landmarks[RIGHT_SHOULDER][d]) / 2f;
        } else if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            centerSh[0] = centerHip[0];
            centerSh[1] = centerHip[1] + 0.5f; // crude estimate
            centerSh[2] = centerHip[2];
        } else {
            centerSh[0] = centerHip[0];
            centerSh[1] = centerHip[1] + 0.5f;
            centerSh[2] = centerHip[2];
        }

        float torso = (float) Math.hypot(centerSh[0] - centerHip[0], centerSh[1] - centerHip[1]);
        float hipDist = 0f;
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            hipDist = (float) Math.hypot(landmarks[LEFT_HIP][0] - landmarks[RIGHT_HIP][0], landmarks[LEFT_HIP][1] - landmarks[RIGHT_HIP][1]);
        } else hipDist = torso;

        float scale = Math.max(torso, hipDist);
        if (scale < 1e-3f) scale = 1e-3f;

        float[][] out = new float[NUM_LANDMARKS][LANDMARK_DIMS];
        // apply shift & scale
        for (int i = 0; i < NUM_LANDMARKS; i++) {
            out[i][0] = (landmarks[i][0] - centerHip[0]) / scale;
            out[i][1] = (landmarks[i][1] - centerHip[1]) / scale;
            out[i][2] = (landmarks[i][2] - centerHip[2]) / scale;
            out[i][3] = landmarks[i][3];
        }

        // compute rotation vector (use hips -> shoulders -> fallback horizontal)
        float vx = 1f, vy = 0f;
        if (vis[LEFT_HIP] && vis[RIGHT_HIP]) {
            vx = out[RIGHT_HIP][0] - out[LEFT_HIP][0];
            vy = out[RIGHT_HIP][1] - out[LEFT_HIP][1];
        } else if (vis[LEFT_SHOULDER] && vis[RIGHT_SHOULDER]) {
            vx = out[RIGHT_SHOULDER][0] - out[LEFT_SHOULDER][0];
            vy = out[RIGHT_SHOULDER][1] - out[LEFT_SHOULDER][1];
        } else {
            // fallback: keep (1,0)
            vx = 1f; vy = 0f;
        }

        float angle = (float) Math.atan2(vy, vx + 1e-6);
        float cos = (float) Math.cos(-angle), sin = (float) Math.sin(-angle);

        for (int i = 0; i < NUM_LANDMARKS; i++) {
            float x = out[i][0], y = out[i][1];
            out[i][0] = x * cos - y * sin;
            out[i][1] = x * sin + y * cos;
        }

        return out;
    }

    private float[][] interpolateMissing(float[][] frames, boolean[] valid) {
        // frames: [NUM_FRAMES][NUM_LANDMARKS*LANDMARK_DIMS]
        float[][] out = new float[NUM_FRAMES][NUM_LANDMARKS * LANDMARK_DIMS];

        for (int li = 0; li < NUM_LANDMARKS; li++) {
            for (int d = 0; d < LANDMARK_DIMS; d++) {
                float[] series = new float[NUM_FRAMES];
                boolean[] ok = new boolean[NUM_FRAMES];
                for (int t = 0; t < NUM_FRAMES; t++) {
                    float v = frames[t][li * LANDMARK_DIMS + d];
                    if (!Float.isNaN(v)) { series[t] = v; ok[t] = true; }
                    else { series[t] = 0f; ok[t] = false; }
                }

                // find ranges of valid indices
                int first = -1, last = -1;
                for (int t = 0; t < NUM_FRAMES; t++) if (ok[t]) { first = t; break; }
                for (int t = NUM_FRAMES - 1; t >= 0; t--) if (ok[t]) { last = t; break; }

                if (first == -1) {
                    // no valid data -> zeros
                    for (int t = 0; t < NUM_FRAMES; t++) out[t][li * LANDMARK_DIMS + d] = 0f;
                    continue;
                }

                // forward/back-fill
                for (int t = 0; t < first; t++) out[t][li * LANDMARK_DIMS + d] = series[first];
                for (int t = last + 1; t < NUM_FRAMES; t++) out[t][li * LANDMARK_DIMS + d] = series[last];

                // linear interpolation between valid points
                int s = first;
                while (s <= last) {
                    if (!ok[s]) { s++; continue; }
                    int e = s + 1;
                    while (e <= last && !ok[e]) e++;
                    if (e > last) {
                        // copy remaining
                        for (int t = s; t <= last; t++) out[t][li * LANDMARK_DIMS + d] = series[s];
                        break;
                    }
                    int gap = e - s;
                    for (int t = s; t <= e; t++) {
                        float w = (t - s) / (float) gap;
                        float val = series[s] * (1 - w) + series[e] * w;
                        out[t][li * LANDMARK_DIMS + d] = val;
                    }
                    s = e;
                }
            }
        }

        return out;
    }

    public void close() {
        if (tflite != null) tflite.close();
    }
}

