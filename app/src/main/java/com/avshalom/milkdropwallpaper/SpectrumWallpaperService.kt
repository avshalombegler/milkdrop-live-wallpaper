package com.avshalom.milkdropwallpaper

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/**
 * Test live wallpaper: draws spectrum bars from the output mix while an allowed app
 * is playing, and freezes on the last frame when nothing is playing.
 * The real version will swap SpectrumRenderer for projectM (OpenGL ES).
 */
class SpectrumWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SpectrumEngine()

    inner class SpectrumEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val probe = AudioProbe()
        private val renderer = SpectrumRenderer(probe.bandCount)
        private val monitor by lazy { PlaybackMonitor(this@SpectrumWallpaperService) }

        private var visible = false
        private var decision = PlaybackMonitor.Decision(false, "-", "-")
        private var lastCheck = 0L
        private var lastFrame = 0L
        private var frozenDrawn = false
        private var frames = 0
        private var fps = 0
        private var fpsWindowStart = 0L

        private val tick = Runnable { onTick() }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            handler.removeCallbacks(tick)
            if (isVisible) {
                if (hasMicPermission()) probe.start()
                lastCheck = 0L
                lastFrame = SystemClock.elapsedRealtime()
                frozenDrawn = false
                handler.post(tick)
            } else {
                probe.stop()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            frozenDrawn = false
            if (visible) {
                handler.removeCallbacks(tick)
                handler.post(tick)
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            visible = false
            handler.removeCallbacks(tick)
            probe.stop()
        }

        override fun onDestroy() {
            super.onDestroy()
            handler.removeCallbacks(tick)
            probe.stop()
        }

        private fun hasMicPermission() =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        private fun onTick() {
            if (!visible) return
            val now = SystemClock.elapsedRealtime()

            if (now - lastCheck >= 1000) {
                decision = monitor.decide()
                lastCheck = now
                // If the Visualizer failed (e.g. permission granted later), retry once a second.
                if (!probe.running && hasMicPermission()) probe.start()
            }

            if (decision.playing) {
                val dt = ((now - lastFrame).coerceIn(1, 100)) / 1000f
                lastFrame = now
                renderer.update(probe, dt)
                drawFrame(frozen = false)
                frozenDrawn = false
                countFps(now)
                handler.postDelayed(tick, FRAME_MS)
            } else {
                // Freeze: leave the last frame on screen and only poll the playback state.
                if (!frozenDrawn) {
                    drawFrame(frozen = true)
                    frozenDrawn = true
                }
                fps = 0
                lastFrame = now
                handler.postDelayed(tick, 1000)
            }
        }

        private fun countFps(now: Long) {
            frames++
            if (now - fpsWindowStart >= 1000) {
                fps = frames
                frames = 0
                fpsWindowStart = now
            }
        }

        private fun drawFrame(frozen: Boolean) {
            val holder = surfaceHolder
            var c: Canvas? = null
            try {
                c = holder.lockCanvas()
                if (c != null) {
                    val status = if (Prefs.debugOverlay(this@SpectrumWallpaperService)) statusLines(frozen) else emptyList()
                    renderer.draw(c, baselineFraction = 0.72f, heightFraction = 0.4f, status = status, statusTopFraction = 0.12f)
                }
            } catch (_: Exception) {
            } finally {
                if (c != null) {
                    try {
                        holder.unlockCanvasAndPost(c)
                    } catch (_: Exception) {
                    }
                }
            }
        }

        private fun statusLines(frozen: Boolean): List<String> {
            val vis = when {
                !hasMicPermission() -> "VIS: no mic permission (open the app)"
                probe.running -> "VIS: OK  rms=%.3f  data=%s".format(probe.rms, if (probe.everNonZero) "yes" else "silent")
                else -> "VIS: FAILED  ${probe.lastError}"
            }
            return listOf(
                if (frozen) "STATE: FROZEN (nothing allowed is playing)" else "STATE: LIVE  $fps fps",
                vis,
                "SRC: ${decision.source}  [${decision.method}]",
            )
        }
    }

    companion object {
        private const val FRAME_MS = 33L // ~30 fps cap
    }
}
