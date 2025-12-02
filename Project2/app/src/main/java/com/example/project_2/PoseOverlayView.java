package com.example.project_2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.util.AttributeSet;
import android.view.View;

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;

import java.util.List;

/**
 * Custom view to overlay pose landmarks on the camera preview.
 */
public class PoseOverlayView extends View {
    private static final String TAG = "PoseOverlayView";
    
    private List<NormalizedLandmark> landmarks = null;
    private int imageRotation = 0; // Rotation in degrees (0, 90, 180, 270)
    private boolean isFrontCamera = false; // Whether front camera is being used
    private Paint pointPaint;
    private Paint linePaint;
    private Paint textPaint;
    
    // Pose connections (key point pairs to draw lines between)
    private static final int[][] POSE_CONNECTIONS = {
        // Face
        {0, 1}, {1, 2}, {2, 3}, {3, 7},
        {0, 4}, {4, 5}, {5, 6}, {6, 8},
        // Upper body
        {9, 10}, // Left shoulder to right shoulder
        {11, 12}, // Left shoulder to right shoulder (alternative)
        {11, 13}, {13, 15}, // Left arm
        {12, 14}, {14, 16}, // Right arm
        // Torso
        {11, 23}, {12, 24}, // Shoulders to hips
        {23, 24}, // Left hip to right hip
        // Lower body
        {23, 25}, {25, 27}, // Left leg
        {24, 26}, {26, 28}, // Right leg
        // Additional connections
        {15, 17}, {15, 19}, {15, 21}, // Left hand
        {16, 18}, {16, 20}, {16, 22}, // Right hand
        {27, 29}, {27, 31}, // Left foot
        {28, 30}, {28, 32}  // Right foot
    };
    
    public PoseOverlayView(Context context) {
        super(context);
        init();
    }
    
    public PoseOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    
    public PoseOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }
    
    private void init() {
        // Point paint (for landmarks)
        pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pointPaint.setColor(Color.rgb(0, 255, 0)); // Green
        pointPaint.setStyle(Paint.Style.FILL);
        pointPaint.setStrokeWidth(8f);
        
        // Line paint (for connections)
        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(Color.rgb(0, 200, 0)); // Darker green
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(4f);
        
        // Text paint (for labels)
        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(24f);
        textPaint.setFakeBoldText(true);
    }
    
    /**
     * Update the landmarks to draw.
     */
    public void updateLandmarks(List<NormalizedLandmark> landmarks) {
        this.landmarks = landmarks;
        postInvalidate(); // Redraw on UI thread
    }
    
    /**
     * Set image rotation and camera facing for proper coordinate transformation.
     * @param rotationDegrees Rotation of the image (0, 90, 180, 270)
     * @param isFrontCamera Whether front camera is being used
     */
    public void setImageTransform(int rotationDegrees, boolean isFrontCamera) {
        this.imageRotation = rotationDegrees;
        this.isFrontCamera = isFrontCamera;
        postInvalidate();
    }
    
    /**
     * Clear the landmarks.
     */
    public void clearLandmarks() {
        this.landmarks = null;
        postInvalidate();
    }
    
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        
        if (landmarks == null || landmarks.isEmpty()) {
            return;
        }
        
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        
        // Convert normalized landmarks to screen coordinates
        // MediaPipe landmarks are in image coordinate space (0-1)
        // We need to transform them to match the PreviewView display
        
        PointF[] points = new PointF[landmarks.size()];
        
        for (int i = 0; i < landmarks.size() && i < points.length; i++) {
            NormalizedLandmark lm = landmarks.get(i);
            float visibility = lm.visibility().orElse(0.0f);
            
            // Only draw if visibility is above threshold
            if (visibility > 0.3f) {
                float x = lm.x(); // Normalized x (0-1) in image space
                float y = lm.y(); // Normalized y (0-1) in image space
                
                // Transform coordinates based on image rotation
                // Most phones have imageRotation = 90 (portrait mode)
                float screenX, screenY;
                
                if (imageRotation == 90) {
                    // Image is rotated 90 degrees clockwise
                    // Transform: (x, y) in image -> (1-y, x) in screen
                    screenX = (1f - y) * viewWidth;
                    screenY = x * viewHeight;
                } else if (imageRotation == 270) {
                    // Image is rotated 270 degrees (or -90)
                    // Transform: (x, y) in image -> (y, 1-x) in screen
                    screenX = y * viewWidth;
                    screenY = (1f - x) * viewHeight;
                } else if (imageRotation == 180) {
                    // Image is rotated 180 degrees
                    // Transform: (x, y) in image -> (1-x, 1-y) in screen
                    screenX = (1f - x) * viewWidth;
                    screenY = (1f - y) * viewHeight;
                } else {
                    // No rotation (0 degrees) - direct mapping
                    screenX = x * viewWidth;
                    screenY = y * viewHeight;
                }
                
                // For front camera, mirror horizontally
                if (isFrontCamera) {
                    screenX = viewWidth - screenX;
                }
                
                points[i] = new PointF(screenX, screenY);
            } else {
                points[i] = null; // Don't draw low visibility points
            }
        }
        
        // Draw connections (skeleton)
        for (int[] connection : POSE_CONNECTIONS) {
            if (connection[0] < points.length && connection[1] < points.length) {
                PointF start = points[connection[0]];
                PointF end = points[connection[1]];
                
                if (start != null && end != null) {
                    canvas.drawLine(start.x, start.y, end.x, end.y, linePaint);
                }
            }
        }
        
        // Draw key points
        for (PointF point : points) {
            if (point != null) {
                canvas.drawCircle(point.x, point.y, 6f, pointPaint);
            }
        }
        
    }
}

