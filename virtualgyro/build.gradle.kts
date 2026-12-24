plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.vanta.virtualgyro"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.vanta.virtualgyro"
        minSdk = 29
        targetSdk = 34
        versionCode = 5
        versionName = "0.5.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
