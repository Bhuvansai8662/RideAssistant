// Build settings for the Android app.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.rideassistant"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.rideassistant"
        minSdk = 26          // Android 8.0 and newer
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.0"

        // Real phones only (64-bit and 32-bit ARM). Keeps the app smaller.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.vosk.android)
    implementation(variantOf(libs.jna) { artifactType("aar") })
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
