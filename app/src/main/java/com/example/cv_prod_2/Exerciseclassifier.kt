package com.example.cv_prod_2.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import com.google.mediapipe.tasks.vision.core.RunningMode
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.flex.FlexDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Classification result from the exercise model
 */
data class ClassificationResult(
    val exercise: String,
    val displayName: String,
    val confidence: Float,
    val score: Float,
    val allProbabilities: Map<String, Float> = emptyMap(),
    val bufferProgress: Int = 0,
    val landmarksDetected: Boolean = false,
    val feedback: String? = null
)

/**
 * Exercise Classifier with support for multiple exercise-specific models
 *
 * Models should be placed in app/src/main/assets/:
 * - squat_model.tflite
 * - pushup_model.tflite
 * - lunge_model.tflite
 * - (or a general model like squat_scorer_android.tflite)
 */
class ExerciseClassifier(private val context: Context) {

    companion object {
        private const val TAG = "ExerciseClassifier"

        // Landmark parameters (fixed by MediaPipe)
        private const val NUM_LANDMARKS = 33
        private const val LANDMARK_DIMS = 4  // x, y, z, visibility

        // These will be detected from model at runtime
        private var NUM_FRAMES = 16          // Default, will be updated from model
        private var FEATURE_DIMS = 99        // Default: 33*3 (x,y,z only), will be updated

        private const val SCORE_SCALE = 100f
        private const val MIN_VALID_FRAMES = 8  // Will be adjusted based on NUM_FRAMES

        // Default model to use if no exercise-specific model is found
        // Add your actual model filenames here!
        private val DEFAULT_MODEL_NAMES = listOf(
            // Common naming patterns - UPDATE THESE to match your files
            "squat_scorer_2.tflite",
            "squat_scorer.tflite",
            "squat_model.tflite",
            "squat.tflite",
            "pushup_scorer_2.tflite",
            "pushup_scorer.tflite",
            "pushup_model.tflite",
            "pushup.tflite",
            "lunge_scorer_2.tflite",
            "lunge_scorer.tflite",
            "lunge_model.tflite",
            "lunge.tflite",
            "exercise_model.tflite",
            "model.tflite"
        )

        // MediaPipe pose model
        private const val POSE_LANDMARKER_MODEL = "pose_landmarker_lite.task"

        // Exercise types (must match model training)
        val EXERCISE_TYPES = listOf(
            "squat", "pushup", "pullup", "lunge", "plank",
            "burpee", "jumping_jack", "mountain_climber", "situp",
            "deadlift", "bench_press", "dumbbell_curl", "overhead_press", "other"
        )

        val DISPLAY_NAMES = mapOf(
            "squat" to "Squat",
            "pushup" to "Push-up",
            "pullup" to "Pull-up",
            "lunge" to "Lunge",
            "plank" to "Plank",
            "burpee" to "Burpee",
            "jumping_jack" to "Jumping Jack",
            "mountain_climber" to "Mountain Climber",
            "situp" to "Sit-up",
            "deadlift" to "Deadlift",
            "bench_press" to "Bench Press",
            "dumbbell_curl" to "Dumbbell Curl",
            "overhead_press" to "Overhead Press",
            "other" to "Other"
        )
    }

    // TFLite interpreter
    private var interpreter: Interpreter? = null
    private var flexDelegate: FlexDelegate? = null
    private var modelLoaded = false
    private var currentModelFile: String? = null
    private var expectedExercise: String? = null  // Expected exercise from model filename

    // MediaPipe pose landmarker
    private var poseLandmarker: PoseLandmarker? = null

    // Frame buffer for temporal analysis (dynamically sized)
    private var frameBufferDynamic = Array(NUM_FRAMES) { FloatArray(FEATURE_DIMS) }
    private var frameValidityDynamic = BooleanArray(NUM_FRAMES) { false }
    private var frameIndex = 0
    private var framesCollected = 0
    private var minValidFrames = NUM_FRAMES / 2

