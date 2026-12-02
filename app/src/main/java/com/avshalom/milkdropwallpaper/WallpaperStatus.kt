package com.avshalom.milkdropwallpaper

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared, process-wide state written by the MilkDrop wallpaper and shown on the
 * diagnostic screen (both run in the same process).
 */
object WallpaperStatus {
    @Volatile var engineRunning = false
    @Volatile var state = "not started"
    @Volatile var glRenderer = "-"
    @Volatile var surface = "-"
    @Volatile var presetCount = 0
    @Volatile var currentPreset = "-"
    @Volatile var fps = 0
    @Volatile var source = "-"
    @Volatile var lastError: String? = null

    val nextPresetRequested = AtomicBoolean(false)

    fun summary(): String =
        "Engine running: $engineRunning\n" +
            "State:          $state\n" +
            "GPU:            $glRenderer\n" +
            "Surface:        $surface\n" +
            "Presets:        $presetCount\n" +
            "Current preset: ${currentPreset.substringAfterLast('/')}\n" +
            "FPS:            $fps\n" +
            "Playing source: $source\n" +
            "Last error:     ${lastError ?: "-"}"
}
