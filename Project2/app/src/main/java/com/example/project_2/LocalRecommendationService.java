package com.example.project_2;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/**
 * Local recommendation service that uses your dataset to provide posture corrections
 * without requiring API calls. Can be used as fallback or primary recommendation system.
 */
public class LocalRecommendationService {
    private static final String TAG = "LocalRecommendationService";
    
    // Recommendation rules based on score ranges and your dataset
    // You can load these from a JSON file in assets folder
    private static final Map<String, String> RECOMMENDATIONS = new HashMap<>();
    
    static {
        // Initialize with your dataset-based recommendations
        // Format: "score_range:issue" -> "recommendation"
        
        // Low scores (0-50) - Critical issues - DETAILED
        RECOMMENDATIONS.put("0-50:general", 
            "Your form needs significant improvement. Here's a detailed breakdown:\n\n" +
            "1. BACK ALIGNMENT: Keep your chest up and maintain a neutral spine throughout the entire movement. " +
            "Imagine a straight line from your head through your spine to your tailbone. Avoid rounding your back at the bottom.\n\n" +
            "2. KNEE POSITION: Your knees should track directly over your toes, not caving inward or pushing too far forward. " +
            "As you lower, push your knees out slightly to maintain proper alignment.\n\n" +
            "3. CORE ENGAGEMENT: Brace your core muscles before you start the movement and maintain this tension throughout. " +
            "This protects your lower back and provides stability.\n\n" +
            "4. MOVEMENT CONTROL: Lower your body slowly (2-3 seconds) and control the ascent. Don't rush - quality over speed. " +
            "Focus on feeling the muscles work throughout the entire range of motion.\n\n" +
            "5. DEPTH: Aim to lower until your thighs are at least parallel to the floor. " +
            "If you can't reach this depth with good form, reduce the range until you can maintain proper alignment.");
        
        RECOMMENDATIONS.put("0-50:back", 
            "CRITICAL: Your back alignment needs immediate attention. Here's a comprehensive fix:\n\n" +
            "SETUP PHASE:\n" +
            "• Stand tall with your chest up and shoulders pulled back and down (not shrugged).\n" +
            "• Engage your core by drawing your belly button toward your spine.\n" +
            "• Maintain a slight arch in your lower back (neutral spine), not rounded.\n" +
            "• Keep your head in a neutral position - look straight ahead, not down.\n\n" +
            "DESCENT PHASE:\n" +
            "• As you lower, keep your chest up and proud throughout the entire movement.\n" +
            "• Your spine should remain in the same neutral position - imagine a straight line from head to tailbone.\n" +
            "• Look straight ahead or slightly up (not down) to help maintain chest position.\n" +
            "• Think 'proud chest' - this mental cue helps prevent forward rounding.\n\n" +
            "BOTTOM POSITION:\n" +
            "• At the bottom, your back should still be straight or slightly arched, never rounded.\n" +
            "• If you're rounding, you've either gone too deep or your core isn't strong enough for that depth.\n" +
            "• Reduce depth if necessary - it's better to do partial squats with good form than deep squats with bad form.\n\n" +
            "ASCENT PHASE:\n" +
            "• Drive through your heels and push your hips forward while maintaining the chest-up position.\n" +
            "• Your back should return to the starting position, not round forward.\n" +
            "• Keep your core braced throughout the entire ascent.\n\n" +
            "COMMON MISTAKES & FIXES:\n" +
            "• Rounding at bottom: Usually caused by going too deep or weak core. Fix: Reduce depth, strengthen core with planks.\n" +
            "• Forward lean: Often from weak glutes or tight hip flexors. Fix: Strengthen glutes, stretch hip flexors.\n" +
            "• Losing position: Usually from fatigue. Fix: Reduce weight or reps, focus on form over quantity.");
        
        RECOMMENDATIONS.put("0-50:knees", 
            "CRITICAL: Knee alignment is crucial for safety and effectiveness. Detailed correction:\n\n" +
            "• PROPER ALIGNMENT: Your knees should track in the same direction as your toes throughout the movement. " +
            "If your toes point slightly outward, your knees should follow that angle.\n\n" +
            "• AVOID KNEE CAVE: If your knees collapse inward (valgus), this puts stress on your knee joints. " +
            "Actively push your knees out as you lower, especially in the bottom half of the movement.\n\n" +
            "• KNEE POSITION: Your knees should not travel too far forward past your toes. " +
            "Focus on sitting back into your hips rather than forward onto your knees.\n\n" +
            "• FOOT POSITION: Ensure your feet are shoulder-width apart with toes pointing slightly outward (10-15 degrees). " +
            "This natural position helps with proper knee tracking.\n\n" +
            "• STRENGTHENING: Weak glutes and hip muscles often cause knee issues. " +
            "Include glute bridges and clamshells in your warm-up to activate these muscles before squatting.");
        
        // Medium scores (50-70) - Moderate issues - DETAILED
        RECOMMENDATIONS.put("50-70:general", 
            "Good effort! You're on the right track. Here are detailed improvements:\n\n" +
            "1. CONSISTENT DEPTH: Each rep should reach the same depth. Aim for your thighs to be parallel to the floor or slightly below. " +
            "Use a mirror or have someone watch to ensure consistency. A box or bench at the right height can serve as a depth marker.\n\n" +
            "2. DESCENT CONTROL: Lower your body slowly and deliberately - aim for 2-3 seconds on the way down. " +
            "This builds strength and ensures proper muscle engagement. Count in your head: 'one-thousand-one, one-thousand-two'.\n\n" +
            "3. HEEL DRIVE: On the ascent, focus on driving through your heels, not your toes. " +
            "You should feel your glutes and hamstrings working. Keep your weight distributed evenly across your entire foot.\n\n" +
            "4. BREATHING: Inhale as you lower, hold your breath briefly at the bottom, and exhale forcefully as you drive up. " +
            "This breathing pattern helps maintain core stability and provides power.\n\n" +
            "5. TEMPO: The ascent should be powerful but controlled - not a bounce or explosion, but a strong, steady drive upward.");
        
        RECOMMENDATIONS.put("50-70:depth", 
            "DEPTH CONSISTENCY - Detailed Guide:\n\n" +
            "• TARGET DEPTH: Your thighs should be parallel to the floor or slightly below (hip crease below knee level). " +
            "This ensures full muscle activation and proper range of motion.\n\n" +
            "• MEASUREMENT: Use a mirror or record yourself to check depth. " +
            "You can also place a box or bench at the correct height and lightly touch it at the bottom of each rep.\n\n" +
            "• FLEXIBILITY: If you can't reach proper depth, you may have tight ankles, hips, or hamstrings. " +
            "Include mobility work: ankle circles, hip circles, and hamstring stretches in your warm-up.\n\n" +
            "• CONSISTENCY: Every single rep should reach the same depth. " +
            "Don't let fatigue cause you to cut depth short - if you can't maintain depth, reduce weight or reps.\n\n" +
            "• PROGRESSION: Start with a depth you can maintain with perfect form, then gradually increase depth as your mobility improves.");
        
        RECOMMENDATIONS.put("50-70:speed", 
            "MOVEMENT TEMPO - Detailed Control Guide:\n\n" +
            "• DESCENT PHASE: Lower your body in 2-3 seconds. This controlled descent builds eccentric strength and ensures proper muscle engagement. " +
            "Think 'slow and controlled' - you should feel your muscles working throughout.\n\n" +
            "• BOTTOM POSITION: Pause briefly (0.5-1 second) at the bottom without relaxing. " +
            "This eliminates momentum and ensures you're using muscle strength, not bouncing.\n\n" +
            "• ASCENT PHASE: Drive up powerfully but controlled - not an explosion, but a strong, steady push. " +
            "The ascent should take 1-2 seconds. Focus on driving through your heels.\n\n" +
            "• AVOID: Don't rush the movement or use momentum. Fast, uncontrolled squats reduce muscle engagement and increase injury risk.\n\n" +
            "• BENEFITS: Controlled tempo increases time under tension, leading to better strength gains and muscle development.");
        
        // Medium-high scores (70-85) - Minor adjustments - DETAILED
        RECOMMENDATIONS.put("70-85:general", 
            "You're doing well! Here are detailed refinements to reach excellence:\n\n" +
            "1. FULL RANGE OF MOTION: Ensure you're achieving complete depth on every rep. " +
            "Your hip crease should be at or below your knee level. Full range of motion maximizes muscle activation and strength gains.\n\n" +
            "2. CONSTANT TENSION: Maintain muscle tension throughout the entire movement - from the top position, through the descent, " +
            "at the bottom, and all the way back up. Never relax or 'rest' at any point in the movement.\n\n" +
            "3. CORE BRACING: Keep your core engaged and braced throughout. " +
            "Think of tightening your abs as if preparing for a punch - this provides stability and protects your spine.\n\n" +
            "4. BREATHING PATTERN: Perfect your breathing: Inhale deeply before descending, hold briefly at the bottom, " +
            "and exhale forcefully as you drive up. This creates intra-abdominal pressure for stability.\n\n" +
            "5. MIND-MUSCLE CONNECTION: Focus on feeling the target muscles (glutes, quads, hamstrings) working. " +
            "Visualize the muscles contracting and extending throughout the movement.");
        
        RECOMMENDATIONS.put("70-85:form", 
            "FORM CONSISTENCY - Detailed Excellence Guide:\n\n" +
            "• REP-TO-REP CONSISTENCY: Every single repetition should look identical to the first one. " +
            "Film yourself or use a mirror to ensure your form doesn't break down as you fatigue.\n\n" +
            "• KEY CHECKPOINTS: At each phase, check: (1) Top: Chest up, core engaged, (2) Descent: Controlled, knees tracking, " +
            "(3) Bottom: Proper depth, back straight, (4) Ascent: Heel drive, chest up, controlled speed.\n\n" +
            "• FATIGUE MANAGEMENT: If your form starts to break down, stop the set. " +
            "It's better to do fewer perfect reps than more reps with compromised form.\n\n" +
            "• PROGRESSIVE OVERLOAD: Once you can maintain perfect form for all reps, gradually increase weight or reps. " +
            "Form quality should never be sacrificed for quantity.\n\n" +
            "• VIDEO ANALYSIS: Record yourself periodically to identify any subtle form breakdowns you might not feel.");
        
        // High scores (85-100) - Excellent - DETAILED
        RECOMMENDATIONS.put("85-100:general", 
            "EXCELLENT FORM! You're demonstrating high-quality technique. Here's how to maintain and improve:\n\n" +
            "• MAINTAIN QUALITY: Keep this same form quality throughout your entire set, even as you fatigue. " +
            "The last rep should look as good as the first rep.\n\n" +
            "• PROGRESSION OPTIONS: With this solid foundation, you can safely: " +
            "(1) Increase weight gradually, (2) Add more reps, (3) Try advanced variations like pause squats or tempo squats.\n\n" +
            "• CONTINUOUS IMPROVEMENT: Even with excellent form, focus on: " +
            "Maintaining perfect breathing, maximizing mind-muscle connection, and ensuring every rep is identical.\n\n" +
            "• ADVANCED TECHNIQUES: Consider incorporating: Pause squats (2-second pause at bottom), " +
            "Tempo squats (3-1-3 tempo), or Single-leg variations to further challenge stability.\n\n" +
            "Keep up the outstanding work! Your attention to form is paying off.");
    }
    
