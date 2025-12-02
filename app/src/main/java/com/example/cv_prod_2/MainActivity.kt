package com.example.cv_prod_2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.cv_prod_2.ai.GeminiHelper
import com.example.cv_prod_2.ai.PostureFeedback
import com.example.cv_prod_2.ai.PostureLevel
import com.example.cv_prod_2.ml.ExerciseClassifier
import com.example.cv_prod_2.ui.theme.GymBuddyTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

// ============== GEMINI API KEY ==============
// ⚠️ IMPORTANT: Replace with your actual Gemini API key from Google AI Studio
// Get your key at: https://makersuite.google.com/app/apikey
private const val GEMINI_API_KEY = "AIzaSyAFTQ8d_IYwg149bfQNRtsIhBDVxwbJJJI"

// ============== API CALL LIMITS ==============
// Configure these to control API usage and costs

object GeminiConfig {
    // Time between API calls (in milliseconds)
    // Higher = fewer calls, lower costs
    // Recommended: 5000-10000ms (5-10 seconds)
    const val MIN_INTERVAL_MS = 20000L  // 5 seconds between calls
    
    // Maximum calls per session (0 = unlimited)
    // After this limit, only fallback responses are used
    const val MAX_CALLS_PER_SESSION = 10
    
    // Only call API if score changed by this much (0.0 to 1.0)
    // e.g., 0.10 = only call if score changed by 10%+
    const val MIN_SCORE_CHANGE = 0.10f
    
    // Auto-coaching mode: true = automatic calls, false = manual only (tap button)
    const val AUTO_COACHING_ENABLED = false
    
    // Only call when score is below this threshold (to save calls on good form)
    // e.g., 0.85 = only get AI help when score < 85%
    const val COACHING_THRESHOLD = 0.85f
}

// ============== EXERCISE DATA MODEL ==============

/**
 * Exercise configuration with model file and tutorial content
 */
data class Exercise(
    val id: String,
    val name: String,
    val emoji: String,
    val color: Color,
    val modelFile: String,           // TFLite model file in assets
    val description: String,
    val difficulty: String,          // Beginner, Intermediate, Advanced
    val muscleGroups: List<String>,
    val tutorialSteps: List<TutorialStep>,
    val tutorialVideoUrl: String?,   // YouTube or video URL
    val commonMistakes: List<String>,
    val tips: List<String>
)

data class TutorialStep(
    val stepNumber: Int,
    val title: String,
    val description: String,
    val imageUrl: String             // Image URL for this step
)

