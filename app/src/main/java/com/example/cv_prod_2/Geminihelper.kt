package com.example.cv_prod_2.ai

import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.GenerateContentResponse
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * GeminiHelper - AI-powered workout suggestions using Google's Gemini API
 * 
 * Features:
 * - Real-time form feedback based on detection scores
 * - Personalized workout suggestions
 * - Exercise tips and common mistake corrections
 * - Workout plan generation
 * - LIVE posture correction during exercise
 */
class GeminiHelper(
    private val apiKey: String
) {
    companion object {
        private const val TAG = "GeminiHelper"
        private const val MODEL_NAME = "gemini-1.5-flash"  // Fast and efficient
    }
    
    private val model by lazy {
        GenerativeModel(
            modelName = MODEL_NAME,
            apiKey = apiKey,
            generationConfig = generationConfig {
                temperature = 0.7f
                topK = 40
                topP = 0.95f
                maxOutputTokens = 1024
            }
        )
    }
    
    /**
     * REAL-TIME POSTURE ANALYSIS - Called during live detection
     * Analyzes current form and provides specific corrections
     */
    suspend fun analyzePosture(
        exerciseName: String,
        currentScore: Float,
        previousScore: Float? = null,
        landmarks: Map<String, Triple<Float, Float, Float>>? = null  // landmark -> (x, y, z)
    ): PostureFeedback = withContext(Dispatchers.IO) {
        try {
            val scorePercent = (currentScore * 100).toInt()
            val trend = when {
                previousScore == null -> "first reading"
                currentScore > previousScore + 0.05f -> "improving"
                currentScore < previousScore - 0.05f -> "declining"
                else -> "stable"
            }
            
            val prompt = buildString {
                appendLine("You are an expert fitness coach analyzing LIVE exercise form.")
                appendLine("Provide IMMEDIATE, SPECIFIC corrections the person can apply RIGHT NOW.")
                appendLine()
                appendLine("Exercise: $exerciseName")
                appendLine("Current form score: $scorePercent%")
                appendLine("Trend: $trend")
                
                // Add landmark analysis if available
                if (landmarks != null && landmarks.isNotEmpty()) {
                    appendLine()
                    appendLine("Key body positions detected:")
                    landmarks.forEach { (name, pos) ->
                        appendLine("- $name: x=${pos.first.format(2)}, y=${pos.second.format(2)}")
                    }
                }
                
                appendLine()
                appendLine("Based on the score and exercise, provide:")
                appendLine("1. ONE specific body part to adjust (e.g., 'knees', 'back', 'elbows')")
                appendLine("2. ONE clear action to take RIGHT NOW (max 8 words)")
                appendLine("3. Encouragement level: 'good', 'adjust', or 'fix'")
                appendLine()
                appendLine("Response format (JSON):")
                appendLine("""{"bodyPart": "...", "action": "...", "level": "..."}""")
                appendLine()
                appendLine("Examples:")
                appendLine("""{"bodyPart": "knees", "action": "Push knees out over toes", "level": "adjust"}""")
                appendLine("""{"bodyPart": "back", "action": "Keep chest up, spine neutral", "level": "fix"}""")
                appendLine("""{"bodyPart": "form", "action": "Perfect! Maintain this position", "level": "good"}""")
            }
            
            val response = model.generateContent(prompt)
            val text = response.text ?: return@withContext getDefaultPostureFeedback(exerciseName, scorePercent)
            
            // Parse JSON response
            parsePostureFeedback(text, scorePercent)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error analyzing posture", e)
            getDefaultPostureFeedback(exerciseName, (currentScore * 100).toInt())
        }
    }
    
    /**
     * Simplified posture feedback for frequent updates (lower API cost)
     */
    suspend fun getQuickPostureTip(
        exerciseName: String,
        score: Float
    ): String = withContext(Dispatchers.IO) {
        try {
            val scorePercent = (score * 100).toInt()
            
            val prompt = buildString {
                appendLine("Exercise: $exerciseName, Score: $scorePercent%")
                appendLine("Give ONE 5-word max tip to improve form RIGHT NOW.")
                appendLine("Be specific to the exercise. No emojis. Just the tip.")
                
                when (exerciseName.lowercase()) {
                    "squat" -> appendLine("Focus on: depth, knee tracking, back position, or weight distribution")
                    "push-up", "pushup" -> appendLine("Focus on: elbow angle, hip position, depth, or head position")
                    "lunge" -> appendLine("Focus on: knee alignment, torso angle, step length, or balance")
                }
            }
            
            val response = model.generateContent(prompt)
            response.text?.trim()?.take(50) ?: getDefaultQuickTip(exerciseName, scorePercent)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting quick tip", e)
            getDefaultQuickTip(exerciseName, (score * 100).toInt())
        }
    }
    
    private fun parsePostureFeedback(text: String, score: Int): PostureFeedback {
        return try {
            // Extract JSON from response
            val jsonPattern = """\{[^}]+\}""".toRegex()
            val jsonMatch = jsonPattern.find(text)?.value ?: throw Exception("No JSON found")
            
            // Simple parsing without full JSON library
            val bodyPart = """"bodyPart"\s*:\s*"([^"]+)"""".toRegex().find(jsonMatch)?.groupValues?.get(1) ?: "form"
            val action = """"action"\s*:\s*"([^"]+)"""".toRegex().find(jsonMatch)?.groupValues?.get(1) ?: "Keep going!"
            val level = """"level"\s*:\s*"([^"]+)"""".toRegex().find(jsonMatch)?.groupValues?.get(1) ?: "adjust"
            
            PostureFeedback(
                bodyPart = bodyPart,
                action = action,
                level = PostureLevel.fromString(level),
                score = score
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse posture feedback: $text", e)
            getDefaultPostureFeedback("exercise", score)
        }
    }
    
    private fun getDefaultPostureFeedback(exercise: String, score: Int): PostureFeedback {
        return when {
            score >= 85 -> PostureFeedback("form", "Excellent! Keep it up!", PostureLevel.GOOD, score)
            score >= 70 -> when (exercise.lowercase()) {
                "squat" -> PostureFeedback("depth", "Go a bit deeper", PostureLevel.ADJUST, score)
                "push-up", "pushup" -> PostureFeedback("elbows", "Keep elbows at 45°", PostureLevel.ADJUST, score)
                "lunge" -> PostureFeedback("torso", "Stay more upright", PostureLevel.ADJUST, score)
                else -> PostureFeedback("form", "Small adjustments needed", PostureLevel.ADJUST, score)
            }
            score >= 50 -> when (exercise.lowercase()) {
                "squat" -> PostureFeedback("knees", "Push knees out over toes", PostureLevel.FIX, score)
                "push-up", "pushup" -> PostureFeedback("hips", "Don't let hips sag", PostureLevel.FIX, score)
                "lunge" -> PostureFeedback("knee", "Front knee over ankle", PostureLevel.FIX, score)
                else -> PostureFeedback("form", "Check your form", PostureLevel.FIX, score)
            }
            else -> PostureFeedback("form", "Review tutorial, reset position", PostureLevel.FIX, score)
        }
    }
    
    private fun getDefaultQuickTip(exercise: String, score: Int): String {
        return when {
            score >= 85 -> "Perfect form!"
            score >= 70 -> when (exercise.lowercase()) {
                "squat" -> "Push knees out more"
                "push-up", "pushup" -> "Keep body straight"
                "lunge" -> "Drop back knee lower"
                else -> "Minor adjustment needed"
            }
            score >= 50 -> when (exercise.lowercase()) {
                "squat" -> "Chest up, sit back"
                "push-up", "pushup" -> "Elbows 45 degrees"
                "lunge" -> "Step longer, stay upright"
                else -> "Check your alignment"
            }
            else -> "Reset and try again"
        }
    }
    
    private fun Float.format(decimals: Int) = "%.${decimals}f".format(this)
    
    /**
     * Get real-time feedback based on exercise performance
     */
    suspend fun getFormFeedback(
        exerciseName: String,
        score: Float,
        detectedExercise: String? = null
    ): String = withContext(Dispatchers.IO) {
        try {
            val scorePercent = (score * 100).toInt()
            
            val prompt = buildString {
                appendLine("You are a friendly, encouraging fitness coach AI.")
                appendLine()
                appendLine("User just performed: $exerciseName")
                appendLine("Form score: $scorePercent%")
                if (detectedExercise != null && detectedExercise != exerciseName) {
                    appendLine("Note: Detected movement looked like: $detectedExercise")
                }
                appendLine()
                appendLine("Based on this score, provide:")
                appendLine("1. A brief encouraging comment (1 sentence)")
                appendLine("2. One specific tip to improve their form (1-2 sentences)")
                appendLine()
                appendLine("Keep response under 50 words. Be positive and motivating!")
                appendLine("Use emoji sparingly (1-2 max).")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: getDefaultFeedback(scorePercent)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting form feedback", e)
            getDefaultFeedback((score * 100).toInt())
        }
    }
    
    /**
     * Get personalized workout suggestions based on user's exercise history
     */
    suspend fun getWorkoutSuggestions(
        currentExercise: String,
        recentScores: List<Float> = emptyList(),
        completedReps: Int = 0,
        userGoal: String = "general fitness"
    ): String = withContext(Dispatchers.IO) {
        try {
            val avgScore = if (recentScores.isNotEmpty()) {
                (recentScores.average() * 100).toInt()
            } else null
            
            val prompt = buildString {
                appendLine("You are an expert fitness coach AI providing workout suggestions.")
                appendLine()
                appendLine("Current exercise: $currentExercise")
                if (completedReps > 0) {
                    appendLine("Reps completed: $completedReps")
                }
                if (avgScore != null) {
                    appendLine("Average form score: $avgScore%")
                }
                appendLine("User goal: $userGoal")
                appendLine()
                appendLine("Provide a brief workout suggestion including:")
                appendLine("1. How many more reps/sets to do")
                appendLine("2. What exercise to do next (complementary exercise)")
                appendLine("3. Rest time recommendation")
                appendLine()
                appendLine("Keep response under 60 words. Be specific and actionable.")
                appendLine("Format with bullet points or short lines.")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: getDefaultSuggestion(currentExercise)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting workout suggestions", e)
            getDefaultSuggestion(currentExercise)
        }
    }
    
    /**
     * Generate a complete workout plan
     */
    suspend fun generateWorkoutPlan(
        focusArea: String = "full body",  // "upper body", "lower body", "core", "full body"
        duration: Int = 20,  // minutes
        difficulty: String = "beginner",  // "beginner", "intermediate", "advanced"
        availableExercises: List<String> = listOf("Squat", "Push-up", "Lunge")
    ): String = withContext(Dispatchers.IO) {
        try {
            val prompt = buildString {
                appendLine("You are an expert fitness coach creating a workout plan.")
                appendLine()
                appendLine("Create a $duration-minute $difficulty workout focused on: $focusArea")
                appendLine("Available exercises: ${availableExercises.joinToString(", ")}")
                appendLine()
                appendLine("Include:")
                appendLine("- Warm-up (2-3 min)")
                appendLine("- Main workout with sets, reps, and rest times")
                appendLine("- Cool-down stretch suggestions")
                appendLine()
                appendLine("Format clearly with exercise names, sets x reps.")
                appendLine("Keep total response under 150 words.")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: getDefaultWorkoutPlan(focusArea, difficulty)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error generating workout plan", e)
            getDefaultWorkoutPlan(focusArea, difficulty)
        }
    }
    
    /**
     * Get tips for a specific exercise
     */
    suspend fun getExerciseTips(exerciseName: String): String = withContext(Dispatchers.IO) {
        try {
            val prompt = buildString {
                appendLine("You are a fitness expert. Give 3 quick, actionable tips for performing a perfect $exerciseName.")
                appendLine()
                appendLine("Focus on:")
                appendLine("- One form cue")
                appendLine("- One common mistake to avoid")
                appendLine("- One breathing tip")
                appendLine()
                appendLine("Keep each tip to 1 sentence. Use bullet points.")
                appendLine("Total response under 50 words.")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: getDefaultTips(exerciseName)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting exercise tips", e)
            getDefaultTips(exerciseName)
        }
    }
    
    /**
     * Analyze workout session and provide summary
     */
    suspend fun getSessionSummary(
        exercisesPerformed: Map<String, Int>,  // Exercise name -> reps
        averageScores: Map<String, Float>,  // Exercise name -> avg score
        totalDuration: Int  // seconds
    ): String = withContext(Dispatchers.IO) {
        try {
            val prompt = buildString {
                appendLine("You are a supportive fitness coach summarizing a workout session.")
                appendLine()
                appendLine("Workout duration: ${totalDuration / 60} minutes")
                appendLine("Exercises performed:")
                exercisesPerformed.forEach { (exercise, reps) ->
                    val score = averageScores[exercise]?.let { (it * 100).toInt() } ?: "N/A"
                    appendLine("- $exercise: $reps reps (Form score: $score%)")
                }
                appendLine()
                appendLine("Provide:")
                appendLine("1. A congratulatory message (1 sentence)")
                appendLine("2. Highlight their best performance")
                appendLine("3. One area to focus on next time")
                appendLine("4. Motivational closing")
                appendLine()
                appendLine("Keep response under 80 words. Be encouraging! Use 2-3 emoji.")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: "Great workout! Keep pushing yourself! 💪"
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting session summary", e)
            "Great workout! You completed ${exercisesPerformed.values.sum()} total reps! Keep it up! 💪"
        }
    }
    
    /**
     * Chat with AI coach - open-ended questions
     */
    suspend fun chat(userMessage: String): String = withContext(Dispatchers.IO) {
        try {
            val prompt = buildString {
                appendLine("You are a friendly, knowledgeable fitness coach AI assistant.")
                appendLine("You help users with exercise form, workout advice, and motivation.")
                appendLine("Keep responses concise (under 100 words) and actionable.")
                appendLine("Be encouraging and positive.")
                appendLine()
                appendLine("User asks: $userMessage")
            }
            
            val response = model.generateContent(prompt)
            response.text ?: "I'm here to help with your fitness journey! What would you like to know?"
            
        } catch (e: Exception) {
            Log.e(TAG, "Error in chat", e)
            "Sorry, I couldn't process that. Try asking about exercises, form tips, or workout suggestions!"
        }
    }
    
    // ============ Default Fallback Responses ============
    
    private fun getDefaultFeedback(scorePercent: Int): String {
        return when {
            scorePercent >= 90 -> "Excellent form! 🔥 Keep that perfect technique!"
            scorePercent >= 75 -> "Great job! 💪 Focus on controlled movements for even better form."
            scorePercent >= 60 -> "Good effort! Try slowing down and focusing on each phase of the movement."
            scorePercent >= 40 -> "Keep practicing! Focus on the key form cues from the tutorial."
            else -> "Don't give up! Review the tutorial steps and try again. You've got this! 💪"
        }
    }
    
    private fun getDefaultSuggestion(exercise: String): String {
        return when (exercise.lowercase()) {
            "squat" -> "• Complete 3 sets of 12 reps\n• Next: Lunges (3x10 each leg)\n• Rest: 60 seconds between sets"
            "push-up", "pushup" -> "• Complete 3 sets of 10 reps\n• Next: Squats (3x15)\n• Rest: 45 seconds between sets"
            "lunge" -> "• Complete 3 sets of 10 each leg\n• Next: Push-ups (3x10)\n• Rest: 60 seconds between sets"
            else -> "• Complete 3 sets of 12 reps\n• Rest 60 seconds between sets\n• Stay hydrated!"
        }
    }
    
    private fun getDefaultWorkoutPlan(focusArea: String, difficulty: String): String {
        return """
            |🏋️ ${difficulty.uppercase()} ${focusArea.uppercase()} WORKOUT
            |
            |Warm-up (3 min):
            |• Jumping jacks, arm circles, leg swings
            |
            |Main Workout:
            |• Squats: 3 x 12 reps (60s rest)
            |• Push-ups: 3 x 10 reps (45s rest)
            |• Lunges: 3 x 10 each leg (60s rest)
            |
            |Cool-down:
            |• Quad stretch, chest stretch, hip flexor stretch
            |
            |Total time: ~20 minutes 💪
        """.trimMargin()
    }
    
    private fun getDefaultTips(exercise: String): String {
        return when (exercise.lowercase()) {
            "squat" -> "• Keep weight on your heels, chest up\n• Avoid letting knees cave inward\n• Breathe in down, exhale up"
            "push-up", "pushup" -> "• Keep elbows at 45° angle\n• Don't let hips sag\n• Inhale down, exhale pushing up"
            "lunge" -> "• Keep front knee over ankle\n• Don't let torso lean forward\n• Breathe steadily throughout"
            else -> "• Focus on controlled movements\n• Maintain proper alignment\n• Breathe rhythmically"
        }
    }
}

// ============== POSTURE FEEDBACK DATA CLASSES ==============

/**
 * Real-time posture feedback from AI analysis
 */
data class PostureFeedback(
    val bodyPart: String,      // Which body part to focus on (e.g., "knees", "back", "elbows")
    val action: String,        // What to do (e.g., "Push knees out over toes")
    val level: PostureLevel,   // Severity/encouragement level
    val score: Int             // Current score percentage
)

/**
 * Feedback severity levels with colors
 */
enum class PostureLevel(val emoji: String, val colorHex: Long) {
    GOOD("✅", 0xFF10B981),     // Green - great form
    ADJUST("💡", 0xFFF59E0B),   // Yellow/Orange - minor adjustment
    FIX("⚠️", 0xFFEF4444);      // Red - needs correction
    
    companion object {
        fun fromString(s: String): PostureLevel {
            return when (s.lowercase()) {
                "good", "great", "perfect", "excellent" -> GOOD
                "adjust", "tweak", "minor" -> ADJUST
                "fix", "correct", "wrong", "bad" -> FIX
                else -> ADJUST
            }
        }
    }
}