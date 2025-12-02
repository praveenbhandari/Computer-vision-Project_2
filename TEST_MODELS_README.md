# Testing TFLite Models with Camera Feed

This script allows you to test your TFLite exercise models using a camera feed, replicating the Android app's pose detection and inference pipeline.

## Setup

1. **Install Python dependencies:**
   ```bash
   pip install -r requirements_test.txt
   ```

2. **Make sure you have a camera connected** (webcam or built-in camera)

## Usage

### Test a Single Model

```bash
python3 test_models_camera.py --model app/src/main/assets/squat_model.tflite
```

### Test All Models

```bash
./test_all_models.sh
```

Or manually test each:

```bash
# Test Squat
python3 test_models_camera.py --model app/src/main/assets/squat_model.tflite

# Test Push-up
python3 test_models_camera.py --model app/src/main/assets/pushup_model.tflite

# Test Lunge
python3 test_models_camera.py --model app/src/main/assets/lunge_model.tflite
```

## Controls

- **'q'**: Quit the camera feed
- **'r'**: Reset the frame buffer

## What It Does

1. **Pose Detection**: Uses MediaPipe to detect human pose landmarks (33 landmarks)
2. **Normalization**: Normalizes landmarks by:
   - Centering on hip position
   - Scaling by torso length
3. **Frame Buffering**: Collects 16 frames before running inference
4. **Interpolation**: Interpolates missing frames if pose is not detected
5. **Inference**: Runs the TFLite model and displays the score

## Display Information

The camera window shows:
- **Model name**: Which model is currently loaded
- **Pose status**: Whether pose is detected
- **Buffer progress**: How many frames collected (need 16 total, minimum 8 valid)
- **Score**: Exercise form score (0-100%)

## Matching Android App Behavior

This script replicates the exact processing pipeline used in the Android app:
- Same normalization method (hip-centered, torso-scaled)
- Same frame buffer size (16 frames)
- Same feature dimensions (133 = 33 landmarks × 4 + 1 validity flag)
- Same interpolation logic for missing frames

## Troubleshooting

- **No camera detected**: Make sure your camera is connected and not being used by another application
- **Model not found**: Check that the model file path is correct
- **Low scores**: Make sure you're performing the correct exercise for the model (squat for squat_model.tflite, etc.)
- **Pose not detected**: Ensure good lighting and full body visibility

