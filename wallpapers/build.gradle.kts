plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.mbgsom.wallpapers"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mbgsom.wallpapers"
        minSdk = 26
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
        // só celulares 64 bits (S22 Ultra): deixa o APK menor
        ndk { abiFilters += "arm64-v8a" }
    }

    androidResources {
        noCompress += "onnx"
    }

    // Mesma chave do app de LED: cada APK novo instala por cima do anterior.
    signingConfigs {
        create("mbg") {
            storeFile = rootProject.file("app/mbg.jks")
            storePassword = "mbgsom123"
            keyAlias = "mbg"
            keyPassword = "mbgsom123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("mbg")
        }
        debug {
            signingConfig = signingConfigs.getByName("mbg")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    implementation("com.google.android.gms:play-services-base:18.5.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
}
