#!/bin/bash
# Test all TFLite models with camera feed

MODELS_DIR="app/src/main/assets"

echo "=========================================="
echo "Testing All Exercise Models"
echo "=========================================="
echo ""

# Test Squat Model
echo "1. Testing Squat Model..."
python3 test_models_camera.py --model "$MODELS_DIR/squat_model.tflite" &
SQUAT_PID=$!
sleep 2
echo "   Squat model running (PID: $SQUAT_PID)"
echo "   Press 'q' in the camera window to continue to next model"
wait $SQUAT_PID

echo ""
echo "2. Testing Push-up Model..."
python3 test_models_camera.py --model "$MODELS_DIR/pushup_model.tflite" &
PUSHUP_PID=$!
sleep 2
echo "   Push-up model running (PID: $PUSHUP_PID)"
echo "   Press 'q' in the camera window to continue to next model"
wait $PUSHUP_PID

echo ""
echo "3. Testing Lunge Model..."
python3 test_models_camera.py --model "$MODELS_DIR/lunge_model.tflite" &
LUNGE_PID=$!
sleep 2
echo "   Lunge model running (PID: $LUNGE_PID)"
echo "   Press 'q' in the camera window to finish"
wait $LUNGE_PID

echo ""
echo "=========================================="
echo "All models tested!"
echo "=========================================="

