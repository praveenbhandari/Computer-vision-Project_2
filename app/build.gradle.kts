plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.cv_prod_2"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.cv_prod_2"
        minSdk = 26  // Lowered for broader compatibility
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        mlModelBinding = true
    }

    // For TFLite models
    androidResources {
        noCompress += "tflite"
    }
}

dependencies {
    // Core Android
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    // Compose BOM - manages all Compose versions
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // Note: Removed adaptive.navigation.suite - using standard NavigationBar instead

    // Extended Material Icons - for FitnessCenter, BarChart, Timer, etc.
    implementation("androidx.compose.material:material-icons-extended")

    // CameraX - for live camera feed
    val cameraxVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")

    // TensorFlow Lite - for ML model inference
    implementation("org.tensorflow:tensorflow-lite:2.14.0")
    implementation("org.tensorflow:tensorflow-lite-support:0.4.4")
    implementation("org.tensorflow:tensorflow-lite-metadata:0.4.4")

    // TFLite Flex Delegate - REQUIRED for LSTM/BiLSTM models
    implementation("org.tensorflow:tensorflow-lite-select-tf-ops:2.14.0")

    // Optional: GPU acceleration for TFLite
    implementation("org.tensorflow:tensorflow-lite-gpu:2.14.0")

    // MediaPipe - for pose detection
    implementation("com.google.mediapipe:tasks-vision:0.20230731")

    // Optional: Google Play services TFLite (uses optimized runtime)
    // implementation("com.google.android.gms:play-services-tflite-java:16.1.0")
    // implementation("com.google.android.gms:play-services-tflite-gpu:16.2.0")

    // Accompanist - for permissions handling
    implementation("com.google.accompanist:accompanist-permissions:0.34.0")

    // Coil - for image loading (optional, useful for displaying captured images)
    implementation("io.coil-kt:coil-compose:2.5.0")

    // Google Gemini AI - for workout suggestions
    implementation("com.google.ai.client.generativeai:generativeai:0.7.0")

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}