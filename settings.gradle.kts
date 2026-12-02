pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Unofficial prebuilt projectM AARs (Prefab) for Android.
        maven { url = uri("https://protyposis.github.io/projectm-android-builds/") }
    }
}

rootProject.name = "MilkdropLiveWallpaper"
include(":app")