    /**
     * Load recommendations from a JSON file in assets folder.
     * Format: {"score_range": "0-50", "issue": "back", "recommendation": "..."}
     */
    public static void loadFromAssets(Context context, String filename) {
        try {
            InputStream is = context.getAssets().open(filename);
            BufferedReader reader = new BufferedReader(new InputStreamReader(is));
            StringBuilder json = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                json.append(line);
            }
            reader.close();
            
            // Parse JSON and populate RECOMMENDATIONS map
            // You can use Gson or JSONObject here
            // For now, we'll use the static map above
            
        } catch (IOException e) {
            Log.e(TAG, "Error loading recommendations from assets", e);
        }
    }
    
    /**
     * Get recommendation based on score and detected issue.
     * Uses your dataset-based rules without API calls.
     */
    public static String getRecommendation(float score, String issue) {
        String scoreRange = getScoreRange(score);
        String key = scoreRange + ":" + (issue != null ? issue.toLowerCase() : "general");
        
        // Try specific issue first
        String recommendation = RECOMMENDATIONS.get(key);
        
        // Fallback to general recommendation for score range
        if (recommendation == null) {
            recommendation = RECOMMENDATIONS.get(scoreRange + ":general");
        }
        
        // Final fallback - Detailed
        if (recommendation == null) {
            recommendation = "Keep practicing! Here are the fundamentals to focus on:\n\n" +
                "1. Maintain a neutral spine throughout - chest up, core engaged.\n" +
                "2. Keep knees tracking over toes - push knees out slightly as you lower.\n" +
                "3. Control the movement - 2-3 seconds down, powerful but controlled ascent.\n" +
                "4. Achieve proper depth - thighs parallel to floor or slightly below.\n" +
                "5. Drive through your heels - feel your glutes and hamstrings working.\n\n" +
                "Focus on one aspect at a time and gradually improve your overall form.";
        }
        
        Log.d(TAG, "Local recommendation for score " + score + ": " + recommendation);
        return recommendation;
    }
    
    /**
     * Get recommendation based on score only (no specific issue).
     */
    public static String getRecommendation(float score) {
        return getRecommendation(score, "general");
    }
    
    private static String getScoreRange(float score) {
        if (score < 50) {
            return "0-50";
        } else if (score < 70) {
            return "50-70";
        } else if (score < 85) {
            return "70-85";
        } else {
            return "85-100";
        }
    }
    
    /**
     * Add custom recommendation from your dataset.
     */
    public static void addRecommendation(String scoreRange, String issue, String recommendation) {
        String key = scoreRange + ":" + issue.toLowerCase();
        RECOMMENDATIONS.put(key, recommendation);
        Log.d(TAG, "Added custom recommendation: " + key);
    }
}

