package com.example.project_2;

import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class GeminiService {
    private static final String TAG = "GeminiService";
    private static final String GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta/models/gemini-pro:generateContent?key=%s";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    
    // Set your Gemini API key here
    private static final String DEFAULT_API_KEY = "YOUR_GEMINI_API_KEY_HERE";
    
    private OkHttpClient client;
    private Gson gson;
    private String apiKey;

    public GeminiService(String apiKey) {
        // Use provided key, or fall back to default if null/empty
        this.apiKey = (apiKey != null && !apiKey.isEmpty() && !apiKey.equals("YOUR_GEMINI_API_KEY")) 
            ? apiKey : DEFAULT_API_KEY;
        this.client = new OkHttpClient();
        this.gson = new Gson();
    }
    
    // Alternative constructor that uses default key
    public GeminiService() {
        this(DEFAULT_API_KEY);
    }

    public void getPostureRecommendation(String detectedPosture, String issue, RecommendationCallback callback) {
        // Few-shot learning: Include examples from your dataset in the prompt
        // This "tunes" Gemini without fine-tuning, using your data as examples
        String datasetExamples = buildDatasetExamples(); // Your dataset examples
        
        String prompt = String.format(
            "You are a fitness trainer specializing in posture correction. " +
            "Based on the following detailed examples from my training dataset:\n\n%s\n\n" +
            "A user is performing an exercise and their posture was detected as: %s. " +
            "The issue detected is: %s. " +
            "Provide a DETAILED, comprehensive recommendation following the exact style and structure of the examples above. " +
            "Include specific phases (SETUP, DESCENT, BOTTOM, ASCENT), actionable corrections, common mistakes, and fixes. " +
            "Be very detailed and specific - match the depth and structure of the examples. " +
            "Format your response as plain text without markdown, using line breaks (\\n\\n) to separate sections.",
            datasetExamples, detectedPosture, issue
        );

        JsonObject requestBody = new JsonObject();
        JsonObject content = new JsonObject();
        JsonObject part = new JsonObject();
        part.addProperty("text", prompt);
        
        com.google.gson.JsonArray partsArray = new com.google.gson.JsonArray();
        partsArray.add(part);
        content.add("parts", partsArray);
        
        com.google.gson.JsonArray contentsArray = new com.google.gson.JsonArray();
        contentsArray.add(content);
        requestBody.add("contents", contentsArray);

        if (apiKey == null || apiKey.isEmpty() || apiKey.equals("YOUR_GEMINI_API_KEY")) {
            Log.e(TAG, "Invalid API key provided");
            callback.onError("API key not configured");
            return;
        }
        
        String url = String.format(GEMINI_API_URL, apiKey);
        Log.d(TAG, "Making request to Gemini API");
        RequestBody body = RequestBody.create(JSON, requestBody.toString());

        Request request = new Request.Builder()
                .url(url)
                .post(body)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "Gemini API call failed", e);
                callback.onError("Failed to get recommendation: " + e.getMessage());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    String responseBody = response.body().string();
                    Log.d(TAG, "Gemini API response: " + responseBody);
                    try {
                        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
                        String recommendation = extractRecommendation(jsonResponse);
                        if (recommendation != null && !recommendation.isEmpty()) {
                        callback.onSuccess(recommendation);
                        } else {
                            Log.w(TAG, "Empty recommendation extracted from response");
                            callback.onError("Empty recommendation received");
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error parsing Gemini response", e);
                        Log.e(TAG, "Response body: " + responseBody);
                        callback.onError("Failed to parse recommendation: " + e.getMessage());
                    }
                } else {
                    String errorBody = response.body() != null ? response.body().string() : "No error body";
                    Log.e(TAG, "API error: " + response.code() + ", body: " + errorBody);
                    callback.onError("API error: " + response.code() + " - " + errorBody);
                }
            }
        });
    }

    private String extractRecommendation(JsonObject jsonResponse) {
        try {
            // Parse Gemini API response structure
            if (jsonResponse.has("candidates") && jsonResponse.getAsJsonArray("candidates").size() > 0) {
                JsonObject candidate = jsonResponse.getAsJsonArray("candidates").get(0).getAsJsonObject();
                if (candidate.has("content")) {
                    JsonObject content = candidate.getAsJsonObject("content");
                    if (content.has("parts") && content.getAsJsonArray("parts").size() > 0) {
                        JsonObject part = content.getAsJsonArray("parts").get(0).getAsJsonObject();
                        if (part.has("text")) {
                            return part.get("text").getAsString();
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error extracting recommendation", e);
        }
        return "Please adjust your posture and try again.";
    }

    /**
     * Build few-shot learning examples from your dataset.
     * Replace these with actual examples from your training data.
     * This "tunes" Gemini to match your dataset style without fine-tuning.
     */
    private String buildDatasetExamples() {
        return 
            "Here are examples from my training dataset showing the style and detail level I want:\n\n" +
            
            "Example 1: Score 45, Issue: Back rounding\n" +
            "Recommendation: CRITICAL: Your back alignment needs immediate attention. Here's a comprehensive fix:\n\n" +
            "SETUP PHASE: Stand tall with your chest up and shoulders pulled back and down. Engage your core by drawing your belly button toward your spine. " +
            "Maintain a slight arch in your lower back (neutral spine), not rounded.\n\n" +
            "DESCENT PHASE: As you lower, keep your chest up and proud throughout. Your spine should remain in the same neutral position - " +
            "imagine a straight line from head to tailbone. Look straight ahead or slightly up to help maintain chest position.\n\n" +
            "BOTTOM POSITION: At the bottom, your back should still be straight or slightly arched, never rounded. " +
            "If you're rounding, you've either gone too deep or your core isn't strong enough for that depth.\n\n" +
            "ASCENT PHASE: Drive through your heels and push your hips forward while maintaining the chest-up position. " +
            "Your back should return to the starting position, not round forward.\n\n" +
            
            "Example 2: Score 62, Issue: Knee alignment\n" +
            "Recommendation: CRITICAL: Knee alignment is crucial for safety. Detailed correction:\n\n" +
            "PROPER ALIGNMENT: Your knees should track in the same direction as your toes throughout the movement. " +
            "If your toes point slightly outward, your knees should follow that angle.\n\n" +
            "AVOID KNEE CAVE: If your knees collapse inward, this puts stress on your knee joints. " +
            "Actively push your knees out as you lower, especially in the bottom half of the movement.\n\n" +
            "KNEE POSITION: Your knees should not travel too far forward past your toes. " +
            "Focus on sitting back into your hips rather than forward onto your knees.\n\n" +
            
            "Example 3: Score 78, Issue: Depth consistency\n" +
            "Recommendation: DEPTH CONSISTENCY - Detailed Guide:\n\n" +
            "TARGET DEPTH: Your thighs should be parallel to the floor or slightly below (hip crease below knee level). " +
            "This ensures full muscle activation and proper range of motion.\n\n" +
            "MEASUREMENT: Use a mirror or record yourself to check depth. " +
            "You can also place a box or bench at the correct height and lightly touch it at the bottom of each rep.\n\n" +
            "CONSISTENCY: Every single rep should reach the same depth. " +
            "Don't let fatigue cause you to cut depth short - if you can't maintain depth, reduce weight or reps.\n\n" +
            
            "Example 4: Score 88, Issue: Minor form\n" +
            "Recommendation: EXCELLENT FORM! You're demonstrating high-quality technique. Here's how to maintain and improve:\n\n" +
            "MAINTAIN QUALITY: Keep this same form quality throughout your entire set, even as you fatigue. " +
            "The last rep should look as good as the first rep.\n\n" +
            "PROGRESSION OPTIONS: With this solid foundation, you can safely increase weight gradually, add more reps, " +
            "or try advanced variations like pause squats or tempo squats.\n\n" +
            "CONTINUOUS IMPROVEMENT: Even with excellent form, focus on maintaining perfect breathing, " +
            "maximizing mind-muscle connection, and ensuring every rep is identical.\n\n" +
            
            "Now, provide recommendations in this same detailed, structured style with specific phases and actionable advice.";
    }

    public interface RecommendationCallback {
        void onSuccess(String recommendation);
        void onError(String error);
    }
}