    // Output tensor info (detected at runtime)
    private var exerciseOutputIdx = 0
    private var scoreOutputIdx = 1
    private var numExerciseClasses = 14

    init {
        initializePoseLandmarker()
        listAvailableModels()  // Debug: show what models exist
    }

    /**
     * Debug function to list all .tflite models in assets
     */
    private fun listAvailableModels() {
        try {
            val assetFiles = context.assets.list("") ?: emptyArray()
            val tfliteFiles = assetFiles.filter { it.endsWith(".tflite") }

            Log.d(TAG, "=== Available TFLite Models in Assets ===")
            if (tfliteFiles.isEmpty()) {
                Log.w(TAG, "  ⚠ NO .tflite files found in assets!")
            } else {
                tfliteFiles.forEach { file ->
                    Log.d(TAG, "  ✓ $file")
                }
            }
            Log.d(TAG, "=========================================")
        } catch (e: Exception) {
            Log.e(TAG, "Error listing assets", e)
        }
    }

    /**
     * Extract exercise name from model filename
     * Examples: "pushup_model.tflite" -> "pushup", "squat_model.tflite" -> "squat"
     */
    private fun extractExerciseFromFilename(filename: String): String? {
        val nameWithoutExt = filename.removeSuffix(".tflite")
        // Try to match exercise types in the filename
        EXERCISE_TYPES.forEach { exercise ->
            if (nameWithoutExt.contains(exercise, ignoreCase = true)) {
                return exercise
            }
        }
        return null
    }

    /**
     * Load a specific model file for an exercise
     *
     * @param modelFile The model filename (e.g., "squat_model.tflite") or null for default
     */
    fun loadModel(modelFile: String?) {
        // Don't reload if same model
        if (modelFile == currentModelFile && modelLoaded) {
            Log.d(TAG, "Model already loaded: $modelFile")
            return
        }

        // Close existing interpreter
        closeInterpreter()

        // Determine which model to load
        val modelToLoad = if (modelFile != null && assetExists(modelFile)) {
            Log.d(TAG, "✓ Found requested model: $modelFile")
            modelFile
        } else {
            if (modelFile != null) {
                Log.w(TAG, "⚠ Requested model NOT FOUND: $modelFile")
                Log.w(TAG, "  Make sure '$modelFile' exists in app/src/main/assets/")
            }
            // Find first available default model
            val defaultModel = DEFAULT_MODEL_NAMES.firstOrNull { assetExists(it) }
            if (defaultModel != null) {
                Log.d(TAG, "  Using fallback model: $defaultModel")
            }
            defaultModel
        }

        if (modelToLoad == null) {
            Log.e(TAG, "No model file found in assets!")
            expectedExercise = null
            return
        }

        // Extract expected exercise from filename
        expectedExercise = extractExerciseFromFilename(modelToLoad)
        if (expectedExercise != null) {
            Log.d(TAG, "Expected exercise from model filename: $expectedExercise")
        } else {
            Log.d(TAG, "Could not determine exercise from filename, will use model output")
        }

        Log.d(TAG, "Loading model: $modelToLoad")

        try {
            // Load model file
            val modelBuffer = loadModelFile(modelToLoad)

            // Create interpreter with Flex delegate for LSTM/TF ops
            flexDelegate = FlexDelegate()
            val options = Interpreter.Options().apply {
                addDelegate(flexDelegate)
            }

            interpreter = Interpreter(modelBuffer, options)

            // Detect input and output tensor configuration
            detectInputOutputConfiguration()

            currentModelFile = modelToLoad
            modelLoaded = true

            Log.d(TAG, "✓ Model loaded successfully: $modelToLoad")
            // Frame buffer already reinitialized in detectInputOutputConfiguration()

        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model: $modelToLoad", e)
            modelLoaded = false
            expectedExercise = null
        }
    }

