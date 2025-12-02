package com.example.project_2;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class UploadService {
    private static final String TAG = "UploadService";
    private static final String PHOTOS_DIR = "photos";
    private static final String VIDEOS_DIR = "videos";
    
    private Context context;

    public UploadService(Context context) {
        this.context = context.getApplicationContext();
    }

    public void uploadPhoto(Context context, Uri photoUri, UploadCallback callback) {
        new Thread(() -> {
        try {
            InputStream inputStream = context.getContentResolver().openInputStream(photoUri);
            if (inputStream == null) {
                callback.onError("Could not open file");
                return;
            }

                // Create photos directory in cache
                File photosDir = new File(this.context.getCacheDir(), PHOTOS_DIR);
                if (!photosDir.exists()) {
                    photosDir.mkdirs();
                }

                // Generate unique filename with timestamp
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
                String filename = "photo_" + timestamp + ".jpg";
                File outputFile = new File(photosDir, filename);

                // Copy file to cache
                FileOutputStream outputStream = new FileOutputStream(outputFile);
                byte[] buffer = new byte[16384];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                }
                outputStream.close();
                inputStream.close();

                String savedPath = outputFile.getAbsolutePath();
                Log.d(TAG, "Photo saved to: " + savedPath);
                callback.onSuccess("Saved to: " + savedPath);

        } catch (FileNotFoundException e) {
            Log.e(TAG, "File not found", e);
                callback.onError("File not found: " + e.getMessage());
            } catch (IOException e) {
                Log.e(TAG, "Error saving photo", e);
                callback.onError("Error saving photo: " + e.getMessage());
        } catch (Exception e) {
                Log.e(TAG, "Unexpected error", e);
                callback.onError("Unexpected error: " + e.getMessage());
        }
        }).start();
    }

    public void uploadVideo(Context context, Uri videoUri, UploadCallback callback) {
        new Thread(() -> {
        try {
            InputStream inputStream = context.getContentResolver().openInputStream(videoUri);
            if (inputStream == null) {
                callback.onError("Could not open file");
                return;
            }

                // Create videos directory in cache
                File videosDir = new File(this.context.getCacheDir(), VIDEOS_DIR);
                if (!videosDir.exists()) {
                    videosDir.mkdirs();
                }

                // Generate unique filename with timestamp
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
                String filename = "video_" + timestamp + ".mp4";
                File outputFile = new File(videosDir, filename);

                // Copy file to cache
                FileOutputStream outputStream = new FileOutputStream(outputFile);
                byte[] buffer = new byte[16384];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                }
                outputStream.close();
                inputStream.close();

                String savedPath = outputFile.getAbsolutePath();
                Log.d(TAG, "Video saved to: " + savedPath);
                callback.onSuccess("Saved to: " + savedPath);

        } catch (FileNotFoundException e) {
            Log.e(TAG, "File not found", e);
                callback.onError("File not found: " + e.getMessage());
            } catch (IOException e) {
                Log.e(TAG, "Error saving video", e);
                callback.onError("Error saving video: " + e.getMessage());
        } catch (Exception e) {
                Log.e(TAG, "Unexpected error", e);
                callback.onError("Unexpected error: " + e.getMessage());
        }
        }).start();
    }

    /**
     * Get the cache directory path for photos
     */
    public File getPhotosDirectory() {
        File photosDir = new File(context.getCacheDir(), PHOTOS_DIR);
        if (!photosDir.exists()) {
            photosDir.mkdirs();
        }
        return photosDir;
    }

    /**
     * Get the cache directory path for videos
     */
    public File getVideosDirectory() {
        File videosDir = new File(context.getCacheDir(), VIDEOS_DIR);
        if (!videosDir.exists()) {
            videosDir.mkdirs();
        }
        return videosDir;
    }

    /**
     * Get all saved photo files
     */
    public File[] getSavedPhotos() {
        File photosDir = getPhotosDirectory();
        return photosDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".jpg") || name.toLowerCase().endsWith(".jpeg"));
    }

    /**
     * Get all saved video files
     */
    public File[] getSavedVideos() {
        File videosDir = getVideosDirectory();
        return videosDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".mp4"));
    }

    public interface UploadCallback {
        void onSuccess(String response);
        void onError(String error);
    }
}
