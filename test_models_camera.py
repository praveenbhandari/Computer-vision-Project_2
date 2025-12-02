#!/usr/bin/env python3
"""
Test TFLite models with camera feed
Replicates the Android app's pose detection and inference pipeline
"""

import cv2
import numpy as np
import tensorflow as tf
import mediapipe as mp
from collections import deque
import argparse
import os

# Constants matching Android app
NUM_FRAMES = 16
NUM_LANDMARKS = 33
LANDMARK_DIMS = 4  # x, y, z, visibility
FEATURE_DIMS = 133  # 33 * 4 + 1 validity flag
MIN_VALID_FRAMES = 8

# Landmark indices for normalization
LEFT_SHOULDER = 11
RIGHT_SHOULDER = 12
LEFT_HIP = 23
RIGHT_HIP = 24


class ExerciseModelTester:
    def __init__(self, model_path):
        """Initialize the model tester with a TFLite model"""
        self.model_path = model_path
        self.model_name = os.path.basename(model_path)
        
        # Load TFLite model
        print(f"Loading model: {self.model_name}")
        self.interpreter = tf.lite.Interpreter(model_path=model_path)
        self.interpreter.allocate_tensors()
        
        # Get input/output details
        self.input_details = self.interpreter.get_input_details()
        self.output_details = self.interpreter.get_output_details()
        
        input_shape = self.input_details[0]['shape']
        output_shape = self.output_details[0]['shape']
        
        print(f"Input shape: {input_shape}")
        print(f"Output shape: {output_shape}")
        
        # Initialize MediaPipe Pose
        self.mp_pose = mp.solutions.pose
        self.pose = self.mp_pose.Pose(
            static_image_mode=False,
            model_complexity=1,
            enable_segmentation=False,
            min_detection_confidence=0.5,
            min_tracking_confidence=0.5
        )
        self.mp_drawing = mp.solutions.drawing_utils
        
        # Frame buffer
        self.frame_buffer = deque(maxlen=NUM_FRAMES)
        self.frame_validity = deque(maxlen=NUM_FRAMES)
        
        print(f"✓ Model loaded: {self.model_name}")
        print(f"✓ MediaPipe Pose initialized")
        print("-" * 50)
    
    def normalize_landmarks(self, landmarks):
        """Normalize landmarks: center on hip, scale by torso length"""
        normalized = np.zeros((NUM_LANDMARKS, LANDMARK_DIMS), dtype=np.float32)
        
        # Get hip center
        left_hip = landmarks[LEFT_HIP]
        right_hip = landmarks[RIGHT_HIP]
        hip_center = np.array([
            (left_hip[0] + right_hip[0]) / 2,
            (left_hip[1] + right_hip[1]) / 2
        ])
        
        # Get shoulder center
        left_shoulder = landmarks[LEFT_SHOULDER]
        right_shoulder = landmarks[RIGHT_SHOULDER]
        shoulder_center = np.array([
            (left_shoulder[0] + right_shoulder[0]) / 2,
            (left_shoulder[1] + right_shoulder[1]) / 2
        ])
        
        # Calculate torso length for scale
        torso_length = np.linalg.norm(shoulder_center - hip_center)
        torso_length = max(torso_length, 0.001)  # Avoid division by zero
        
        # Normalize each landmark
        for i in range(NUM_LANDMARKS):
            landmark = landmarks[i]
            # Center on hip and scale by torso length
            normalized[i][0] = (landmark[0] - hip_center[0]) / torso_length  # x
            normalized[i][1] = (landmark[1] - hip_center[1]) / torso_length  # y
            normalized[i][2] = landmark[2] / torso_length  # z
            normalized[i][3] = landmark[3]  # visibility (keep as is)
        
        return normalized
    
    def extract_landmarks(self, image):
        """Extract pose landmarks from image using MediaPipe"""
        rgb_image = cv2.cvtColor(image, cv2.COLOR_BGR2RGB)
        results = self.pose.process(rgb_image)
        
        if not results.pose_landmarks:
            return None
        
        # Extract landmarks: [x, y, z, visibility]
        landmarks = np.zeros((NUM_LANDMARKS, LANDMARK_DIMS), dtype=np.float32)
        
        for i, landmark in enumerate(results.pose_landmarks.landmark):
            if i >= NUM_LANDMARKS:
                break
            landmarks[i] = [
                landmark.x,      # Normalized x (0-1)
                landmark.y,      # Normalized y (0-1)
                landmark.z,      # Depth
                landmark.visibility  # Visibility score
            ]
        
        return landmarks
    
    def prepare_features(self, normalized_landmarks):
        """Prepare features array: 133 dims = 33 * 4 + 1 validity flag"""
        features = np.zeros(FEATURE_DIMS, dtype=np.float32)
        
        # Flatten normalized landmarks
        for i in range(NUM_LANDMARKS):
            for j in range(LANDMARK_DIMS):
                features[i * LANDMARK_DIMS + j] = normalized_landmarks[i][j]
        
        # Add validity flag
        features[132] = 1.0
        
        return features
    
    def interpolate_frames(self):
        """Interpolate missing frames in buffer"""
        processed = []
        buffer_list = list(self.frame_buffer)
        validity_list = list(self.frame_validity)
        
        # Find all valid frame indices
        valid_indices = [i for i in range(len(validity_list)) if validity_list[i]]
        
        if not valid_indices:
            # No valid frames, return zeros
            return [np.zeros(FEATURE_DIMS, dtype=np.float32) for _ in range(NUM_FRAMES)]
        
        for i in range(NUM_FRAMES):
            if i < len(validity_list) and validity_list[i]:
                # Valid frame exists
                processed.append(buffer_list[i].copy())
            else:
                # Need to interpolate
                # Find nearest valid frames
                prev_idx = None
                next_idx = None
                
                # Look backward
                for j in range(i - 1, -1, -1):
                    if j < len(validity_list) and validity_list[j]:
                        prev_idx = j
                        break
                
                # Look forward
                for j in range(i + 1, len(validity_list)):
                    if j < len(validity_list) and validity_list[j]:
                        next_idx = j
                        break
                
                # Interpolate or use nearest
                if prev_idx is not None and next_idx is not None:
                    # Linear interpolation
                    alpha = (i - prev_idx) / (next_idx - prev_idx)
                    interpolated = (
                        buffer_list[prev_idx] * (1 - alpha) +
                        buffer_list[next_idx] * alpha
                    )
                    processed.append(interpolated)
                elif prev_idx is not None:
                    # Use previous frame
                    processed.append(buffer_list[prev_idx].copy())
                elif next_idx is not None:
                    # Use next frame
                    processed.append(buffer_list[next_idx].copy())
                else:
                    # Use first valid frame
                    processed.append(buffer_list[valid_indices[0]].copy())
        
        return processed
    
    def run_inference(self):
        """Run inference on buffered frames"""
        if len(self.frame_buffer) < MIN_VALID_FRAMES:
            return None
        
        # Interpolate frames
        processed_frames = self.interpolate_frames()
        
        # Prepare input: [1, NUM_FRAMES, FEATURE_DIMS]
        input_data = np.array([processed_frames], dtype=np.float32)
        
        # Run inference
        self.interpreter.set_tensor(self.input_details[0]['index'], input_data)
        self.interpreter.invoke()
        
        # Get output
        output = self.interpreter.get_tensor(self.output_details[0]['index'])
        
        return output[0][0]  # Extract score
    
    def process_frame(self, image):
        """Process a single frame"""
        # Extract landmarks
        landmarks = self.extract_landmarks(image)
        landmarks_detected = landmarks is not None
        
        if landmarks_detected:
            # Normalize landmarks
            normalized = self.normalize_landmarks(landmarks)
            # Prepare features
            features = self.prepare_features(normalized)
            # Add to buffer
            self.frame_buffer.append(features)
            self.frame_validity.append(True)
        else:
            # Add invalid frame
            self.frame_buffer.append(np.zeros(FEATURE_DIMS, dtype=np.float32))
            self.frame_validity.append(False)
        
        # Run inference if we have enough frames
        score = None
        if len(self.frame_buffer) >= MIN_VALID_FRAMES:
            score = self.run_inference()
        
        return landmarks_detected, score
    
    def draw_landmarks(self, image):
        """Draw pose landmarks on image"""
        rgb_image = cv2.cvtColor(image, cv2.COLOR_BGR2RGB)
        results = self.pose.process(rgb_image)
        
        if results.pose_landmarks:
            annotated_image = image.copy()
            self.mp_drawing.draw_landmarks(
                annotated_image,
                results.pose_landmarks,
                self.mp_pose.POSE_CONNECTIONS,
                self.mp_drawing.DrawingSpec(color=(0, 255, 0), thickness=2, circle_radius=2),
                self.mp_drawing.DrawingSpec(color=(0, 255, 0), thickness=2)
            )
            return annotated_image
        
        return image
    
    def test_camera(self):
        """Test model with camera feed"""
        cap = cv2.VideoCapture(0)
        
        if not cap.isOpened():
            print("Error: Could not open camera")
            return
        
        print("\n" + "=" * 50)
        print(f"Testing {self.model_name} with camera")
        print("Press 'q' to quit, 'r' to reset buffer")
        print("=" * 50 + "\n")
        
        frame_count = 0
        
        while True:
            ret, frame = cap.read()
            if not ret:
                break
            
            # Flip horizontally for mirror effect
            frame = cv2.flip(frame, 1)
            
            # Process frame
            landmarks_detected, score = self.process_frame(frame)
            
            # Draw landmarks (draw_landmarks processes the image itself)
            frame = self.draw_landmarks(frame)
            
            # Display info
            buffer_size = sum(self.frame_validity)
            buffer_progress = int((buffer_size / NUM_FRAMES) * 100)
            
            # Status text
            status_y = 30
            cv2.putText(frame, f"Model: {self.model_name}", (10, status_y),
                       cv2.FONT_HERSHEY_SIMPLEX, 0.6, (255, 255, 255), 2)
            status_y += 25
            
            if landmarks_detected:
                cv2.putText(frame, "Pose: Detected", (10, status_y),
                           cv2.FONT_HERSHEY_SIMPLEX, 0.6, (0, 255, 0), 2)
            else:
                cv2.putText(frame, "Pose: Not Detected", (10, status_y),
                           cv2.FONT_HERSHEY_SIMPLEX, 0.6, (0, 0, 255), 2)
            status_y += 25
            
            cv2.putText(frame, f"Buffer: {buffer_size}/{NUM_FRAMES} ({buffer_progress}%)",
                       (10, status_y), cv2.FONT_HERSHEY_SIMPLEX, 0.6, (255, 255, 255), 2)
            status_y += 25
            
            if score is not None:
                score_int = int(score * 100)
                color = (0, 255, 0) if score_int > 70 else (0, 165, 255) if score_int > 50 else (0, 0, 255)
                cv2.putText(frame, f"Score: {score_int}%", (10, status_y),
                           cv2.FONT_HERSHEY_SIMPLEX, 0.8, color, 2)
            else:
                cv2.putText(frame, "Score: Buffering...", (10, status_y),
                           cv2.FONT_HERSHEY_SIMPLEX, 0.6, (128, 128, 128), 2)
            
            # Instructions
            cv2.putText(frame, "Press 'q' to quit, 'r' to reset", (10, frame.shape[0] - 20),
                       cv2.FONT_HERSHEY_SIMPLEX, 0.5, (200, 200, 200), 1)
            
            cv2.imshow('Exercise Model Tester', frame)
            
            key = cv2.waitKey(1) & 0xFF
            if key == ord('q'):
                break
            elif key == ord('r'):
                # Reset buffer
                self.frame_buffer.clear()
                self.frame_validity.clear()
                print("Buffer reset")
        
        cap.release()
        cv2.destroyAllWindows()


def main():
    parser = argparse.ArgumentParser(description='Test TFLite exercise models with camera')
    parser.add_argument('--model', type=str, required=True,
                       help='Path to TFLite model file')
    
    args = parser.parse_args()
    
    if not os.path.exists(args.model):
        print(f"Error: Model file not found: {args.model}")
        return
    
    tester = ExerciseModelTester(args.model)
    tester.test_camera()


if __name__ == '__main__':
    main()

