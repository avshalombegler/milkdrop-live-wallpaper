package com.avshalom.milkdropwallpaper

import android.Manifest
import android.app.WallpaperColors
import android.graphics.Color
import android.os.Build
import android.content.pm.PackageManager
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder

/**
 * MilkDrop (projectM) live wallpaper.
 *  - Moves while an allowed app is playing.
 *  - Freezes instantly on the last frame when playback stops (no rendering, Visualizer off).
 *  - Touches are observed for the optional ripple effect, never consumed: the launcher's
 *    own gestures (double tap to sleep, etc.) keep working.
 */
class MilkdropWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MilkdropEngine()

    inner class MilkdropEngine : Engine() {
        private val probe = AudioProbe()
        private lateinit var renderer: GlRenderer
        private lateinit var watcher: PlaybackWatcher
        private lateinit var policy: PowerPolicy
        private var pauseReason: String? = null
        private var visibleNow = false
        private var playing = false

        private val commandListener: (WallpaperCommands.Cmd) -> Unit = { cmd ->
            when (cmd) {
                WallpaperCommands.Cmd.NEXT_PRESET -> renderer.nextPreset()
                WallpaperCommands.Cmd.PREVIOUS_PRESET -> renderer.previousPreset()
                WallpaperCommands.Cmd.NEXT_PRESET_CUT -> renderer.nextPreset(cut = true)
                WallpaperCommands.Cmd.PREVIOUS_PRESET_CUT -> renderer.previousPreset(cut = true)
                WallpaperCommands.Cmd.HIDE_CURRENT -> renderer.hideCurrent()
                WallpaperCommands.Cmd.RELOAD_PRESETS -> renderer.reloadPresets()
                WallpaperCommands.Cmd.APPLY_SETTINGS -> {
                    renderer.applySettings()
                    applyState()  // the "keep moving without music" switch may have changed
                }
                WallpaperCommands.Cmd.BENCHMARK_MESH -> renderer.startMeshBenchmark()
            }
        }


        /**
         * Tells the system this wallpaper is dark, so the status bar and launcher use light
         * text/icons. Without it the system has no colors for a live wallpaper and keeps the
         * previous wallpaper's hint. The primary color is the current system accent, so a
         * wallpaper-based (Material You) theme stays as it is instead of following the visuals.
         */
        override fun onComputeColors(): WallpaperColors {
            val ctx = this@MilkdropWallpaperService
            return if (Build.VERSION.SDK_INT >= 31) {
                val accent = Color.valueOf(ctx.getColor(android.R.color.system_accent1_500))
                WallpaperColors(accent, null, null, WallpaperColors.HINT_SUPPORTS_DARK_THEME)
            } else {
                WallpaperColors(Color.valueOf(0xFF0A0A2A.toInt()), null, null)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            renderer = GlRenderer(this@MilkdropWallpaperService, probe) {
                WidgetUpdater.updateAll(this@MilkdropWallpaperService)
            }
            WallpaperCommands.register(commandListener)
            policy = PowerPolicy(this@MilkdropWallpaperService) { reason, warm ->
                pauseReason = reason
                WallpaperStatus.pauseReason = reason
                renderer.setThermalCap(warm)
                applyState()
            }
            watcher = PlaybackWatcher(
                this@MilkdropWallpaperService,
                onChange = { d ->
                    playing = d.playing
                    WallpaperStatus.playing = d.playing
                    WallpaperStatus.playingPackage = if (d.playing) d.source.substringBefore(',').trim() else null
                    WallpaperStatus.source = "${d.source} [${d.method}]"
                    applyState()
                },
                onNewTrack = { renderer.autoNextPreset() },
            )
            // Touches are only observed (never consumed): the launcher still gets them all.
            setTouchEventsEnabled(true)
            WallpaperStatus.engineStarted()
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
            if (visible) {
                watcher.start()
                policy.start()
                policy.evaluate()
            } else {
                watcher.stop()
                policy.stop()
            }
            applyState()
        }


        private var downX = 0f
        private var downY = 0f
        private var swiping = false

        /**
         * Taps come from the launcher's COMMAND_TAP (sent only for taps on empty space, so
         * tapping an icon or a widget does not trigger an effect). Raw touches are used only
         * for swipes, which leave a trail.
         */
        override fun onTouchEvent(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; swiping = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!swiping && Math.hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > SWIPE_SLOP_PX) {
                        swiping = true
                    }
                    if (swiping) renderer.touch(Overlay.MOVE, event.x, event.y)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (swiping) renderer.touch(Overlay.UP, event.x, event.y)
                    swiping = false
                }
            }
        }

        override fun onCommand(
            action: String?, x: Int, y: Int, z: Int, extras: android.os.Bundle?, resultRequested: Boolean,
        ): android.os.Bundle? {
            android.util.Log.i("MilkdropEngine", "wallpaper command: $action at $x,$y")
            if (action == android.app.WallpaperManager.COMMAND_TAP) {
                renderer.touch(Overlay.DOWN, x.toFloat(), y.toFloat())
                renderer.touch(Overlay.UP, x.toFloat(), y.toFloat())
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onDestroy() {
            WallpaperCommands.unregister(commandListener)
            watcher.stop()
            policy.stop()
            probe.stop()
            renderer.release()
            WallpaperStatus.engineStopped()
            WidgetUpdater.updateAll(this@MilkdropWallpaperService)
            super.onDestroy()
        }

        /**
         * Live while visible AND (playing OR "keep moving without music" is on), unless the power
         * policy pauses; otherwise frozen. The Visualizer runs whenever live (silence included).
         */
        private fun applyState() {
            val idleMotion = Prefs.idleMotion(this@MilkdropWallpaperService)
            val live = visibleNow && (playing || idleMotion) && pauseReason == null
            if (live) {
                if (!probe.running && hasMic()) probe.start()
                if (!probe.running) WallpaperStatus.lastError = "Visualizer: ${probe.lastError ?: "mic permission missing"}"
            } else {
                probe.stop()
            }
            renderer.setLive(live, idleMotion = !playing)
        }

        private fun hasMic() =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val SWIPE_SLOP_PX = 48.0
    }
}
