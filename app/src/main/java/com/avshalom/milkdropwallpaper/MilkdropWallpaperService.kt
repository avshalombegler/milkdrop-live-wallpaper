package com.avshalom.milkdropwallpaper

import android.Manifest
import android.content.pm.PackageManager
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/**
 * MilkDrop (projectM) live wallpaper.
 *  - Moves while an allowed app is playing.
 *  - Freezes instantly on the last frame when playback stops (no rendering, Visualizer off).
 *  - No touch handling: double tap is left to the launcher (screen off / on).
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
                WallpaperCommands.Cmd.HIDE_CURRENT -> renderer.hideCurrent()
                WallpaperCommands.Cmd.RELOAD_PRESETS -> renderer.reloadPresets()
                WallpaperCommands.Cmd.APPLY_SETTINGS -> renderer.applySettings()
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
                onNewTrack = { renderer.nextPreset() },
            )
            setTouchEventsEnabled(false)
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

        /** Visualizer runs only while visible AND playing; otherwise everything is idle. */
        private fun applyState() {
            val live = visibleNow && playing && pauseReason == null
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
