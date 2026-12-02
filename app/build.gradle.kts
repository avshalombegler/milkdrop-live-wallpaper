plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.avshalom.milkdropwallpaper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.avshalom.milkdropwallpaper"
        minSdk = 29
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1-probe"
    }

    // A fixed debug key is committed on purpose: every CI build is signed with the
    // same key, so a new APK installs over the previous one without uninstalling.
    // It is a throwaway debug key, not a release/Play signing key.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
