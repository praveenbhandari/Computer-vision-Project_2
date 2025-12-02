package com.example.project_2;

import android.util.Log;
import java.util.HashMap;
import java.util.Map;

/**
 * Cache for Gemini API responses to minimize API calls and costs.
 * Stores recommendations based on score ranges to avoid repeated API calls.
 */
public class RecommendationCache {
    private static final String TAG = "RecommendationCache";
    private static final Map<String, String> cache = new HashMap<>();
    private static final long CACHE_DURATION_MS = 24 * 60 * 60 * 1000; // 24 hours
    private static final Map<String, Long> cacheTimestamps = new HashMap<>();
    
    /**
     * Get cached recommendation if available and not expired.
     */
    public static String getCached(float score, String issue) {
        String key = generateKey(score, issue);
        
        if (cache.containsKey(key)) {
            Long timestamp = cacheTimestamps.get(key);
            if (timestamp != null && (System.currentTimeMillis() - timestamp) < CACHE_DURATION_MS) {
                Log.d(TAG, "Cache hit for: " + key);
                return cache.get(key);
            } else {
                // Expired, remove from cache
                cache.remove(key);
                cacheTimestamps.remove(key);
            }
        }
        
        Log.d(TAG, "Cache miss for: " + key);
        return null;
    }
    
    /**
     * Store recommendation in cache.
     */
    public static void cache(float score, String issue, String recommendation) {
        String key = generateKey(score, issue);
        cache.put(key, recommendation);
        cacheTimestamps.put(key, System.currentTimeMillis());
        Log.d(TAG, "Cached recommendation for: " + key);
    }
    
    /**
     * Generate cache key from score and issue.
     * Uses score ranges to maximize cache hits.
     */
    private static String generateKey(float score, String issue) {
        // Round score to nearest 5 to increase cache hits
        int roundedScore = (int) (Math.round(score / 5.0) * 5);
        String scoreRange = getScoreRange(roundedScore);
        return scoreRange + ":" + (issue != null ? issue.toLowerCase() : "general");
    }
    
    private static String getScoreRange(int score) {
        if (score < 50) return "0-50";
        if (score < 70) return "50-70";
        if (score < 85) return "70-85";
        return "85-100";
    }
    
    /**
     * Clear all cached recommendations.
     */
    public static void clear() {
        cache.clear();
        cacheTimestamps.clear();
        Log.d(TAG, "Cache cleared");
    }
    
    /**
     * Get cache statistics.
     */
    public static int getCacheSize() {
        return cache.size();
    }
}