// Pre-defined exercises with their models - Comprehensive tutorials based on expert sources
// ⚠️ UPDATE modelFile values to match your actual .tflite files in app/src/main/assets/
val EXERCISES = listOf(
    Exercise(
        id = "squat",
        name = "Squat",
        emoji = "🏋️",
        color = Color(0xFF6366F1),
        modelFile = "squat_model.tflite",  // ← UPDATE to your actual model filename
        description = "The squat is the king of all exercises - a fundamental compound movement that builds total lower body strength. It targets your quadriceps, hamstrings, glutes, and core simultaneously while improving mobility, balance, and functional fitness. Master this movement pattern and you'll build a foundation for athletic performance and everyday life.",
        difficulty = "Beginner to Advanced",
        muscleGroups = listOf("Quadriceps", "Glutes", "Hamstrings", "Core", "Erector Spinae", "Hip Adductors", "Calves"),
        tutorialSteps = listOf(
            TutorialStep(
                1, "Stance & Foot Position",
                "Stand with heels shoulder-width apart, toes pointed outward 15-30°. Create a 'tripod foot' - distribute weight evenly across heel, big toe, and pinky toe. Keep your whole foot flat on the floor throughout. This stance creates space for your hips and protects your knees.",
                "https://images.unsplash.com/photo-1534438327276-14e5300c3a48?w=400"
            ),
            TutorialStep(
                2, "Setup & Bracing",
                "Stand tall with chest proud and shoulders back. Take a deep breath into your belly (not chest) to create intra-abdominal pressure. Brace your core like you're about to be punched - this protects your spine. Keep your head neutral, eyes looking forward at a fixed point.",
                "https://images.unsplash.com/photo-1517836357463-d25dfeac3438?w=400"
            ),
            TutorialStep(
                3, "The Descent",
                "Initiate by bending hips AND knees simultaneously - think 'sitting back into a chair'. Push your knees OUT in the direction of your toes (not forward). Keep weight on midfoot-to-heel. Your shins will naturally move forward - that's okay. Descend in a controlled 2-3 seconds.",
                "https://images.unsplash.com/photo-1574680096145-d05b474e2155?w=400"
            ),
            TutorialStep(
                4, "Bottom Position (The Hole)",
                "Lower until your hip crease drops BELOW the top of your knees - thighs should be at least parallel to the floor. Knees track over your 2nd-3rd toes. Maintain a neutral spine - no rounding of lower back ('butt wink'). Keep tension throughout - don't relax at the bottom!",
                "https://images.unsplash.com/photo-1567598508481-65985588e295?w=400"
            ),
            TutorialStep(
                5, "The Ascent",
                "Push the floor AWAY through your whole foot. Drive hips and chest up together - don't let hips rise faster than shoulders (this causes 'good morning squat'). Think 'chest up' and 'leg drive'. Squeeze glutes hard at the top. Fully extend hips and knees without hyperextending. Exhale after passing the sticking point.",
                "https://images.unsplash.com/photo-1581009146145-b5ef050c149a?w=400"
            )
        ),
        tutorialVideoUrl = "https://www.youtube.com/watch?v=ultWZbUMPL8",
        commonMistakes = listOf(
            "Knee Valgus (Caving In) - Knees collapse inward instead of tracking over toes. Fix: Consciously push knees OUT, strengthen glutes with banded squats",
            "Butt Wink - Lower back rounds at the bottom. Fix: Only go as deep as you can maintain neutral spine, work on hip mobility",
            "Heels Rising - Weight shifts to toes. Fix: Sit BACK more, try plates under heels or squat shoes, improve ankle mobility",
            "Good Morning Squat - Hips shoot up first, torso becomes horizontal. Fix: 'Chest up' cue, strengthen quads, lead with chest not hips",
            "Half Reps - Not breaking parallel. Fix: Lower the weight, use box squats to learn depth, check ego at the door",
            "Forward Lean - Excessive torso tilt forward. Fix: Strengthen core, improve ankle dorsiflexion, try front squats",
            "Narrow Stance - Feet too close together blocking hip depth. Fix: Widen to shoulder-width, turn toes out 15-30°"
        ),
        tips = listOf(
            "Film yourself from the side AND back to check form - you can't feel what you can't see",
            "Warm up with goblet squats to groove the pattern before loading heavy",
            "Use the Valsalva maneuver (breath hold + brace) for heavy sets to protect your spine",
            "If ankle mobility is limited, elevate heels with small plates or invest in squat shoes",
            "Practice pause squats (2-3 sec hold at bottom) to build strength out of the hole",
            "Keep the bar (or your center of gravity) over midfoot throughout the entire movement",
            "Squeeze glutes at lockout - full hip extension is where the money is",
            "Don't go 'ass-to-grass' if it causes butt wink - parallel is deep enough for most people"
        )
    ),
    Exercise(
        id = "pushup",
        name = "Push-up",
        emoji = "💪",
        color = Color(0xFFEF4444),
        modelFile = "pushup_model.tflite",  // ← UPDATE to your actual model filename
        description = "The push-up is the ultimate bodyweight upper body exercise. It builds pushing strength in your chest, shoulders, and triceps while demanding serious core stability. Perfect form separates those who build muscle from those who get injured. Master the basics before chasing high rep counts.",
        difficulty = "Beginner to Advanced",
        muscleGroups = listOf("Pectorals (Chest)", "Anterior Deltoids", "Triceps", "Core", "Serratus Anterior", "Rhomboids"),
        tutorialSteps = listOf(
            TutorialStep(
                1, "Hand Placement",
                "Place hands just outside shoulder-width, directly below your chest (not near your face or stomach). Fingers spread wide, pointing forward or slightly outward. 'Screw' your hands into the ground by creating external rotation torque - imagine twisting them outward without actually moving them. This protects your shoulders.",
                "https://images.unsplash.com/photo-1598971639058-a254fa1e0ab8?w=400"
            ),
            TutorialStep(
                2, "Body Position (Plank)",
                "Create a rigid plank - straight line from head to heels. Squeeze your glutes and brace your abs like you're about to be punched. Tuck your pelvis slightly to prevent lower back sag. Protract your shoulder blades (push them apart). Look at a spot 6 inches ahead of your fingers, keeping neck neutral.",
                "https://images.unsplash.com/photo-1571019614242-c5c5dee9f50b?w=400"
            ),
            TutorialStep(
                3, "The Descent",
                "Lower your ENTIRE body as one unit - hips and shoulders move together. Keep elbows at 45° angle from your torso (arrow shape ↘, NOT T-shape). This is crucial for shoulder health. Lower in a controlled manner (2 seconds down). Don't let your head crane forward.",
                "https://images.unsplash.com/photo-1616803689943-5601631c7fec?w=400"
            ),
            TutorialStep(
                4, "Bottom Position",
                "Lower until your chest is 1-2 inches from the floor or lightly touches. Elbows should be stacked over wrists. Maintain full body tension - don't sag or pike. You should feel a stretch across your chest. Brief pause here builds strength and ensures full range of motion.",
                "https://images.unsplash.com/photo-1599058917765-a780eda07a3e?w=400"
            ),
            TutorialStep(
                5, "The Push",
                "Push the ground AWAY explosively - think of pushing your body away from the floor, not lifting up. Keep your body rigid as one unit. At the top, fully extend arms (don't lock aggressively) and protract shoulder blades. Squeeze your chest at the top for full contraction. Exhale forcefully on the push.",
                "https://images.unsplash.com/photo-1598971639058-a254fa1e0ab8?w=400"
            )
        ),
        tutorialVideoUrl = "https://www.youtube.com/watch?v=IODxDxX7oi4",
        commonMistakes = listOf(
            "Sagging Hips (Banana Back) - Lower back arches, hips drop. Fix: Squeeze glutes, brace core harder, think 'plank'",
            "Piking Hips - Butt sticks up in the air. Fix: Tuck pelvis, create straight line head to heels",
            "Flared Elbows (T-Shape) - Elbows at 90° from body. Fix: Tuck to 45° angle, use 'arrow not T' cue. This prevents shoulder impingement",
            "Half Reps - Not touching chest to floor. Fix: Full range of motion, touch chest each rep, lower the progression if needed",
            "Head Crane - Reaching chin to floor while body stays high. Fix: Entire body moves as one unit, look at floor ahead",
            "Shrugged Shoulders - Shoulders creep toward ears. Fix: Actively pull shoulders DOWN using lats, keep them 'packed'",
            "Hands Rotated Inward - Increases shoulder impingement risk. Fix: Keep hands neutral or slightly outward, 'screw into ground'"
        ),
        tips = listOf(
            "Can't do full push-ups? Start with incline (hands on bench) or knee push-ups - no shame in progressions!",
            "Quality over quantity - 10 perfect reps beat 30 sloppy ones every time",
            "Breathe in on the way down, exhale forcefully as you push up",
            "Keep glutes squeezed the ENTIRE time for core stability",
            "Film yourself from the side to check body alignment and depth",
            "Try dead-stop push-ups (chest touches floor, hands lift briefly) to build bottom strength",
            "For more chest focus, move hands slightly back; for more triceps, bring them closer together",
            "If wrists hurt, try push-up handles or make fists on a mat"
        )
    ),
    Exercise(
        id = "lunge",
        name = "Lunge",
        emoji = "🦵",
        color = Color(0xFF10B981),
        modelFile = "lunge_model.tflite",  // ← UPDATE to your actual model filename
        description = "The lunge is a unilateral powerhouse that builds single-leg strength, improves balance, and fixes muscle imbalances between legs. It targets your glutes, quads, and hamstrings while challenging core stability and hip mobility. Essential for athletic performance and injury prevention.",
        difficulty = "Beginner to Intermediate",
        muscleGroups = listOf("Gluteus Maximus", "Quadriceps", "Hamstrings", "Hip Stabilizers", "Core (Obliques)", "Calves", "Adductors"),
        tutorialSteps = listOf(
            TutorialStep(
                1, "Starting Position",
                "Stand tall with feet hip-width apart. Engage your core, pull shoulders back and down, chest proud. Keep your pelvis neutral - not tilted forward or backward. Fix your gaze on a point straight ahead for balance. Arms can be on hips, by sides, or holding weights.",
                "https://images.unsplash.com/photo-1434682881908-b43d0467b798?w=400"
            ),
            TutorialStep(
                2, "The Step",
                "Take a controlled, exaggerated step forward (2-3 feet) - longer than a normal walking step. Land heel first, then forefoot. CRITICAL: Keep feet hip-width apart like train tracks, NOT on a tightrope. Your feet should never be in a straight line - this destroys balance.",
                "https://images.unsplash.com/photo-1609899537878-88d5ba429bdb?w=400"
            ),
            TutorialStep(
                3, "The Descent",
                "Lower your body by bending BOTH knees simultaneously. Drop your back knee straight DOWN toward the floor - don't push forward. Front shin stays relatively vertical. Lower until back knee is 1-2 inches from ground (don't slam it!). Both knees should be at approximately 90°.",
                "https://images.unsplash.com/photo-1518611012118-696072aa579a?w=400"
            ),
            TutorialStep(
                4, "Bottom Position Check",
                "Front knee should be directly above ankle (not past toes). Back knee hovers just above floor. Torso stays upright - no forward lean. Weight distributed 80% on front foot (heel/midfoot) and 20% on back toes. Feel the stretch in your back leg's hip flexor. Keep hips SQUARE - facing forward.",
                "https://images.unsplash.com/photo-1594737625785-a6cbdabd333c?w=400"
            ),
            TutorialStep(
                5, "The Drive Back",
                "Push through your front foot's HEEL and midfoot to drive back up. Front leg does most of the work. Squeeze the glute of your front leg hard. Push back to starting position in one powerful movement - don't take baby steps. Fully extend both legs at the top, then alternate or repeat.",
                "https://images.unsplash.com/photo-1434682881908-b43d0467b798?w=400"
            )
        ),
        tutorialVideoUrl = "https://www.youtube.com/watch?v=QOVaHwm-Q6U",
        commonMistakes = listOf(
            "Knee Past Toes - Front knee shoots way forward. Fix: Take a LONGER step, focus on dropping DOWN not forward",
            "Tightrope Stance - Feet in a line destroying balance. Fix: Keep feet hip-width apart like train tracks",
            "Forward Lean - Torso tilting forward toward front thigh. Fix: Stay upright, core tight, think 'elevator going down'",
            "Knee Slam - Back knee crashing hard into floor. Fix: Control the descent, hover 1-2 inches above ground",
            "Short Steps - Not stepping far enough for proper 90° angles. Fix: Exaggerate the step length (2-3 feet)",
            "Wobbly Balance - Unstable throughout movement. Fix: Widen stance, strengthen core, slow down the movement",
            "Hips Not Square - Pelvis rotates or drops to one side. Fix: Keep both hip bones pointing forward, engage core"
        ),
        tips = listOf(
            "Start with stationary lunges (split squat) before progressing to stepping lunges",
            "If balance is challenging, practice near a wall or chair for support",
            "Think 'elevator going down' - drop straight DOWN, not forward like an escalator",
            "Keep front heel planted - if it rises, you're leaning forward too much",
            "For knee pain, try REVERSE lunges (step backward) - they're more knee-friendly",
            "Squeeze the glute of your front leg at the top of each rep for full hip extension",
            "Film yourself from the side to check torso angle and knee alignment",
            "Move slowly and deliberately - rushing leads to injury and poor muscle activation",
            "Longer strides emphasize glutes, shorter strides emphasize quads"
        )
    )
)