    /**
     * Detect the input and output tensor configuration at runtime
     */
    private fun detectInputOutputConfiguration() {
        val interp = interpreter ?: return

        // Detect INPUT shape
        val inputTensor = interp.getInputTensor(0)
        val inputShape = inputTensor.shape()
        Log.d(TAG, "Input tensor shape: ${inputShape.contentToString()}, dtype=${inputTensor.dataType()}")

        // Expected shape: [batch, frames, features] or [frames, features]
        if (inputShape.size >= 2) {
            val framesIdx = if (inputShape.size == 3) 1 else 0
            val featuresIdx = if (inputShape.size == 3) 2 else 1

            NUM_FRAMES = inputShape[framesIdx]
            FEATURE_DIMS = inputShape[featuresIdx]

            Log.d(TAG, "Detected: NUM_FRAMES=$NUM_FRAMES, FEATURE_DIMS=$FEATURE_DIMS")

            // Reinitialize frame buffer with correct size
            reinitializeFrameBuffer()
        }

        // Detect OUTPUT configuration
        val numOutputs = interp.outputTensorCount
        Log.d(TAG, "Model has $numOutputs output tensors")

        for (i in 0 until numOutputs) {
            val tensor = interp.getOutputTensor(i)
            val shape = tensor.shape()
            val numElements = shape.fold(1) { acc, dim -> acc * dim }

            Log.d(TAG, "Output[$i]: shape=${shape.contentToString()}, elements=$numElements, dtype=${tensor.dataType()}")

            // Heuristic: larger output is exercise probabilities, smaller is score
            when {
                numElements > 2 -> {
                    exerciseOutputIdx = i
                    numExerciseClasses = numElements
                }
                numElements == 1 -> {
                    scoreOutputIdx = i
                }
            }
        }

        Log.d(TAG, "Config: exerciseIdx=$exerciseOutputIdx ($numExerciseClasses classes), scoreIdx=$scoreOutputIdx")
    }

    private fun reinitializeFrameBuffer() {
        // Recreate frame buffer with detected dimensions
        frameBufferDynamic = Array(NUM_FRAMES) { FloatArray(FEATURE_DIMS) }
        frameValidityDynamic = BooleanArray(NUM_FRAMES) { false }
        frameIndex = 0
        framesCollected = 0
        minValidFrames = (NUM_FRAMES / 2).coerceAtLeast(4)
        Log.d(TAG, "Frame buffer reinitialized: $NUM_FRAMES frames x $FEATURE_DIMS features, minValid=$minValidFrames")
    }

    private fun assetExists(filename: String): Boolean {
        return try {
            context.assets.open(filename).use { true }
        } catch (e: Exception) {
            false
        }
    }

    private fun loadModelFile(modelName: String): MappedByteBuffer {
        val assetFileDescriptor = context.assets.openFd(modelName)
        val inputStream = FileInputStream(assetFileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = assetFileDescriptor.startOffset
        val declaredLength = assetFileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    private fun initializePoseLandmarker() {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(POSE_LANDMARKER_MODEL)
                .build()

            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.IMAGE)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()

            poseLandmarker = PoseLandmarker.createFromOptions(context, options)
            Log.d(TAG, "✓ MediaPipe Pose Landmarker initialized")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Pose Landmarker", e)
        }
    }

    /**
     * Process a camera frame
     */
    fun processFrame(imageProxy: ImageProxy): ClassificationResult {
        // Ensure model is loaded
        if (!modelLoaded) {
            loadModel(null)
        }

        // Convert to bitmap
        val bitmap = imageProxyToBitmap(imageProxy)
        if (bitmap == null) {
            return createBufferingResult(false)
        }

        // Detect pose
        val landmarks = detectPose(bitmap)
        val landmarksDetected = landmarks != null

        // Add to frame buffer
        addFrameToBuffer(landmarks)

        // Calculate buffer progress
        val validFrames = frameValidityDynamic.count { it }
        val bufferProgress = (validFrames.toFloat() / NUM_FRAMES * 100).toInt()

        // Check if we have enough frames
        if (validFrames < minValidFrames) {
            return createBufferingResult(landmarksDetected, bufferProgress)
        }

        // Run inference
        return runInference(landmarksDetected, bufferProgress)
    }

    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            val bitmap = Bitmap.createBitmap(
                imageProxy.width,
                imageProxy.height,
                Bitmap.Config.ARGB_8888
            )

