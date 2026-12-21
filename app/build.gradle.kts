plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.myassistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.myassistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 58
        versionName = "5.8"
        // Phones only: leaving out x86 native libraries makes the APK much smaller.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Public release signing. The keystore never lives in the repo: CI decodes it from a secret and sets these variables.
    val keystorePath = System.getenv("ANDROID_KEYSTORE_FILE").orEmpty()
    val hasKeystore = keystorePath.isNotBlank() && file(keystorePath).exists()
    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // Shrinking is off on purpose: Vosk, JNA and Porcupine load native code by name and break easily.
            isMinifyEnabled = false
            signingConfig = if (hasKeystore) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    lint { checkReleaseBuilds = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Wake word engine (Picovoice Porcupine). Resolved from Maven Central.
    implementation("ai.picovoice:porcupine-android:3.0.2")
    // Offline wake word that needs no account or key (Vosk). JNA must be the AAR variant on Android.
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47")
    // Small AI model that runs on the phone itself (Google MediaPipe LLM Inference). The model file is chosen in Settings.
    implementation("com.google.mediapipe:tasks-genai:0.10.24")
    // The map inside the app (OpenStreetMap tiles, no account and no API key).
    implementation("org.osmdroid:osmdroid-android:6.1.20")
}