// ============== MAIN ACTIVITY ==============

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GymBuddyTheme {
                PostureDetectionApp()
            }
        }
    }
}

// ============== NAVIGATION ==============

enum class AppDestinations(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home),
    DETECT("Detect", Icons.Filled.CameraAlt, Icons.Outlined.CameraAlt),
    HISTORY("History", Icons.Filled.History, Icons.Outlined.History),
    PROFILE("Profile", Icons.Filled.Person, Icons.Outlined.Person),
}

// ============== MAIN APP ==============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostureDetectionApp() {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }

    // Track selected exercise for tutorial -> detection flow
    var selectedExercise by remember { mutableStateOf<Exercise?>(null) }
    var showTutorial by remember { mutableStateOf(false) }

    // Handle back from tutorial
    if (showTutorial && selectedExercise != null) {
        ExerciseTutorialScreen(
            exercise = selectedExercise!!,
            onBack = { 
                showTutorial = false
                selectedExercise = null
            },
            onStartDetection = {
                showTutorial = false
                currentDestination = AppDestinations.DETECT
            }
        )
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
            AppDestinations.entries.forEach { destination ->
                        NavigationBarItem(
                    icon = {
                        Icon(
                            if (destination == currentDestination) destination.selectedIcon
                            else destination.unselectedIcon,
                            contentDescription = destination.label
                        )
                    },
                    label = { Text(destination.label) },
                    selected = destination == currentDestination,
                            onClick = { 
                                currentDestination = destination
                                // Clear selected exercise when navigating away
                                if (destination != AppDestinations.DETECT) {
                                    selectedExercise = null
                                }
                            }
                )
                    }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
        AnimatedContent(
            targetState = currentDestination,
            transitionSpec = {
                fadeIn() + slideInHorizontally() togetherWith fadeOut() + slideOutHorizontally()
            },
            label = "screen_transition"
        ) { destination ->
            when (destination) {
                AppDestinations.HOME -> HomeScreen(
                            onExerciseSelected = { exercise ->
                                selectedExercise = exercise
                                showTutorial = true
                            },
                            onNavigateToDetect = { 
                                selectedExercise = null
                                currentDestination = AppDestinations.DETECT 
                            }
                )
                        AppDestinations.DETECT -> DetectionScreen(
                            selectedExercise = selectedExercise,
                            onExerciseChange = { exercise -> selectedExercise = exercise }
                        )
                AppDestinations.HISTORY -> HistoryScreen()
                AppDestinations.PROFILE -> ProfileScreen()
            }
        }
    }
}
    }
}

// ============== HOME SCREEN ==============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onExerciseSelected: (Exercise) -> Unit = {},
    onNavigateToDetect: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Welcome back 👋",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Let's train!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { }) {
                        Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Hero Card
            item {
                PostureHeroCard(onStartDetection = onNavigateToDetect)
            }

            // Choose Your Exercise - Main Section
            item {
                Text(
                    "Choose Your Exercise",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Select an exercise to learn proper form",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Exercise Cards - Large clickable cards
            items(EXERCISES) { exercise ->
                ExerciseSelectionCard(
                    exercise = exercise,
                    onClick = { onExerciseSelected(exercise) }
                )
            }

            // Quick Actions
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Quick Actions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                QuickActionsRow(onNavigateToDetect = onNavigateToDetect)
            }

            // Tips Card
            item {
                TipsCard()
            }
        }
    }
}

