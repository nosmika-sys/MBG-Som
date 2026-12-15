plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.mbgsom.ambientes"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mbgsom.ambientes"
        minSdk = 29
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    // Mesma chave dos outros apps: cada APK novo instala por cima do anterior.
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
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.11.0")
}
