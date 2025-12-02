package com.example.project_2;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class PostureDetector {
    private static final String TAG = "PostureDetector";
    private Interpreter tflite;
    private static final int INPUT_SIZE = 224; // Adjust based on your model
    private static final int PIXEL_SIZE = 3; // RGB
    private static final int IMAGE_MEAN = 128;
    private static final float IMAGE_STD = 128.0f;
    private int outputSize = 5; // Default, will be updated from model if available

    public PostureDetector(Context context) {
        try {
            // Load posture detection model - using my_model.tflite
            tflite = new Interpreter(loadModelFile(context, "my_model.tflite"));
            Log.d(TAG, "TensorFlow Lite model (my_model.tflite) loaded successfully");
            
            // Try to get model input/output info
            if (tflite != null) {
                try {
                    int inputTensorCount = tflite.getInputTensorCount();
                    int outputTensorCount = tflite.getOutputTensorCount();
                    Log.d(TAG, "Model input tensors: " + inputTensorCount + ", output tensors: " + outputTensorCount);
                    if (outputTensorCount > 0) {
                        int[] outputShape = tflite.getOutputTensor(0).shape();
                        Log.d(TAG, "Output shape: " + java.util.Arrays.toString(outputShape));
                        // Get output size from the last dimension of output shape
                        if (outputShape.length > 0) {
                            outputSize = outputShape[outputShape.length - 1];
                            Log.d(TAG, "Detected output size: " + outputSize);
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Could not get model info, using default output size: " + outputSize, e);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Error loading model. Please ensure my_model.tflite is in assets/ folder", e);
            // Model will be null, but app won't crash
        }
    }

    private ByteBuffer loadModelFile(Context context, String modelPath) throws IOException {
        try (InputStream inputStream = context.getAssets().open(modelPath)) {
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

    public PostureResult detectPosture(Bitmap bitmap) {
        if (tflite == null) {
            return new PostureResult("Model not loaded", false, "");
        }

        try {
            // Preprocess image
            Bitmap resizedBitmap = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true);
            ByteBuffer byteBuffer = convertBitmapToByteBuffer(resizedBitmap);

            // Run inference
            float[][] result = new float[1][getOutputSize()];
            tflite.run(byteBuffer, result);

            // Process results
            return interpretResult(result[0]);
        } catch (Exception e) {
            Log.e(TAG, "Error during inference", e);
            return new PostureResult("Error: " + e.getMessage(), false, "");
        }
    }

    // Keep old method for backward compatibility
    public String detectPostureString(Bitmap bitmap) {
        PostureResult result = detectPosture(bitmap);
        return result.getPosture();
    }

    private ByteBuffer convertBitmapToByteBuffer(Bitmap bitmap) {
        ByteBuffer byteBuffer = ByteBuffer.allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * PIXEL_SIZE);
        byteBuffer.order(ByteOrder.nativeOrder());

        int[] intValues = new int[INPUT_SIZE * INPUT_SIZE];
        bitmap.getPixels(intValues, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());

        int pixel = 0;
        for (int i = 0; i < INPUT_SIZE; ++i) {
            for (int j = 0; j < INPUT_SIZE; ++j) {
                final int val = intValues[pixel++];
                // Extract RGB values and normalize: (pixel - mean) / std
                byteBuffer.putFloat((((val >> 16) & 0xFF) - IMAGE_MEAN) / IMAGE_STD);
                byteBuffer.putFloat((((val >> 8) & 0xFF) - IMAGE_MEAN) / IMAGE_STD);
                byteBuffer.putFloat(((val & 0xFF) - IMAGE_MEAN) / IMAGE_STD);
            }
        }
        return byteBuffer;
    }

    private int getOutputSize() {
        // Returns the detected output size from the model, or default if not available
        return outputSize;
    }

    private PostureResult interpretResult(float[] result) {
        // Find the class with highest probability
        int maxIndex = 0;
        float maxValue = result[0];
        for (int i = 1; i < result.length; i++) {
            if (result[i] > maxValue) {
                maxValue = result[i];
                maxIndex = i;
            }
        }

        // Map indices to posture names (adjust based on your model)
        String[] postures = {"Good Posture", "Forward Lean", "Side Lean", "Hunched", "Other"};
        String[] issues = {"", "Leaning too far forward", "Leaning to one side", "Back is hunched", "Posture needs adjustment"};
        
        String postureName = maxIndex < postures.length ? postures[maxIndex] : "Unknown Posture";
        String issue = maxIndex < issues.length ? issues[maxIndex] : "";
        boolean isCorrect = maxIndex == 0; // First index is "Good Posture"
        
        String postureWithConfidence = postureName + " (" + String.format("%.1f", maxValue * 100) + "%)";
        
        return new PostureResult(postureWithConfidence, isCorrect, issue);
    }

    public static class PostureResult {
        private String posture;
        private boolean isCorrect;
        private String issue;

        public PostureResult(String posture, boolean isCorrect, String issue) {
            this.posture = posture;
            this.isCorrect = isCorrect;
            this.issue = issue;
        }

        public String getPosture() {
            return posture;
        }

        public boolean isCorrect() {
            return isCorrect;
        }

        public String getIssue() {
            return issue;
        }
    }

    public void close() {
        if (tflite != null) {
            tflite.close();
            tflite = null;
        }
    }
}