@Composable
fun ExerciseSelectionCard(
    exercise: Exercise,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = exercise.color.copy(alpha = 0.08f)
        ),
        border = BorderStroke(1.dp, exercise.color.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Emoji Icon
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(exercise.color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    exercise.emoji,
                    fontSize = 32.sp
                )
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            // Exercise Info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = exercise.color
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    exercise.muscleGroups.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                // Difficulty Badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = exercise.color.copy(alpha = 0.15f)
                ) {
                    Text(
                        exercise.difficulty,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = exercise.color
                    )
            }
            }
            
            // Arrow
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = "Select",
                tint = exercise.color,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun PostureHeroCard(onStartDetection: () -> Unit = {}) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary
                        )
                    )
                )
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "AI Posture Detection",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Analyze your exercise form in real-time using AI",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onStartDetection,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Quick Start")
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Visibility,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionsRow(onNavigateToDetect: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        QuickActionCard(
            icon = Icons.Filled.Videocam,
            title = "Live\nCamera",
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
            onClick = onNavigateToDetect
        )
        QuickActionCard(
            icon = Icons.Filled.PhotoCamera,
            title = "Take\nPhoto",
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
            onClick = onNavigateToDetect
        )
        QuickActionCard(
            icon = Icons.Filled.VideoFile,
            title = "Upload\nVideo",
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.weight(1f),
            onClick = onNavigateToDetect
        )
    }
}

@Composable
fun QuickActionCard(
    icon: ImageVector,
    title: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    Card(
        modifier = modifier
            .aspectRatio(1f)
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.12f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = color,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
fun TipsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
            Icon(
                Icons.Filled.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
        Text(
                    "Pro Tip",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    "Position your phone 6-8 feet away at chest height for best pose detection results.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
        }
    }
}
}

// ============== EXERCISE TUTORIAL SCREEN ==============

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ExerciseTutorialScreen(
    exercise: Exercise,
    onBack: () -> Unit,
    onStartDetection: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { exercise.tutorialSteps.size })
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(exercise.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = exercise.color.copy(alpha = 0.1f)
                )
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shadowElevation = 8.dp
            ) {
                Button(
                    onClick = onStartDetection,
        modifier = Modifier
            .fillMaxWidth()
                        .padding(16.dp)
                        .height(56.dp),
        shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = exercise.color
                    )
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                Text(
                        "Let's Try! 💪",
                    style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
                modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with emoji and description
            item {
                ExerciseHeader(exercise)
            }
            
            // Tutorial Steps Carousel
            item {
                Text(
                    "How to Perform",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))
                
                TutorialStepsCarousel(
                    steps = exercise.tutorialSteps,
                    pagerState = pagerState,
                    accentColor = exercise.color
                )
            }
            
            // Video Tutorial Link
            exercise.tutorialVideoUrl?.let { videoUrl ->
                item {
                    VideoTutorialCard(
                        videoUrl = videoUrl,
                        exerciseName = exercise.name,
                        color = exercise.color
                    )
                }
            }
            
            // Common Mistakes
            item {
                CommonMistakesSection(
                    mistakes = exercise.commonMistakes,
                    color = exercise.color
                )
            }
            
            // Tips
            item {
                TipsSection(
                    tips = exercise.tips,
                    color = exercise.color
                )
            }
            
            // Spacer for bottom bar
            item {
                Spacer(modifier = Modifier.height(60.dp))
            }
        }
    }
}

