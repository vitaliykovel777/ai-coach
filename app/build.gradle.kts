plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ua.softstep.tracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "ua.softstep.tracker"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "1.8.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    // Pure native Android SDK + Kotlin stdlib (offline, lightweight, zero external bloat)
}
