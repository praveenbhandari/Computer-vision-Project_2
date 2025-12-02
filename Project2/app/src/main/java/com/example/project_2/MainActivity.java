package com.example.project_2;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button btnGymAssistant = findViewById(R.id.btnGymAssistant);
        Button btnCamera = findViewById(R.id.btnCamera);
        Button btnVideoStream = findViewById(R.id.btnVideoStream);
        Button btnUpload = findViewById(R.id.btnUpload);

        btnGymAssistant.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, GymAssistantActivity.class);
            startActivity(intent);
        });

        btnCamera.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, CameraActivity.class);
            startActivity(intent);
        });

        btnVideoStream.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, VideoStreamActivity.class);
            startActivity(intent);
        });

        btnUpload.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, UploadActivity.class);
            startActivity(intent);
        });
    }
}