@Composable
fun ExerciseHeader(exercise: Exercise) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = exercise.color.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
                Text(
                    exercise.emoji,
                    fontSize = 48.sp
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                Text(
                        exercise.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = exercise.color
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = exercise.color.copy(alpha = 0.2f)
            ) {
                Text(
                                exercise.difficulty,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = exercise.color
                )
            }
        }
    }
            }

            Spacer(modifier = Modifier.height(16.dp))

                Text(
                exercise.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Muscle groups
                    Text(
                "Target Muscles",
                style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                )
            Spacer(modifier = Modifier.height(8.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                exercise.muscleGroups.forEach { muscle ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = exercise.color.copy(alpha = 0.15f)
                    ) {
                        Text(
                            muscle,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = exercise.color,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TutorialStepsCarousel(
    steps: List<TutorialStep>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    accentColor: Color
) {
    Column {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            TutorialStepCard(
                step = steps[page],
                accentColor = accentColor
            )
                }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        // Page indicators
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(steps.size) { index ->
            Box(
                modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(if (pagerState.currentPage == index) 24.dp else 8.dp, 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                    .background(
                            if (pagerState.currentPage == index) accentColor
                            else accentColor.copy(alpha = 0.3f)
                        )
                )
            }
        }
    }
}

@Composable
fun TutorialStepCard(
    step: TutorialStep,
    accentColor: Color
) {
    Card(
                            modifier = Modifier
                                .fillMaxWidth()
            .padding(horizontal = 4.dp),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column {
            // Image
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(step.imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = step.title,
                            modifier = Modifier
                                .fillMaxWidth()
                    .height(200.dp)
                    .background(accentColor.copy(alpha = 0.1f)),
                contentScale = ContentScale.Crop
            )
            
            // Content
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Step number badge
                    Surface(
                        shape = CircleShape,
                        color = accentColor
            ) {
                Text(
                            "${step.stepNumber}",
                            modifier = Modifier.padding(8.dp),
                            style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        step.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    step.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun VideoTutorialCard(
    videoUrl: String,
    exerciseName: String,
    color: Color
) {
    val context = LocalContext.current
    
    Card(
            modifier = Modifier
            .fillMaxWidth()
            .clickable {
                // Open YouTube link
                try {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        Uri.parse(videoUrl)
                    )
                    context.startActivity(intent)
                    } catch (e: Exception) {
                    Toast.makeText(context, "Could not open video", Toast.LENGTH_SHORT).show()
                }
            },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
            containerColor = Color(0xFFFF0000).copy(alpha = 0.1f)
                )
            ) {
    Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFF0000)),
                contentAlignment = Alignment.Center
    ) {
        Icon(
                    Icons.Filled.PlayArrow,
            contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
        )
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
        Text(
                    "Watch Video Tutorial",
                    style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                )
                Text(
                    "Learn $exerciseName on YouTube",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
            }
            
            Icon(
                Icons.Filled.OpenInNew,
                contentDescription = null,
                tint = Color(0xFFFF0000)
            )
        }
    }
}

@Composable
fun CommonMistakesSection(
    mistakes: List<String>,
    color: Color
) {
    Column {
        Text(
            "⚠️ Common Mistakes",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        
    Card(
        modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
                containerColor = Color(0xFFEF4444).copy(alpha = 0.08f)
        )
    ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                mistakes.forEach { mistake ->
                    Row(
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                Text(
                            mistake,
                            style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
    }
}

@Composable
fun TipsSection(
    tips: List<String>,
    color: Color
) {
    Column {
                Text(
            "💡 Pro Tips",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF10B981).copy(alpha = 0.08f)
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                tips.forEach { tip ->
                    Row(
                        verticalAlignment = Alignment.Top
            ) {
                Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            tip,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

// ============== DETECTION SCREEN ==============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetectionScreen(
    selectedExercise: Exercise? = null,
    onExerciseChange: (Exercise?) -> Unit = {}
) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(false) }
    var currentExercise by remember(selectedExercise) { mutableStateOf(selectedExercise) }
    var showExerciseSelector by remember { mutableStateOf(false) }

    // Permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Exercise selector bottom sheet
    if (showExerciseSelector) {
        ExerciseSelectorSheet(
            exercises = EXERCISES,
            currentExercise = currentExercise,
            onExerciseSelected = { exercise ->
                currentExercise = exercise
                onExerciseChange(exercise)
                showExerciseSelector = false
            },
            onDismiss = { showExerciseSelector = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                    Text(
                            if (currentExercise != null) currentExercise!!.name else "All Exercises",
                            style = MaterialTheme.typography.titleMedium
                        )
                    Text(
                            if (currentExercise != null) "AI Detection Active" else "General Detection",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    // Exercise selector button
                    FilledTonalButton(
                        onClick = { showExerciseSelector = true }
                    ) {
                        Text(currentExercise?.emoji ?: "🏋️")
                        Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                            Icons.Filled.ArrowDropDown,
                            contentDescription = "Change exercise"
                        )
                    }
                }
            )
        }
    ) { padding ->
                    if (hasPermission) {
            Box(
                            modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Camera feed with exercise-specific model
                ExerciseCameraView(
                    exercise = currentExercise,
                    modifier = Modifier.fillMaxSize()
                    )
                
                // Current exercise indicator overlay
                currentExercise?.let { exercise ->
                    ExerciseIndicatorOverlay(
                        exercise = exercise,
                        modifier = Modifier.align(Alignment.TopCenter)
                        )
                }
            }
                    } else {
            // Permission request UI
                    Box(
                            modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                        contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                        Icons.Filled.CameraAlt,
                            contentDescription = null,
                        modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "Camera Permission Required",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                    ) {
                        Text("Grant Permission")
                }
            }
        }
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseSelectorSheet(
    exercises: List<Exercise>,
    currentExercise: Exercise?,
    onExerciseSelected: (Exercise?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss
        ) {
            Column(
            modifier = Modifier
                    .fillMaxWidth()
                .padding(16.dp)
        ) {
                Text(
                "Select Exercise",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            
            // "All Exercises" option
            ExerciseSelectorItem(
                emoji = "🏋️",
                name = "All Exercises",
                subtitle = "General detection for any exercise",
                isSelected = currentExercise == null,
                color = MaterialTheme.colorScheme.primary,
                onClick = { onExerciseSelected(null) }
            )
            
                Spacer(modifier = Modifier.height(8.dp))
            
            exercises.forEach { exercise ->
                ExerciseSelectorItem(
                    emoji = exercise.emoji,
                    name = exercise.name,
                    subtitle = exercise.muscleGroups.joinToString(", "),
                    isSelected = currentExercise?.id == exercise.id,
                    color = exercise.color,
                    onClick = { onExerciseSelected(exercise) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun ExerciseSelectorItem(
    emoji: String,
    name: String,
    subtitle: String,
    isSelected: Boolean,
    color: Color,
    onClick: () -> Unit
        ) {
            Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
            containerColor = if (isSelected) color.copy(alpha = 0.15f) 
                            else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) BorderStroke(2.dp, color) else null
            ) {
                Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
            Text(emoji, fontSize = 28.sp)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                    Text(
                    name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                    subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            if (isSelected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = color
                )
            }
        }
    }
}

@Composable
fun ExerciseIndicatorOverlay(
    exercise: Exercise,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(16.dp),
        shape = RoundedCornerShape(12.dp),
        color = exercise.color.copy(alpha = 0.9f)
        ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(exercise.emoji, fontSize = 20.sp)
            Spacer(modifier = Modifier.width(8.dp))
                Text(
                "Detecting: ${exercise.name}",
                style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
        }
    }
}

@Composable
fun ExerciseCameraView(
    exercise: Exercise?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    
    // Log which exercise/model we're trying to load
    LaunchedEffect(exercise) {
        Log.d("ExerciseCameraView", "=== Exercise Changed ===")
        Log.d("ExerciseCameraView", "Exercise: ${exercise?.name ?: "None (General)"}")
        Log.d("ExerciseCameraView", "Model file: ${exercise?.modelFile ?: "default"}")
    }
    
    // Exercise classifier with dynamic model loading
    val classifier = remember(exercise?.id) {
        Log.d("ExerciseCameraView", "Creating new classifier for: ${exercise?.name}")
        ExerciseClassifier(context).also { classifier ->
            val modelFile = exercise?.modelFile
            Log.d("ExerciseCameraView", "Loading model: $modelFile")
            classifier.loadModel(modelFile)
        }
    }
    
    // Classification result state
    var classificationResult by remember { 
        mutableStateOf<com.example.cv_prod_2.ml.ClassificationResult?>(null) 
                    }

    // AI Suggestions state
    var showAiSuggestions by remember { mutableStateOf(false) }
    var lastScore by remember { mutableStateOf(0f) }
    
    // ============ REAL-TIME POSTURE FEEDBACK ============
    var postureFeedback by remember { mutableStateOf<PostureFeedback?>(null) }
    var isAnalyzingPosture by remember { mutableStateOf(false) }
    var lastAnalysisTime by remember { mutableStateOf(0L) }
    var previousScore by remember { mutableStateOf<Float?>(null) }
    var enableLiveCoaching by remember { mutableStateOf(GeminiConfig.AUTO_COACHING_ENABLED) }
    
    // API call tracking
    var apiCallCount by remember { mutableStateOf(0) }
    var apiLimitReached by remember { mutableStateOf(false) }
    
    // Gemini helper instance
    val geminiHelper = remember {
        if (GEMINI_API_KEY != "AIzaSyAFTQ8d_IYwg149bfQNRtsIhBDVxwbJJJI") {
            GeminiHelper(GEMINI_API_KEY)
        } else null
    }
    
    // Smart API call logic with multiple limiting factors
    LaunchedEffect(classificationResult, enableLiveCoaching) {
        classificationResult?.let { result ->
            if (result.bufferProgress >= 100 && result.score > 0 && enableLiveCoaching) {
                val currentTime = System.currentTimeMillis()
                val currentScore = result.score / 100f
                lastScore = currentScore
                
                // Calculate score change
                val scoreChange = previousScore?.let { Math.abs(currentScore - it) } ?: 1f
                
                // Check all limiting conditions
                val timePassed = currentTime - lastAnalysisTime >= GeminiConfig.MIN_INTERVAL_MS
                val scoreChangedEnough = scoreChange >= GeminiConfig.MIN_SCORE_CHANGE
                val underCallLimit = GeminiConfig.MAX_CALLS_PER_SESSION == 0 || 
                                     apiCallCount < GeminiConfig.MAX_CALLS_PER_SESSION
                val needsCoaching = currentScore < GeminiConfig.COACHING_THRESHOLD
                val notCurrentlyAnalyzing = !isAnalyzingPosture
                val hasApiKey = geminiHelper != null
                
                // Log limiting decisions (for debugging)
                Log.d("GeminiLimit", """
                    |--- API Call Check ---
                    |Time passed: $timePassed (${currentTime - lastAnalysisTime}ms / ${GeminiConfig.MIN_INTERVAL_MS}ms)
                    |Score change: $scoreChangedEnough (${(scoreChange * 100).toInt()}% / ${(GeminiConfig.MIN_SCORE_CHANGE * 100).toInt()}%)
                    |Under limit: $underCallLimit ($apiCallCount / ${GeminiConfig.MAX_CALLS_PER_SESSION})
                    |Needs coaching: $needsCoaching (score ${(currentScore * 100).toInt()}% < ${(GeminiConfig.COACHING_THRESHOLD * 100).toInt()}%)
                    |Has API key: $hasApiKey
                """.trimMargin())
                
                // Decide whether to call API or use fallback
                val shouldCallApi = timePassed && notCurrentlyAnalyzing && underCallLimit && 
                                   (scoreChangedEnough || needsCoaching)
                
                if (shouldCallApi) {
                    lastAnalysisTime = currentTime
                    isAnalyzingPosture = true
                    
                    scope.launch {
                        try {
                            val exerciseName = exercise?.name ?: result.displayName
                            
                            if (hasApiKey && !apiLimitReached) {
                                // Make actual API call
                                apiCallCount++
                                Log.d("GeminiLimit", "📡 API CALL #$apiCallCount for $exerciseName")
                                
                                postureFeedback = geminiHelper!!.analyzePosture(
                                    exerciseName = exerciseName,
                                    currentScore = currentScore,
                                    previousScore = previousScore
                                )
                                
                                // Check if limit reached
                                if (GeminiConfig.MAX_CALLS_PER_SESSION > 0 && 
                                    apiCallCount >= GeminiConfig.MAX_CALLS_PER_SESSION) {
                                    apiLimitReached = true
                                    Log.d("GeminiLimit", "⚠️ API limit reached! Using fallback from now on.")
                                }
                            } else {
                                // Use fallback (no API key or limit reached)
                                Log.d("GeminiLimit", "📴 Using FALLBACK (API key: $hasApiKey, limit reached: $apiLimitReached)")
                                postureFeedback = getDefaultPostureFeedback(exerciseName, (currentScore * 100).toInt())
                            }
                            
                            previousScore = currentScore
                        } catch (e: Exception) {
                            Log.e("PostureAnalysis", "Error", e)
                            // Use fallback on error
                            postureFeedback = getDefaultPostureFeedback(
                                exercise?.name ?: "exercise",
                                (currentScore * 100).toInt()
                            )
                        }
                        isAnalyzingPosture = false
                    }
                } else if (timePassed && notCurrentlyAnalyzing) {
                    // Use fallback without counting toward API limit
                    val exerciseName = exercise?.name ?: result.displayName
                    postureFeedback = getDefaultPostureFeedback(exerciseName, (currentScore * 100).toInt())
                    previousScore = currentScore
            }
            }
        }
    }

    DisposableEffect(classifier) {
        onDispose {
            classifier.close()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()

                    val preview = Preview.Builder()
                        .build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { analysis ->
                            analysis.setAnalyzer(Executors.newSingleThreadExecutor()) { imageProxy ->
                                val result = classifier.processFrame(imageProxy)
                                classificationResult = result
                                imageProxy.close()
                            }
                        }
                    
                    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageAnalysis
                        )
                    } catch (e: Exception) {
                        Log.e("ExerciseCameraView", "Camera binding failed", e)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top bar with AI Coach button and Live Coaching toggle
        Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
            // Live Coaching Toggle with call count
            LiveCoachingToggle(
                enabled = enableLiveCoaching,
                onToggle = { enableLiveCoaching = it },
                callCount = apiCallCount,
                maxCalls = GeminiConfig.MAX_CALLS_PER_SESSION,
                limitReached = apiLimitReached
            )
            
            // AI Coach button for manual/detailed suggestions
            AiCoachButton(
                onClick = { showAiSuggestions = true },
                        modifier = Modifier
            )
        }
        
        // API Limit warning banner
        if (apiLimitReached) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 70.dp)
                    .padding(horizontal = 32.dp),
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.9f)
            ) {
                    Text(
                    "⚠️ API limit reached - using offline tips",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
        
        // AI Suggestions overlay (appears when triggered)
        if (showAiSuggestions) {
            GeminiSuggestionsCard(
                exerciseName = exercise?.name ?: classificationResult?.displayName ?: "Exercise",
                score = lastScore,
                onDismiss = { showAiSuggestions = false },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 80.dp)
            )
        }

        // Classification results overlay (includes AI feedback when enabled)
        classificationResult?.let { result ->
            ClassificationResultOverlay(
                result = result,
                targetExercise = exercise,
                postureFeedback = if (enableLiveCoaching) postureFeedback else null,
                isAnalyzingPosture = isAnalyzingPosture,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                    .padding(16.dp)
            )
        }
    }
}

@Composable
fun ClassificationResultOverlay(
    result: com.example.cv_prod_2.ml.ClassificationResult,
    targetExercise: Exercise?,
    postureFeedback: PostureFeedback? = null,
    isAnalyzingPosture: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isCorrectExercise = targetExercise == null || 
        result.exercise.equals(targetExercise.id, ignoreCase = true)
    
    // Use AI feedback background color if available, otherwise default
    val backgroundColor = if (postureFeedback != null) {
        Color(postureFeedback.level.colorHex).copy(alpha = 0.9f)
    } else {
        Color.Black.copy(alpha = 0.8f)
    }
    
        Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
            containerColor = backgroundColor
            )
        ) {
            Column(
            modifier = Modifier.padding(20.dp)
        ) {
            // AI Feedback Section (when enabled)
            if (postureFeedback != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Status icon/emoji
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isAnalyzingPosture) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                        )
                        } else {
                    Text(
                                postureFeedback.level.emoji,
                                fontSize = 20.sp
                            )
                    }
                }
                    
                    Spacer(modifier = Modifier.width(12.dp))
                    
                    // AI Feedback content
                    Column(modifier = Modifier.weight(1f)) {
                Text(
                            postureFeedback.bodyPart.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.8f),
                            letterSpacing = 1.sp
                )
                        Spacer(modifier = Modifier.height(2.dp))
                Text(
                            postureFeedback.action,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.2f),
                    thickness = 1.dp
                )
                Spacer(modifier = Modifier.height(16.dp))
                }
            
            // Buffer progress
            if (result.bufferProgress < 100) {
                LinearProgressIndicator(
                    progress = { result.bufferProgress / 100f },
        modifier = Modifier
            .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                    "Analyzing... ${result.bufferProgress}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f)
                )
            } else {
                // Exercise detected
                Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                    Column(modifier = Modifier.weight(1f)) {
                    Text(
                            result.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                    )
                    Text(
                        "Confidence: ${(result.confidence * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f)
                    )
                }

                    // Score circle
                Box(
                    modifier = Modifier
                            .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                    result.score >= 80 -> Color(0xFF10B981)
                                    result.score >= 60 -> Color(0xFFF59E0B)
                                else -> Color(0xFFEF4444)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                            "${result.score.toInt()}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

                // Wrong exercise warning
                if (!isCorrectExercise && targetExercise != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.2f)
                    ) {
                Row(
                            modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                                Icons.Filled.Warning,
                        contentDescription = null,
                                tint = Color(0xFFEF4444)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                                "Please perform a ${targetExercise.name} instead",
                        style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                    )
        }
    }
}

                // Basic feedback (only show if AI feedback is not available)
                if (postureFeedback == null) {
                    result.feedback?.let { feedback ->
                        Spacer(modifier = Modifier.height(12.dp))
                    Text(
                            feedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.9f)
                    )
                    }
                }
            }

            // Landmarks status
                Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                        .size(8.dp)
                    .clip(CircleShape)
                    .background(
                            if (result.landmarksDetected) Color(0xFF10B981)
                            else Color(0xFFEF4444)
                )
                )
                Spacer(modifier = Modifier.width(8.dp))
            Text(
                    if (result.landmarksDetected) "Pose detected"
                    else "No pose detected - stand in frame",
                style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f)
            )
            }
        }
    }
}

