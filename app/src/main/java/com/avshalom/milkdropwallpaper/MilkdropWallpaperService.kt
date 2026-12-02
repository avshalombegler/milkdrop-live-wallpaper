package com.avshalom.milkdropwallpaper

import android.Manifest
import android.content.pm.PackageManager
import android.service.wallpaper.WallpaperService
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceHolder

/**
 * MilkDrop (projectM) live wallpaper.
 *  - Moves while an allowed app is playing.
 *  - Freezes instantly on the last frame when playback stops (no rendering, Visualizer off).
 *  - Double tap on an empty home-screen area: next preset.
 */
class MilkdropWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MilkdropEngine()

    inner class MilkdropEngine : Engine() {
        private val probe = AudioProbe()
        private lateinit var renderer: GlRenderer
        private lateinit var watcher: PlaybackWatcher
        private var visibleNow = false
        private var playing = false

        private val gestures by lazy {
            GestureDetector(this@MilkdropWallpaperService, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    renderer.nextPreset()
                    return true
                }
            })
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            renderer = GlRenderer(this@MilkdropWallpaperService, probe)
            watcher = PlaybackWatcher(this@MilkdropWallpaperService) { d ->
                playing = d.playing
                WallpaperStatus.source = "${d.source} [${d.method}]"
                applyState()
            }
            setTouchEventsEnabled(true)
            WallpaperStatus.engineRunning = true
            WallpaperStatus.lastError = null
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            renderer.surfaceCreated(holder.surface)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderer.surfaceChanged(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            renderer.surfaceDestroyed()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            visibleNow = visible
            renderer.setVisible(visible)
            if (visible) watcher.start() else watcher.stop()
            applyState()
        }

        override fun onTouchEvent(event: MotionEvent) {
            gestures.onTouchEvent(event)
        }

        override fun onDestroy() {
            watcher.stop()
            probe.stop()
            renderer.release()
            WallpaperStatus.engineRunning = false
            WallpaperStatus.state = "stopped"
            super.onDestroy()
        }

        /** Visualizer runs only while visible AND playing; otherwise everything is idle. */
        private fun applyState() {
            val live = visibleNow && playing
            if (live) {
                if (!probe.running && hasMic()) probe.start()
                if (!probe.running) WallpaperStatus.lastError = "Visualizer: ${probe.lastError ?: "mic permission missing"}"
            } else {
                probe.stop()
            }
            renderer.setLive(live)
        }

        private fun hasMic() =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}
