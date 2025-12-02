package com.example.project_2;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutionException;

public class VideoStreamActivity extends AppCompatActivity {
    private static final String TAG = "VideoStreamActivity";
    private static final int REQUEST_CODE_PERMISSIONS = 20;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA
    };

    private PreviewView previewView;
    private TextView tvPostureStatus;
    private Button btnStartStream;
    private Button btnToggleCamera;
    private PostureDetector postureDetector;
    private ProcessCameraProvider cameraProvider;
    private boolean isStreaming = false;
    private int lensFacing = CameraSelector.LENS_FACING_FRONT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_stream);

        previewView = findViewById(R.id.previewView);
        tvPostureStatus = findViewById(R.id.tvPostureStatus);
        btnStartStream = findViewById(R.id.btnStartStream);
        btnToggleCamera = findViewById(R.id.btnToggleCamera);

        // Initialize posture detector
        try {
            postureDetector = new PostureDetector(this);
        } catch (Exception e) {
            Log.e(TAG, "Error initializing posture detector", e);
            tvPostureStatus.setText("Posture detection unavailable");
        }

        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS);
        }

        btnStartStream.setOnClickListener(v -> toggleStreaming());
        btnToggleCamera.setOnClickListener(v -> toggleCamera());
    }

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                startCamera();
            } else {
                Toast.makeText(this, "Permissions not granted", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                bindCameraUseCases();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Error starting camera", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCameraUseCases() {
        if (cameraProvider == null) {
            return;
        }

        try {
            cameraProvider.unbindAll();
            Preview preview = new Preview.Builder().build();
            preview.setSurfaceProvider(previewView.getSurfaceProvider());

            CameraSelector cameraSelector = new CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build();

            Camera camera = cameraProvider.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview
            );
        } catch (Exception e) {
            Log.e(TAG, "Error binding camera use cases", e);
        }
    }

    private void toggleCamera() {
        lensFacing = (lensFacing == CameraSelector.LENS_FACING_FRONT) ?
                CameraSelector.LENS_FACING_BACK : CameraSelector.LENS_FACING_FRONT;
        bindCameraUseCases();
    }

    private void toggleStreaming() {
        if (!isStreaming) {
            isStreaming = true;
            btnStartStream.setText("Stop Stream");
            tvPostureStatus.setText("Streaming... Posture detection active");
            // Here you would start actual streaming to a server
            // For now, this is a placeholder for the streaming functionality
        } else {
            isStreaming = false;
            btnStartStream.setText("Start Stream");
            tvPostureStatus.setText("Stream stopped");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (postureDetector != null) {
            postureDetector.close();
        }
    }
}