            val yBuffer = imageProxy.planes[0].buffer
            val uBuffer = imageProxy.planes[1].buffer
            val vBuffer = imageProxy.planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            val yuvImage = android.graphics.YuvImage(
                nv21,
                android.graphics.ImageFormat.NV21,
                imageProxy.width,
                imageProxy.height,
                null
            )

            val out = java.io.ByteArrayOutputStream()
            yuvImage.compressToJpeg(
                android.graphics.Rect(0, 0, imageProxy.width, imageProxy.height),
                90,
                out
            )

            val imageBytes = out.toByteArray()
            android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)

        } catch (e: Exception) {
            Log.e(TAG, "Failed to convert ImageProxy to Bitmap", e)
            null
        }
    }

    private fun detectPose(bitmap: Bitmap): FloatArray? {
        val landmarker = poseLandmarker ?: return null

        return try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            val result: PoseLandmarkerResult = landmarker.detect(mpImage)

            if (result.landmarks().isEmpty()) {
                return null
            }

            val poseLandmarks = result.landmarks()[0]
            if (poseLandmarks.size < NUM_LANDMARKS) {
                return null
            }

            // Convert to float array [x, y, z, visibility] for each landmark
            val landmarks = FloatArray(NUM_LANDMARKS * LANDMARK_DIMS)
            for (i in 0 until NUM_LANDMARKS) {
                val landmark = poseLandmarks[i]
                landmarks[i * LANDMARK_DIMS + 0] = landmark.x()
                landmarks[i * LANDMARK_DIMS + 1] = landmark.y()
                landmarks[i * LANDMARK_DIMS + 2] = landmark.z()
                landmarks[i * LANDMARK_DIMS + 3] = landmark.visibility().orElse(0f)
            }

            landmarks

        } catch (e: Exception) {
            Log.e(TAG, "Pose detection failed", e)
            null
        }
    }

    private fun addFrameToBuffer(landmarks: FloatArray?) {
        val idx = frameIndex % NUM_FRAMES

        if (landmarks != null) {
            // Prepare features based on what model expects
            val features = prepareFeatures(landmarks)

            // Copy to frame buffer (up to available space)
            val copyLen = minOf(features.size, FEATURE_DIMS)
            System.arraycopy(features, 0, frameBufferDynamic[idx], 0, copyLen)

            // Fill remaining with zeros if features are shorter than expected
            if (copyLen < FEATURE_DIMS) {
                for (i in copyLen until FEATURE_DIMS) {
                    frameBufferDynamic[idx][i] = 0f
                }
            }

            frameValidityDynamic[idx] = true
        } else {
            // Mark frame as invalid
            frameBufferDynamic[idx].fill(0f)
            frameValidityDynamic[idx] = false
        }

        frameIndex++
        framesCollected = minOf(framesCollected + 1, NUM_FRAMES)
    }

    /**
     * Prepare features based on model's expected input dimensions
     */
    private fun prepareFeatures(landmarks: FloatArray): FloatArray {
        // Normalize landmarks first
        val normalized = normalizeLandmarks(landmarks)

        // Determine feature format based on FEATURE_DIMS
        return when {
            // 99 features = 33 landmarks * 3 (x, y, z only)
            FEATURE_DIMS == 99 || FEATURE_DIMS == 100 -> {
                val features = FloatArray(FEATURE_DIMS)
                for (i in 0 until NUM_LANDMARKS) {
                    features[i * 3 + 0] = normalized[i * LANDMARK_DIMS + 0]  // x
                    features[i * 3 + 1] = normalized[i * LANDMARK_DIMS + 1]  // y
                    features[i * 3 + 2] = normalized[i * LANDMARK_DIMS + 2]  // z
                }
                // Add validity flag if needed
                if (FEATURE_DIMS == 100) {
                    features[99] = 1.0f
                }
                features
            }
            // 132 features = 33 landmarks * 4 (x, y, z, visibility)
            FEATURE_DIMS == 132 -> {
                normalized
            }
            // 133 features = 33 * 4 + 1 validity flag
            FEATURE_DIMS == 133 -> {
                val features = FloatArray(133)
                System.arraycopy(normalized, 0, features, 0, normalized.size)
                features[132] = 1.0f  // validity flag
                features
            }
            // 66 features = 33 landmarks * 2 (x, y only)
            FEATURE_DIMS == 66 || FEATURE_DIMS == 67 -> {
                val features = FloatArray(FEATURE_DIMS)
                for (i in 0 until NUM_LANDMARKS) {
                    features[i * 2 + 0] = normalized[i * LANDMARK_DIMS + 0]  // x
                    features[i * 2 + 1] = normalized[i * LANDMARK_DIMS + 1]  // y
                }
                if (FEATURE_DIMS == 67) {
                    features[66] = 1.0f
                }
                features
            }
            // Default: use as many normalized values as needed
            else -> {
                val features = FloatArray(FEATURE_DIMS)
                val copyLen = minOf(normalized.size, FEATURE_DIMS - 1)
                System.arraycopy(normalized, 0, features, 0, copyLen)
                // Last element as validity flag
                if (FEATURE_DIMS > copyLen) {
                    features[FEATURE_DIMS - 1] = 1.0f
                }
                features
            }
        }
    }

    private fun normalizeLandmarks(landmarks: FloatArray): FloatArray {
        val normalized = FloatArray(NUM_LANDMARKS * LANDMARK_DIMS)

        // Get hip center (landmarks 23, 24)
        val leftHipX = landmarks[23 * LANDMARK_DIMS + 0]
        val leftHipY = landmarks[23 * LANDMARK_DIMS + 1]
        val rightHipX = landmarks[24 * LANDMARK_DIMS + 0]
        val rightHipY = landmarks[24 * LANDMARK_DIMS + 1]
        val hipCenterX = (leftHipX + rightHipX) / 2
        val hipCenterY = (leftHipY + rightHipY) / 2

        // Get shoulder center (landmarks 11, 12)
        val leftShoulderX = landmarks[11 * LANDMARK_DIMS + 0]
        val leftShoulderY = landmarks[11 * LANDMARK_DIMS + 1]
        val rightShoulderX = landmarks[12 * LANDMARK_DIMS + 0]
        val rightShoulderY = landmarks[12 * LANDMARK_DIMS + 1]
        val shoulderCenterX = (leftShoulderX + rightShoulderX) / 2
        val shoulderCenterY = (leftShoulderY + rightShoulderY) / 2

        // Calculate torso length for scale
        val torsoLength = kotlin.math.sqrt(
            (shoulderCenterX - hipCenterX) * (shoulderCenterX - hipCenterX) +
                    (shoulderCenterY - hipCenterY) * (shoulderCenterY - hipCenterY)
        ).coerceAtLeast(0.001f)

        // Normalize each landmark
        for (i in 0 until NUM_LANDMARKS) {
            normalized[i * LANDMARK_DIMS + 0] = (landmarks[i * LANDMARK_DIMS + 0] - hipCenterX) / torsoLength
            normalized[i * LANDMARK_DIMS + 1] = (landmarks[i * LANDMARK_DIMS + 1] - hipCenterY) / torsoLength
            normalized[i * LANDMARK_DIMS + 2] = landmarks[i * LANDMARK_DIMS + 2] / torsoLength
            normalized[i * LANDMARK_DIMS + 3] = landmarks[i * LANDMARK_DIMS + 3]
        }

        return normalized
    }

    private fun prepareInputBuffer(): ByteBuffer {
        val inputBuffer = ByteBuffer.allocateDirect(4 * NUM_FRAMES * FEATURE_DIMS)
        inputBuffer.order(ByteOrder.nativeOrder())

        // Handle missing frames with interpolation
        val processedFrames = interpolateFrames()

        for (frame in processedFrames) {
            for (value in frame) {
                inputBuffer.putFloat(value)
            }
        }

        inputBuffer.rewind()
        return inputBuffer
    }

    private fun interpolateFrames(): Array<FloatArray> {
        val result = Array(NUM_FRAMES) { FloatArray(FEATURE_DIMS) }

        // Find valid frame indices
        val validIndices = mutableListOf<Int>()
        for (i in 0 until NUM_FRAMES) {
            if (frameValidityDynamic[i]) {
                validIndices.add(i)
            }
        }

        if (validIndices.isEmpty()) {
            return result
        }

        // Fill each frame
        for (i in 0 until NUM_FRAMES) {
            if (frameValidityDynamic[i]) {
                System.arraycopy(frameBufferDynamic[i], 0, result[i], 0, FEATURE_DIMS)
            } else {
                // Find nearest valid frames for interpolation
                val prevIdx = validIndices.lastOrNull { it < i } ?: validIndices.last()
                val nextIdx = validIndices.firstOrNull { it > i } ?: validIndices.first()

                if (prevIdx == nextIdx) {
                    System.arraycopy(frameBufferDynamic[prevIdx], 0, result[i], 0, FEATURE_DIMS)
        } else {
                    // Linear interpolation
                    val t = (i - prevIdx).toFloat() / (nextIdx - prevIdx)
                    for (j in 0 until FEATURE_DIMS) {
                        result[i][j] = frameBufferDynamic[prevIdx][j] * (1 - t) + frameBufferDynamic[nextIdx][j] * t
                    }
                }
            }
        }

        return result
    }

    private fun runInference(landmarksDetected: Boolean, bufferProgress: Int): ClassificationResult {
        if (interpreter == null || !modelLoaded) {
            return createErrorResult("Model not loaded", landmarksDetected, bufferProgress)
        }

        try {
            val inputBuffer = prepareInputBuffer()
            val interp = interpreter!!

            // Allocate output buffers
            val numOutputs = interp.outputTensorCount
            val outputs = mutableMapOf<Int, Any>()

            var exerciseProbs: FloatArray? = null
            var scoreArray: FloatArray? = null

            for (i in 0 until numOutputs) {
                val tensor = interp.getOutputTensor(i)
                val shape = tensor.shape()
                val numElements = shape.fold(1) { acc, dim -> acc * dim }

                when {
                    numElements > 2 -> {
                        exerciseProbs = FloatArray(numElements)
                        outputs[i] = arrayOf(exerciseProbs)
                    }
                    numElements == 1 -> {
                        scoreArray = FloatArray(1)
                        outputs[i] = arrayOf(scoreArray)
                    }
                }
            }

            // Run inference
            interp.runForMultipleInputsOutputs(arrayOf(inputBuffer), outputs)

            // Extract results
            val score = (scoreArray?.getOrElse(0) { 0f } ?: 0f).coerceIn(0f, 1f) * SCORE_SCALE

            // Find best exercise
            var maxIdx = 0
            var maxProb = 0f
            exerciseProbs?.forEachIndexed { i, prob ->
                if (prob > maxProb) {
                    maxProb = prob
                    maxIdx = i
                }
            }

            // Use expected exercise from model filename if available, otherwise use model output
            val exercise: String
            val confidence: Float
            
            if (expectedExercise != null) {
                // When a specific model is loaded (e.g., pushup_model.tflite), use the expected exercise
                // The model output probabilities might not match the EXERCISE_TYPES order
                exercise = expectedExercise!!
                
                // For exercise-specific models, use maxProb as confidence
                // The model is detecting correctly (score is correct), and maxProb represents
                // the model's confidence in its detection, regardless of probability index order
                confidence = maxProb
                
                // Log probabilities for debugging
                if (exerciseProbs != null) {
                    val expectedIdx = EXERCISE_TYPES.indexOf(exercise)
                    val expectedProb = if (expectedIdx >= 0 && expectedIdx < exerciseProbs.size) {
                        exerciseProbs[expectedIdx]
                    } else {
                        0f
                    }
                    Log.d(TAG, "Expected exercise '$exercise' (idx=$expectedIdx, prob=${(expectedProb * 100).toInt()}%), using maxProb=${(maxProb * 100).toInt()}% as confidence")
                    Log.d(TAG, "All probabilities: ${EXERCISE_TYPES.take(exerciseProbs.size).mapIndexed { i, name -> "$name=${(exerciseProbs[i] * 100).toInt()}%" }.joinToString(", ")}")
                }
            } else {
                // For general models, use the max probability index
                exercise = EXERCISE_TYPES.getOrElse(maxIdx) { "other" }
                confidence = maxProb
            }
            
            val displayName = DISPLAY_NAMES[exercise] ?: exercise.replaceFirstChar { it.uppercase() }

            val allProbs = exerciseProbs?.let { probs ->
                EXERCISE_TYPES.mapIndexed { i, name -> name to probs.getOrElse(i) { 0f } }.toMap()
            } ?: emptyMap()

            Log.d(TAG, "✓ Inference: $displayName (${(confidence * 100).toInt()}%), score=${score.toInt()}")

            val feedback = generateFeedback(exercise, score, confidence)

            return ClassificationResult(
                exercise = exercise,
                displayName = displayName,
                confidence = confidence,
                score = score,
                allProbabilities = allProbs,
                bufferProgress = 100,
                landmarksDetected = landmarksDetected,
                feedback = feedback
            )

        } catch (e: Exception) {
            Log.e(TAG, "Inference error", e)
            return createErrorResult("Inference error: ${e.message}", landmarksDetected, bufferProgress)
        }
    }

    private fun generateFeedback(exercise: String, score: Float, confidence: Float): String {
        if (confidence < 0.5f) {
            return "Position yourself clearly in the frame"
        }

        return when {
            score >= 90 -> "Excellent form! Keep it up! 🌟"
            score >= 80 -> "Great job! Minor adjustments needed"
            score >= 70 -> "Good effort! Focus on your form"
            score >= 60 -> "Keep practicing! Watch your posture"
            else -> "Review the tutorial for proper form"
        }
    }

    private fun createBufferingResult(landmarksDetected: Boolean, progress: Int = 0): ClassificationResult {
        return ClassificationResult(
            exercise = "buffering",
            displayName = "Analyzing...",
            confidence = 0f,
            score = 0f,
            bufferProgress = progress,
            landmarksDetected = landmarksDetected,
            feedback = if (landmarksDetected) "Hold your position..." else "Step into the frame"
        )
    }

    private fun createErrorResult(message: String, landmarksDetected: Boolean, progress: Int): ClassificationResult {
        return ClassificationResult(
            exercise = "error",
            displayName = "Error",
            confidence = 0f,
            score = 0f,
            bufferProgress = progress,
            landmarksDetected = landmarksDetected,
            feedback = message
        )
    }

    private fun clearFrameBuffer() {
        frameBufferDynamic.forEach { it.fill(0f) }
        frameValidityDynamic.fill(false)
        frameIndex = 0
        framesCollected = 0
    }

    private fun closeInterpreter() {
        interpreter?.close()
        interpreter = null
        flexDelegate?.close()
        flexDelegate = null
        modelLoaded = false
        currentModelFile = null
        expectedExercise = null
    }

    fun close() {
        closeInterpreter()
        poseLandmarker?.close()
        poseLandmarker = null
    }
}