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
        versionCode = 6
        versionName = "0.6.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
