package com.example.project_2;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.File;

public class UploadActivity extends AppCompatActivity {
    private static final String TAG = "UploadActivity";
    private static final int REQUEST_CODE_PERMISSIONS = 30;
    private static final int REQUEST_CODE_PICK_PHOTO = 100;
    private static final int REQUEST_CODE_PICK_VIDEO = 101;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
    };

    private Button btnSelectPhoto;
    private Button btnSelectVideo;
    private TextView tvStatus;
    private UploadService uploadService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_upload);

        btnSelectPhoto = findViewById(R.id.btnSelectPhoto);
        btnSelectVideo = findViewById(R.id.btnSelectVideo);
        tvStatus = findViewById(R.id.tvStatus);

        uploadService = new UploadService(this);

        if (allPermissionsGranted()) {
            setupButtons();
        } else {
            requestPermissions();
        }
    }

    private boolean allPermissionsGranted() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                   ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO},
                    REQUEST_CODE_PERMISSIONS);
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                    REQUEST_CODE_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                setupButtons();
            } else {
                Toast.makeText(this, "Permissions not granted", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void setupButtons() {
        btnSelectPhoto.setOnClickListener(v -> pickPhoto());
        btnSelectVideo.setOnClickListener(v -> pickVideo());
    }

    private void pickPhoto() {
        Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        startActivityForResult(intent, REQUEST_CODE_PICK_PHOTO);
    }

    private void pickVideo() {
        Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        startActivityForResult(intent, REQUEST_CODE_PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null) {
            Uri selectedUri = data.getData();
            if (selectedUri != null) {
                if (requestCode == REQUEST_CODE_PICK_PHOTO) {
                    uploadPhoto(selectedUri);
                } else if (requestCode == REQUEST_CODE_PICK_VIDEO) {
                    uploadVideo(selectedUri);
                }
            }
        }
    }

    private void uploadPhoto(Uri photoUri) {
        tvStatus.setText("Saving photo...");
        uploadService.uploadPhoto(this, photoUri, new UploadService.UploadCallback() {
            @Override
            public void onSuccess(String response) {
                runOnUiThread(() -> {
                    tvStatus.setText("Photo saved successfully!");
                    Toast.makeText(UploadActivity.this, "Photo saved: " + response, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    tvStatus.setText("Save failed: " + error);
                    Toast.makeText(UploadActivity.this, "Save failed: " + error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void uploadVideo(Uri videoUri) {
        tvStatus.setText("Saving video...");
        uploadService.uploadVideo(this, videoUri, new UploadService.UploadCallback() {
            @Override
            public void onSuccess(String response) {
                runOnUiThread(() -> {
                    tvStatus.setText("Video saved successfully!");
                    Toast.makeText(UploadActivity.this, "Video saved: " + response, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    tvStatus.setText("Save failed: " + error);
                    Toast.makeText(UploadActivity.this, "Save failed: " + error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }
}