// ============== HISTORY SCREEN ==============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen() {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("History") }
            )
        }
    ) { padding ->
            Box(
                modifier = Modifier
                .fillMaxSize()
                .padding(padding),
                contentAlignment = Alignment.Center
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                    Icons.Outlined.History,
                        contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                Spacer(modifier = Modifier.height(16.dp))
                    Text(
                    "No history yet",
                    style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                Text(
                    "Complete exercises to see your progress",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

// ============== PROFILE SCREEN ==============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen() {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profile") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                // Profile header
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "P",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Praveen",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Fitness Enthusiast",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text(
                    "Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column {
                        SettingsItem(Icons.Outlined.Person, "Edit Profile")
                        HorizontalDivider()
                        SettingsItem(Icons.Outlined.Notifications, "Notifications")
                        HorizontalDivider()
                        SettingsItem(Icons.Outlined.Palette, "Appearance")
                        HorizontalDivider()
                        SettingsItem(Icons.Outlined.Info, "About")
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsItem(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ============== GEMINI AI SUGGESTIONS ==============

/**
 * AI-powered workout suggestions card
 */
@Composable
fun GeminiSuggestionsCard(
    exerciseName: String,
    score: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var suggestion by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showCard by remember { mutableStateOf(true) }
    
    // Fetch AI suggestion when card appears
    LaunchedEffect(exerciseName, score) {
        if (GEMINI_API_KEY == "AIzaSyAFTQ8d_IYwg149bfQNRtsIhBDVxwbJJJI") {
            suggestion = getDefaultSuggestion(exerciseName, score)
            isLoading = false
            return@LaunchedEffect
        }
        
        isLoading = true
        try {
            val gemini = GeminiHelper(GEMINI_API_KEY)
            suggestion = gemini.getFormFeedback(exerciseName, score)
        } catch (e: Exception) {
            Log.e("Gemini", "Error getting suggestion", e)
            suggestion = getDefaultSuggestion(exerciseName, score)
        }
        isLoading = false
    }
    
    AnimatedVisibility(
        visible = showCard,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
    Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
                containerColor = Color(0xFF1E1B4B).copy(alpha = 0.95f)
        )
    ) {
        Column(
                modifier = Modifier.padding(16.dp)
        ) {
                // Header
            Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✨", fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "AI Coach",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    
                    IconButton(
                        onClick = {
                            showCard = false
                            onDismiss()
                        },
                        modifier = Modifier.size(24.dp)
            ) {
                Icon(
                            Icons.Filled.Close,
                            contentDescription = "Dismiss",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                // Content
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF818CF8)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                            "Getting personalized tips...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                } else {
                    Text(
                        suggestion ?: "Keep up the great work!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        lineHeight = 22.sp
                    )
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isLoading = true
                                try {
                                    if (GEMINI_API_KEY != "AIzaSyAFTQ8d_IYwg149bfQNRtsIhBDVxwbJJJI") {
                                        val gemini = GeminiHelper(GEMINI_API_KEY)
                                        suggestion = gemini.getWorkoutSuggestions(
                                            currentExercise = exerciseName,
                                            recentScores = listOf(score)
                                        )
                                    } else {
                                        suggestion = getDefaultWorkoutSuggestion(exerciseName)
                                    }
                                } catch (e: Exception) {
                                    suggestion = getDefaultWorkoutSuggestion(exerciseName)
                                }
                                isLoading = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFF818CF8)
                        )
                    ) {
                        Icon(
                            Icons.Filled.FitnessCenter,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Next Exercise", fontSize = 12.sp)
                    }
                    
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isLoading = true
                                try {
                                    if (GEMINI_API_KEY != "AIzaSyAFTQ8d_IYwg149bfQNRtsIhBDVxwbJJJI") {
                                        val gemini = GeminiHelper(GEMINI_API_KEY)
                                        suggestion = gemini.getExerciseTips(exerciseName)
                                    } else {
                                        suggestion = getDefaultTips(exerciseName)
                                    }
                                } catch (e: Exception) {
                                    suggestion = getDefaultTips(exerciseName)
                                }
                                isLoading = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFF818CF8)
                        )
                    ) {
                        Icon(
                            Icons.Filled.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("More Tips", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

// Default suggestions when API key not set or API fails
private fun getDefaultSuggestion(exercise: String, score: Float): String {
    val scorePercent = (score * 100).toInt()
    return when {
        scorePercent >= 90 -> "🔥 Excellent form on that $exercise! Your technique is on point. Keep maintaining this quality!"
        scorePercent >= 75 -> "💪 Great $exercise! Focus on controlled movements through the full range of motion for even better results."
        scorePercent >= 60 -> "👍 Good effort! Try slowing down your $exercise and focus on each phase of the movement."
        scorePercent >= 40 -> "Keep practicing! Review the key form cues and focus on quality over speed."
        else -> "Don't give up! Check the tutorial for proper form and try again. Every rep is progress! 💪"
    }
}

private fun getDefaultWorkoutSuggestion(exercise: String): String {
    return when (exercise.lowercase()) {
        "squat" -> "📋 Suggested Next:\n• Complete 3 sets of 12 reps\n• Next: Lunges (3x10 each leg)\n• Rest: 60 seconds between sets\n• Stay hydrated! 💧"
        "push-up", "pushup" -> "📋 Suggested Next:\n• Complete 3 sets of 10 reps\n• Next: Squats (3x15)\n• Rest: 45 seconds between sets\n• Focus on form over speed!"
        "lunge" -> "📋 Suggested Next:\n• Complete 3 sets of 10 each leg\n• Next: Push-ups (3x10)\n• Rest: 60 seconds between sets\n• Keep core engaged!"
        else -> "📋 Suggested:\n• Complete 3 sets of 12 reps\n• Rest 60 seconds between sets\n• Focus on controlled movement\n• Stay consistent! 💪"
    }
}

private fun getDefaultTips(exercise: String): String {
    return when (exercise.lowercase()) {
        "squat" -> "💡 Pro Tips:\n• Keep weight on heels, chest up proud\n• Push knees OUT over toes - never let them cave in\n• Breathe in on the way down, exhale pushing up"
        "push-up", "pushup" -> "💡 Pro Tips:\n• Keep elbows at 45° angle (arrow shape)\n• Squeeze glutes to prevent hip sag\n• Inhale lowering down, exhale pushing up"
        "lunge" -> "💡 Pro Tips:\n• Keep front knee directly over ankle\n• Drop straight DOWN like an elevator\n• Maintain upright torso, engage core"
        else -> "💡 Pro Tips:\n• Focus on controlled movements\n• Maintain proper body alignment\n• Breathe rhythmically throughout"
        }
    }

/**
 * Floating AI Coach Button - triggers AI suggestions
 */
@Composable
fun AiCoachButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = Color(0xFF6366F1),
        contentColor = Color.White
    ) {
    Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("✨", fontSize = 18.sp)
            Spacer(modifier = Modifier.width(8.dp))
        Text(
                "AI Coach",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ============== REAL-TIME POSTURE FEEDBACK UI ==============

/**
 * Toggle button for enabling/disabling live AI coaching
 * Shows API call count when enabled
 */
@Composable
fun LiveCoachingToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    callCount: Int = 0,
    maxCalls: Int = 0,
    limitReached: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onToggle(!enabled) },
        color = when {
            limitReached -> Color(0xFFF59E0B).copy(alpha = 0.9f)  // Orange when limit reached
            enabled -> Color(0xFF10B981).copy(alpha = 0.9f)       // Green when active
            else -> Color.Black.copy(alpha = 0.6f)                // Gray when off
        },
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        Text(
                when {
                    limitReached -> "⚠️"
                    enabled -> "🤖"
                    else -> "😴"
                },
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    when {
                        limitReached -> "Limit"
                        enabled -> "Live AI"
                        else -> "AI Off"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                // Show call count when enabled and has limit
                if (enabled && maxCalls > 0) {
                    Text(
                        "$callCount/$maxCalls",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp
        )
    }
}
        }
    }
}

/**
 * Real-time posture feedback overlay - shows during exercise detection
 */
@Composable
fun RealTimePostureFeedback(
    feedback: PostureFeedback,
    isAnalyzing: Boolean,
    modifier: Modifier = Modifier
) {
    val backgroundColor = Color(feedback.level.colorHex)
    
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
        modifier = modifier
    ) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = backgroundColor.copy(alpha = 0.95f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
                // Status icon/emoji
            Box(
                modifier = Modifier
                        .size(48.dp)
                    .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
            Text(
                            feedback.level.emoji,
                            fontSize = 24.sp
                        )
                    }
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                // Feedback content
                Column(modifier = Modifier.weight(1f)) {
                    // Body part focus
                    Text(
                        feedback.bodyPart.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.8f),
                        letterSpacing = 1.sp
                    )
                    
                    Spacer(modifier = Modifier.height(2.dp))
                    
                    // Action to take
                    Text(
                        feedback.action,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2
                    )
                }
                
                // Score indicator
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${feedback.score}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Default posture feedback when API key not set
 */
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