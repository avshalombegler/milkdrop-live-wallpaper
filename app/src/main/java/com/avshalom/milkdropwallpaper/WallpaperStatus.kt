package com.avshalom.milkdropwallpaper

/**
 * Shared, process-wide state written by the MilkDrop wallpaper and shown on the
 * diagnostic screen (both run in the same process).
 */
object WallpaperStatus {
    // Preview and home-screen engines can coexist; count them.
    private val engines = java.util.concurrent.atomic.AtomicInteger(0)
    val engineRunning: Boolean get() = engines.get() > 0

    fun engineStarted() {
        engines.incrementAndGet()
    }

    fun engineStopped() {
        if (engines.decrementAndGet() <= 0) {
            engines.set(0)
            state = "stopped"
        }
    }

    @Volatile var state = "not started"
    @Volatile var glRenderer = "-"
    @Volatile var surface = "-"
    @Volatile var presetCount = 0
    @Volatile var currentPreset = "-"
    @Volatile var fps = 0
    @Volatile var source = "-"
    @Volatile var lastError: String? = null
    @Volatile var pauseReason: String? = null
    /** An allowed app is playing right now. */
    @Volatile var playing = false
    @Volatile var playingPackage: String? = null
    @Volatile var darkSkips = 0
    /** Presets replaced because they stood still without music ("keep moving"). */
    @Volatile var idleSkips = 0
    @Volatile var meshLabel = "-"
    /** Mesh benchmark progress/results (Diagnostics). */
    @Volatile var meshBenchmark = ""

    /** Frames the wallpaper has put on screen while live; lets the full-screen view know it is drawing. */
    @Volatile var liveFrames = 0L

    /** Last frame of the in-app preview, handed to the full-screen view to cover its first moments. */
    @Volatile var previewSnapshot: android.graphics.Bitmap? = null

    /** Bumped each time a new frozen-frame thumbnail is written. */
    @Volatile var thumbnailVersion = 0

    fun thumbnailFile(ctx: android.content.Context) = java.io.File(ctx.cacheDir, "frozen_frame.jpg")

    fun summary(): String =
        "Engine running: $engineRunning\n" +
            "State:          $state\n" +
            "GPU:            $glRenderer\n" +
            "Surface:        $surface\n" +
            "Presets:        $presetCount\n" +
            "Current preset: ${currentPreset.substringAfterLast('/')}\n" +
            "FPS:            $fps\n" +
            "Playing source: $source\n" +
            "Paused by:      ${pauseReason ?: "-"}\n" +
            "Dark skips:     $darkSkips\n" +
            "Idle skips:     $idleSkips\n" +
            "Mesh:           $meshLabel\n" +
            "Last error:     ${lastError ?: "-"}"
}
