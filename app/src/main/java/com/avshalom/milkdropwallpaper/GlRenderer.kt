package com.avshalom.milkdropwallpaper

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Owns a dedicated GL thread, an EGL (OpenGL ES 3) context and the projectM instance.
 *
 * Freeze model:
 *  - live:   projectM renders ~30 fps.
 *  - idle:   live without music ("keep moving" setting): the current preset keeps animating
 *            on silence, capped at 30 fps; no automatic preset switches.
 *  - frozen: one last frame is rendered and also copied into [freezeTex]; then nothing
 *            runs. If the surface is recreated (unlock, rotation, ...), the copy is drawn
 *            again, so the frozen image never changes.
 */
class GlRenderer(
    private val ctx: Context,
    private val probe: AudioProbe,
    /** Called on the main thread with the absolute path of the newly shown preset. */
    private val onPresetChanged: (String) -> Unit,
) {

    private val thread = HandlerThread("projectm-gl").apply { start() }
    private val gl = Handler(thread.looper)

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var idleSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var pm = 0L
    private var width = 0
    private var height = 0
    private var pmWidth = 0
    private var pmHeight = 0

    private var live = false
    private var visible = false

    private var freezeTex = 0
    private var freezeW = 0
    private var freezeH = 0
    private var freezeValid = false
    private var blitProgram = 0
    private var blitVao = 0

    private val wave = ByteArray(1024)
    private var lastWaveSeq = -1L

    private var loopRunning = false
    private var choreographer: Choreographer? = null
    private var lastRenderNs = 0L
    private var frames = 0
    private var fpsWindowStart = 0L
    private var lastPresetPoll = 0L
    private var lastPublishedPreset = ""
    private val main = Handler(android.os.Looper.getMainLooper())

    private val frameCallback = Choreographer.FrameCallback { t -> onVsync(t) }

    // Settings (GL thread)
    private var targetFps = 30
    private var thermalCap = false   // phone is warm: cap at 30 fps
    private var idle = false         // live without music: 30 fps, stay on the current preset
    private var autoSkipDark = true
    private var locked = false
    private var darkChecks = 0
    private var presetStartedAt = 0L
    private var lastDarkCheck = 0L
    private val pixel = java.nio.ByteBuffer.allocateDirect(4)

    // Idle ("keep moving" without music): a preset that stands still or goes black is replaced.
    private var idleSince = 0L
    private var idleSkipAttempts = 0
    private var idleUserPicked = false     // chosen by hand while idle: never auto-replaced
    private var lastStillCheck = 0L
    private var stillChecks = 0
    private val stillSample = IntArray(STILL_POINTS_X * STILL_POINTS_Y * 3)
    private var stillSampleValid = false
    private val overlay = Overlay()
    private val pulseBuf = ByteArray(512)

    // ---------------- public API (any thread) ----------------

    fun surfaceCreated(surface: Surface) = gl.post {
        if (!initEgl()) return@post
        destroyWindowSurface()
        windowSurface = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (windowSurface == EGL14.EGL_NO_SURFACE) {
            fail("eglCreateWindowSurface: 0x" + Integer.toHexString(EGL14.eglGetError()))
            return@post
        }
        makeCurrent(windowSurface)
    }

    fun surfaceChanged(w: Int, h: Int) = gl.post {
        width = w
        height = h
        WallpaperStatus.surface = "${w}x$h"
        if (windowSurface == EGL14.EGL_NO_SURFACE) return@post
        makeCurrent(windowSurface)
        ensureProjectM()
        updatePmSize()
        if (live) startLoop() else presentFrozen()
    }

    /** Blocks until the GL thread no longer uses the surface (required by SurfaceHolder). */
    fun surfaceDestroyed() = runOnGlAndWait {
        stopLoop()
        destroyWindowSurface()
    }

    fun setVisible(v: Boolean) = gl.post {
        visible = v
        if (!v) {
            stopLoop()
            return@post
        }
        if (live) startLoop() else presentFrozen()
    }

    /** [idleMotion]: live although no music plays (stays on the preset, 30 fps). */
    fun setLive(l: Boolean, idleMotion: Boolean = false) = gl.post {
        val newIdle = l && idleMotion
        if (newIdle != idle) {
            idle = newIdle
            darkChecks = 0
            resetStillness()
            idleSince = SystemClock.elapsedRealtime()
            idleSkipAttempts = 0
            idleUserPicked = false
            applyLock()
            if (l == live) WallpaperStatus.state = if (idle) "LIVE (idle)" else "LIVE"
        }
        if (l == live) return@post
        live = l
        if (l) {
            WallpaperStatus.state = if (idle) "LIVE (idle)" else "LIVE"
            startLoop()
        } else {
            stopLoop()
            WallpaperStatus.state = "FROZEN"
            WallpaperStatus.fps = 0
            freezeNow()
        }
    }

    /** [cut]: always switch instantly (swipe in full screen); otherwise blend while live. */
    fun nextPreset(cut: Boolean = false) = gl.post {
        if (pm == 0L) return@post
        if (idle) idleUserPicked = true
        ProjectMNative.nextPreset(pm, cut || !live)
        afterPresetSwitch()
    }

    fun previousPreset(cut: Boolean = false) = gl.post {
        if (pm == 0L) return@post
        if (idle) idleUserPicked = true
        ProjectMNative.previousPreset(pm, cut || !live)
        afterPresetSwitch()
    }

    /** Automatic switch (new track); ignored while the preset is locked. */
    fun autoNextPreset() = gl.post {
        if (pm == 0L || locked || idle) return@post
        ProjectMNative.nextPreset(pm, !live)
        afterPresetSwitch()
    }

    /** The caller already marked the preset hidden; rebuild the play order without it. */
    fun hideCurrent() = gl.post {
        if (pm == 0L) return@post
        loadPlayOrder(!live)
        afterPresetSwitch()
    }

    /** Re-reads fps, preset duration, beat sensitivity and auto-skip from the settings. */
    fun applySettings() = gl.post {
        applySettingsNow()
        // Redraw the frozen image so a dimming change shows right away.
        if (!live) presentFrozen()
    }

    /** Touch on the home screen (surface pixels); only while the wallpaper is live. */
    fun touch(action: Int, x: Float, y: Float) = gl.post {
        if (live && visible) overlay.onTouch(action, x, y, width, height)
    }

    /** Thermal hint from the power policy: when warm, cap at 30 fps. */
    fun setThermalCap(cap: Boolean) = gl.post { thermalCap = cap }

    private fun applySettingsNow() {
        targetFps = Prefs.fps(ctx)
        renderScale = Prefs.renderScale(ctx).coerceIn(25, 100) / 100f
        // Always on: no longer a user setting (an old "off" value is ignored).
        autoSkipDark = true
        locked = Prefs.presetLocked(ctx)
        overlay.touchEnabled = Prefs.touchEffects(ctx)
        overlay.touchStrength = Prefs.touchStrength(ctx)
        overlay.dim = if (Prefs.dimEnabled(ctx)) Prefs.dimPercent(ctx) / 100f else 0f
        overlay.edges = if (Prefs.darkenEdges(ctx)) 1f else 0f
        overlay.edgeHeight = Prefs.edgeHeightPercent(ctx) / 100f
        overlay.effectType = Prefs.touchEffectType(ctx)
        if (pm == 0L) return
        ProjectMNative.setFps(pm, targetFps)
        updatePmSize()
        val duration = Prefs.presetDurationSec(ctx).toDouble()
        ProjectMNative.setPresetDuration(pm, duration)
        // Drop switching: "preset duration" stays the maximum; a drop may switch earlier,
        // but only after half of it (at least 10 s).
        ProjectMNative.setHardCut(pm, Prefs.switchOnDrop(ctx), maxOf(10.0, duration / 2), HARD_CUT_SENSITIVITY)
        ProjectMNative.setBeatSensitivity(pm, Prefs.beatSensitivity(ctx))
        applyLock()
        if (bench == null) {
            meshForPosition = -2  // re-evaluate on the next frame
            checkMesh()
        }
    }

    private var playOrder: Array<String> = emptyArray()
    private var meshForPosition = -2
    private var appliedMesh: MeshSizes.Size? = null

    /** Applies the grid for the current preset whenever the playlist position changes. */
    private fun checkMesh() {
        if (pm == 0L || bench != null) return
        val pos = ProjectMNative.playlistPosition(pm)
        if (pos == meshForPosition) return
        meshForPosition = pos
        val path = playOrder.getOrNull(pos) ?: return
        val size = MeshSizes.forPreset(ctx, path)
        if (size != appliedMesh) applyMesh(size)
    }

    private fun applyMesh(size: MeshSizes.Size) {
        appliedMesh = size
        ProjectMNative.setMeshSize(pm, size.w, size.h)
        WallpaperStatus.meshLabel = size.label
    }

    // ---------- mesh benchmark (Diagnostics) ----------

    /**
     * Cycles through [MeshSizes.all] on the current (locked) preset while the wallpaper is
     * live, measuring the render thread's CPU time per frame and the whole process's CPU use.
     */
    private class Bench {
        var step = 0
        var phaseStart = 0L      // elapsedRealtime when the current size was applied
        var measuring = false
        var cpuNs = 0L
        var frames = 0
        var wallStart = 0L
        var procTicksStart = 0L
        val results = StringBuilder()
        var presets: List<Pair<String, Int>> = emptyList()
        var presetIndex = 0
        var header = ""
    }

    private var bench: Bench? = null

    /**
     * Measures every mesh size on three presets chosen by their per-vertex ("per_pixel_")
     * equation line count: the heaviest, a median one among those that have such lines, and
     * one without any. Also reports how the line counts are distributed over all presets.
     * The play order is rebuilt afterwards.
     */
    fun startMeshBenchmark() {
        WallpaperStatus.meshBenchmark = "Scanning presets for per-vertex equations..."
        Thread {
            val counted = PresetLibrary.playableFiles(ctx).map { f ->
                val n = try {
                    java.io.File(f).useLines { lines -> lines.count { it.trimStart().startsWith("per_pixel_") } }
                } catch (e: Exception) {
                    0
                }
                f to n
            }.sortedBy { it.second }
            if (counted.isEmpty()) return@Thread
            val withLines = counted.filter { it.second > 0 }
            val picks = listOfNotNull(
                counted.last(),
                withLines.getOrNull(withLines.size / 2),
                counted.firstOrNull { it.second == 0 },
            ).distinct()
            fun pct(p: Double) = counted[((counted.size - 1) * p).toInt()].second
            val stats = "Presets: ${counted.size}, without per_pixel: ${counted.size - withLines.size}\n" +
                "per_pixel lines  median ${pct(0.5)}  p75 ${pct(0.75)}  p90 ${pct(0.9)}  max ${counted.last().second}\n"
            gl.post {
                if (pm == 0L) return@post
                bench = Bench().apply {
                    presets = picks
                    header = stats
                }
                startBenchPreset()
                WallpaperStatus.meshBenchmark = stats + "Waiting: play music and go to the home screen."
            }
        }.start()
    }

    /** projectM's own timed / drop switching: off while locked, idle or benchmarking. */
    private fun applyLock() {
        if (pm != 0L) ProjectMNative.setPresetLocked(pm, locked || idle || bench != null)
    }

    private fun startBenchPreset() {
        val b = bench ?: return
        val (path, lines) = b.presets[b.presetIndex]
        ProjectMNative.setPresets(pm, arrayOf(path), true)
        ProjectMNative.setPresetLocked(pm, true)
        afterPresetSwitch()
        b.results.append("\n[${path.substringAfterLast('/').removeSuffix(".milk")}]  $lines per_pixel lines\n")
    }

    private fun benchTick(now: Long, frameCpuNs: Long) {
        val b = bench ?: return
        val sizes = MeshSizes.all
        if (b.phaseStart == 0L) {
            applyMesh(sizes[b.step])
            b.phaseStart = now
            b.measuring = false
            WallpaperStatus.meshBenchmark = b.header +
                "Running preset ${b.presetIndex + 1}/${b.presets.size}, size ${b.step + 1}/${sizes.size}\n" + b.results
            return
        }
        if (!b.measuring) {
            if (now - b.phaseStart < BENCH_SETTLE_MS) return
            b.measuring = true
            b.cpuNs = 0
            b.frames = 0
            b.wallStart = now
            b.procTicksStart = processCpuTicks()
            return
        }
        b.cpuNs += frameCpuNs
        b.frames++
        if (now - b.wallStart < BENCH_MEASURE_MS) return
        val wallMs = (now - b.wallStart).toDouble()
        val perFrameMs = b.cpuNs / 1e6 / b.frames
        val threadPct = b.cpuNs / 1e6 / wallMs * 100
        val procPct = (processCpuTicks() - b.procTicksStart) * 1000.0 / CLK_TCK / wallMs * 100
        val fps = b.frames * 1000.0 / wallMs
        val size = sizes[b.step]
        val line = String.format(
            java.util.Locale.US, "%-7s %5d pts %6.2f ms (%4.1f%%) app %5.1f%% %4.1f fps\n",
            size.label, size.points, perFrameMs, threadPct, procPct, fps,
        )
        b.results.append(line)
        Log.i(TAG, "mesh bench ${b.presetIndex} $line".trimEnd())
        b.step++
        b.phaseStart = 0L
        if (b.step >= sizes.size) {
            b.step = 0
            b.presetIndex++
            if (b.presetIndex < b.presets.size) {
                startBenchPreset()
                return
            }
            bench = null
            WallpaperStatus.meshBenchmark = "Done.\n" + b.header +
                "Columns: render CPU per frame (share of one core), whole app (share of one core), fps\n" + b.results
            applySettingsNow()
            loadPlayOrder(true)
            afterPresetSwitch()
        }
    }

    /** utime + stime of this process, in clock ticks. */
    private fun processCpuTicks(): Long = try {
        val f = java.io.File("/proc/self/stat").readText().substringAfterLast(')').trim().split(' ')
        f[11].toLong() + f[12].toLong()
    } catch (e: Exception) {
        0L
    }

    fun reloadPresets() = gl.post {
        if (pm == 0L) return@post
        loadPlayOrder(!live)
        afterPresetSwitch()
    }

    /**
     * Loads the category-balanced play order into projectM. It repeats presets, so the
     * shown count is the number of distinct presets.
     */
    private fun loadPlayOrder(hardCut: Boolean) {
        val order = PresetLibrary.playOrder(ctx)
        playOrder = order
        meshForPosition = -2
        ProjectMNative.setPresets(pm, order, hardCut)
        checkMesh()
        WallpaperStatus.presetCount = order.toSet().size
    }

    /** When frozen, a switch must show up immediately as the new frozen image. */
    private fun afterPresetSwitch() {
        if (!live) {
            freezeValid = false
            presentFrozen()
        }
        publishPreset()
    }

    private fun publishPreset() {
        if (pm == 0L) return
        val p = ProjectMNative.currentPreset(pm)
        WallpaperStatus.currentPreset = p
        if (p != lastPublishedPreset) {
            lastPublishedPreset = p
            presetStartedAt = SystemClock.elapsedRealtime()
            darkChecks = 0
            resetStillness()
            main.post { onPresetChanged(p) }
        }
    }

    fun release() {
        runOnGlAndWait {
            stopLoop()
            if (pm != 0L) {
                ProjectMNative.destroy(pm)
                pm = 0L
            }
            if (freezeTex != 0) GLES30.glDeleteTextures(1, intArrayOf(freezeTex), 0)
            if (scaleTex != 0) GLES30.glDeleteTextures(1, intArrayOf(scaleTex), 0)
            scaleTex = 0
            if (blitProgram != 0) GLES30.glDeleteProgram(blitProgram)
            if (blitVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(blitVao), 0)
            overlay.release()
            if (thumbFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(thumbFbo), 0)
            if (thumbTex != 0) GLES30.glDeleteTextures(1, intArrayOf(thumbTex), 0)
            destroyWindowSurface()
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (idleSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, idleSurface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
            }
            display = EGL14.EGL_NO_DISPLAY
            context = EGL14.EGL_NO_CONTEXT
        }
        thread.quitSafely()
        thumbExecutor.shutdown()
    }

    // ---------------- GL thread ----------------

    private fun startLoop() {
        if (loopRunning) return
        loopRunning = true
        val c = choreographer ?: Choreographer.getInstance().also { choreographer = it }
        c.postFrameCallback(frameCallback)
    }

    private fun stopLoop() {
        loopRunning = false
        choreographer?.removeFrameCallback(frameCallback)
    }

    /** Runs on every display vsync while live; renders at the chosen fps (30 or 60). */
    private fun onVsync(frameTimeNanos: Long) {
        if (!loopRunning) return
        if (!live || !visible || windowSurface == EGL14.EGL_NO_SURFACE || pm == 0L) {
            loopRunning = false
            return
        }
        val fps = if (thermalCap || idle) minOf(targetFps, 30) else targetFps
        val interval = 1_000_000_000L / fps
        // 2 ms slack so a 120 Hz / 60 Hz display does not skip an extra vsync.
        if (frameTimeNanos - lastRenderNs >= interval - 2_000_000L) {
            lastRenderNs = frameTimeNanos
            val now = SystemClock.elapsedRealtime()
            val cpuStart = if (bench != null) Debug.threadCpuTimeNanos() else 0L
            renderProjectM(copyToFreeze = false)
            // In silence many presets fade out; the idle check below handles that instead.
            if (autoSkipDark && !idle) checkDark(now)
            if (idle) checkStill(now)
            overlay.draw(width, height, withRipples = true)
            swap()
            WallpaperStatus.liveFrames++
            if (bench != null) benchTick(now, Debug.threadCpuTimeNanos() - cpuStart)
            countFps(now)
            if (now - lastPresetPoll > 1000) {
                lastPresetPoll = now
                publishPreset()
            }
        }
        choreographer?.postFrameCallback(frameCallback)
    }

    /** Brightest channel (0..255) among 9 sample points of the current frame. */
    private fun sampleMaxLuma(): Int {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        var maxLuma = 0
        for (fx in floatArrayOf(0.25f, 0.5f, 0.75f)) for (fy in floatArrayOf(0.25f, 0.5f, 0.75f)) {
            pixel.clear()
            GLES30.glReadPixels((width * fx).toInt(), (height * fy).toInt(), 1, 1,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel)
            val r = pixel.get(0).toInt() and 0xFF
            val g = pixel.get(1).toInt() and 0xFF
            val b = pixel.get(2).toInt() and 0xFF
            maxLuma = maxOf(maxLuma, maxOf(r, g, b))
        }
        return maxLuma
    }

    /**
     * Once a second, samples 9 pixels of the rendered frame. If the preset stays (almost)
     * completely black for 6 s after its first 4 s, it is skipped.
     */
    private fun checkDark(now: Long) {
        if (locked || now - lastDarkCheck < 1000 || now - presetStartedAt < 4000) return
        lastDarkCheck = now
        val maxLuma = sampleMaxLuma()
        darkChecks = if (maxLuma < DARK_THRESHOLD) darkChecks + 1 else 0
        if (darkChecks >= DARK_CHECKS_TO_SKIP) {
            darkChecks = 0
            Log.i(TAG, "Skipping dark preset: " + WallpaperStatus.currentPreset)
            WallpaperStatus.darkSkips++
            ProjectMNative.nextPreset(pm, false)
            publishPreset()
        }
    }

    private fun resetStillness() {
        stillChecks = 0
        stillSampleValid = false
    }

    /**
     * Idle only. Once a second, samples a grid of pixels and compares it with the previous
     * sample. After the image has settled (3 s after music stopped, 4 s after a preset change),
     * 5 consecutive (almost) unchanged or black samples mean the preset does not move without
     * music: switch to the next one with a normal blend. At most 3 tries per silence, never
     * when the preset is locked or was picked by hand during this silence.
     */
    private fun checkStill(now: Long) {
        if (locked || idleUserPicked || idleSkipAttempts >= IDLE_MAX_SKIPS) return
        if (now - lastStillCheck < 1000) return
        lastStillCheck = now
        if (now - idleSince < 3000 || now - presetStartedAt < 4000) {
            stillSampleValid = false
            return
        }
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        var diff = 0L
        var maxLuma = 0
        var i = 0
        for (gy in 0 until STILL_POINTS_Y) for (gx in 0 until STILL_POINTS_X) {
            pixel.clear()
            GLES30.glReadPixels(
                (width * (gx + 0.5f) / STILL_POINTS_X).toInt(), (height * (gy + 0.5f) / STILL_POINTS_Y).toInt(),
                1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel,
            )
            for (c in 0 until 3) {
                val v = pixel.get(c).toInt() and 0xFF
                maxLuma = maxOf(maxLuma, v)
                diff += Math.abs(v - stillSample[i])
                stillSample[i++] = v
            }
        }
        val hadPrevious = stillSampleValid
        stillSampleValid = true
        if (!hadPrevious) return
        val meanDiff = diff.toFloat() / stillSample.size
        val dark = maxLuma < DARK_THRESHOLD
        stillChecks = if (dark || meanDiff < STILL_MEAN_DIFF) stillChecks + 1 else 0
        if (stillChecks >= STILL_CHECKS_TO_SKIP) {
            idleSkipAttempts++
            WallpaperStatus.idleSkips++
            Log.i(TAG, "Idle: replacing still preset (diff %.2f, dark %b, try %d): %s"
                .format(meanDiff, dark, idleSkipAttempts, WallpaperStatus.currentPreset))
            ProjectMNative.nextPreset(pm, false)
            resetStillness()
            publishPreset()
        }
    }

    private fun freezeNow() {
        if (windowSurface == EGL14.EGL_NO_SURFACE || pm == 0L) return
        renderProjectM(copyToFreeze = true)
        overlay.clearTouches()
        overlay.draw(width, height, withRipples = false)
        swap()
    }

    /**
     * Shows the frozen image: the saved copy if it fits, otherwise one freshly rendered frame.
     * While invisible (app in front) a new frozen frame is still prepared — copied to the
     * freeze texture and the app's thumbnail — but not swapped to the screen.
     */
    private fun presentFrozen() {
        if (live || windowSurface == EGL14.EGL_NO_SURFACE || pm == 0L) return
        val haveCopy = freezeValid && freezeW == width && freezeH == height
        if (!visible && haveCopy) return
        if (haveCopy) {
            drawFreezeTexture(0, width, height)
        } else {
            // A freshly loaded preset starts almost black (MilkDrop builds the image through
            // feedback), so let it run ~1 s off-screen before taking the frozen frame.
            // Without audio some presets stay black; try a few others for the frozen image.
            var attempt = 0
            while (true) {
                repeat(WARMUP_FRAMES) { renderProjectM(copyToFreeze = false) }
                renderProjectM(copyToFreeze = false)
                if (!autoSkipDark || locked || attempt >= 4 || sampleMaxLuma() >= DARK_THRESHOLD) break
                attempt++
                WallpaperStatus.darkSkips++
                ProjectMNative.nextPreset(pm, true)
            }
            copyFramebufferToFreezeTexture()
        }
        overlay.draw(width, height, withRipples = false)
        if (visible) swap()
        publishPreset()
    }

    // ---------- render resolution ----------
    // projectM 4.1 always draws its final image to the window (framebuffer 0). At a reduced
    // render scale it draws into the lower-left pmWidth x pmHeight of the window; that area is
    // copied into [scaleTex] and stretched over the whole window (linear filtering).

    private var renderScale = 1f
    private var scaleTex = 0
    private var scaleTexW = 0
    private var scaleTexH = 0

    private fun scaled(v: Int) = maxOf(1, Math.round(v * renderScale))

    private fun updatePmSize() {
        if (pm == 0L || width <= 0 || height <= 0) return
        val w = scaled(width)
        val h = scaled(height)
        if (w == pmWidth && h == pmHeight) return
        ProjectMNative.resize(pm, w, h)
        pmWidth = w
        pmHeight = h
        // The frozen copy no longer matches what projectM draws; rebuild it on the next freeze.
        freezeValid = false
    }

    private fun upscaleToWindow() {
        if (scaleTex == 0 || scaleTexW != pmWidth || scaleTexH != pmHeight) {
            if (scaleTex == 0) {
                val t = IntArray(1)
                GLES30.glGenTextures(1, t, 0)
                scaleTex = t[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scaleTex)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, pmWidth, pmHeight, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            scaleTexW = pmWidth
            scaleTexH = pmHeight
        }
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scaleTex)
        GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 0, 0, pmWidth, pmHeight)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        drawTexture(scaleTex, 0, width, height)
    }

    private fun renderProjectM(copyToFreeze: Boolean) {
        checkMesh()
        val seq = probe.waveSeq
        if (seq != lastWaveSeq) {
            lastWaveSeq = seq
            val n = probe.copyWave(wave)
            if (n > 0) ProjectMNative.addPcmU8Mono(pm, wave, n)
        }
        val pulse = overlay.takePulse(pulseBuf)
        if (pulse > 0) ProjectMNative.addPcmU8Mono(pm, pulseBuf, pulse)
        ProjectMNative.renderFrame(pm)
        if (pmWidth != width || pmHeight != height) upscaleToWindow()
        if (copyToFreeze) copyFramebufferToFreezeTexture()
    }

    private fun copyFramebufferToFreezeTexture() {
        if (freezeTex == 0 || freezeW != width || freezeH != height) {
            if (freezeTex == 0) {
                val t = IntArray(1)
                GLES30.glGenTextures(1, t, 0)
                freezeTex = t[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, freezeTex)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, width, height, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            freezeW = width
            freezeH = height
        }
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, freezeTex)
        GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        freezeValid = true
        captureThumbnail()
    }

    private var thumbFbo = 0
    private var thumbTex = 0
    private var thumbW = 0
    private var thumbH = 0
    private val thumbExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Saves a small copy of the frozen frame for the app's Home card. */
    private fun captureThumbnail() {
        val tw = (width / 4).coerceAtLeast(1)
        val th = (height / 4).coerceAtLeast(1)
        if (thumbFbo == 0 || tw != thumbW || th != thumbH) {
            if (thumbFbo == 0) {
                val ids = IntArray(1)
                GLES30.glGenFramebuffers(1, ids, 0); thumbFbo = ids[0]
                GLES30.glGenTextures(1, ids, 0); thumbTex = ids[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, thumbTex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, tw, th, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, thumbFbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D, thumbTex, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            thumbW = tw
            thumbH = th
        }
        drawFreezeTexture(thumbFbo, tw, th)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, thumbFbo)
        val buf = java.nio.ByteBuffer.allocateDirect(tw * th * 4)
        GLES30.glReadPixels(0, 0, tw, th, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        val file = WallpaperStatus.thumbnailFile(ctx)
        thumbExecutor.execute {
            try {
                buf.rewind()
                val raw = android.graphics.Bitmap.createBitmap(tw, th, android.graphics.Bitmap.Config.ARGB_8888)
                raw.copyPixelsFromBuffer(buf)
                // GL rows are bottom-up.
                val m = android.graphics.Matrix().apply { preScale(1f, -1f) }
                val bmp = android.graphics.Bitmap.createBitmap(raw, 0, 0, tw, th, m, false)
                val tmp = java.io.File(file.path + ".tmp")
                tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                tmp.renameTo(file)
                WallpaperStatus.thumbnailVersion++
            } catch (t: Throwable) {
                Log.w(TAG, "thumbnail: $t")
            }
        }
    }

    private fun drawFreezeTexture(fbo: Int, vw: Int, vh: Int) = drawTexture(freezeTex, fbo, vw, vh)

    private fun drawTexture(tex: Int, fbo: Int, vw: Int, vh: Int) {
        if (blitProgram == 0) {
            blitProgram = buildProgram(BLIT_VS, BLIT_FS)
            val v = IntArray(1)
            GLES30.glGenVertexArrays(1, v, 0)
            blitVao = v[0]
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, vw, vh)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glUseProgram(blitProgram)
        GLES30.glBindVertexArray(blitVao)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(blitProgram, "tex"), 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glUseProgram(0)
    }

    private fun ensureProjectM() {
        if (pm != 0L || width <= 0 || height <= 0) return
        try {
            WallpaperStatus.state = "installing presets"
            PresetInstaller.ensure(ctx)
            pm = ProjectMNative.create(
                emptyArray(),
                PresetInstaller.textureDir(ctx).absolutePath,
                scaled(width), scaled(height),
                Prefs.presetDurationSec(ctx).toDouble(), SOFT_CUT_SECONDS,
            )
        } catch (t: Throwable) {
            fail("projectM init: ${t.javaClass.simpleName}: ${t.message}")
            return
        }
        if (pm == 0L) {
            fail("projectm_create() returned null")
            return
        }
        pmWidth = scaled(width)
        pmHeight = scaled(height)
        loadPlayOrder(true)
        applySettingsNow()
        WallpaperStatus.state = if (live) "LIVE" else "FROZEN"
    }

    private fun initEgl(): Boolean {
        if (context != EGL14.EGL_NO_CONTEXT) return true
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            fail("eglInitialize failed")
            return false
        }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] == 0) {
            fail("No OpenGL ES 3 EGL config")
            return false
        }
        config = configs[0]
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        if (context == EGL14.EGL_NO_CONTEXT) {
            fail("eglCreateContext (ES3) failed")
            return false
        }
        // 1x1 surface keeps the context current while no window surface exists.
        idleSurface = EGL14.eglCreatePbufferSurface(
            display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        makeCurrent(idleSurface)
        WallpaperStatus.glRenderer = (GLES30.glGetString(GLES30.GL_RENDERER) ?: "?") +
            " / " + (GLES30.glGetString(GLES30.GL_VERSION) ?: "?")
        return true
    }

    private fun makeCurrent(surface: EGLSurface) {
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            fail("eglMakeCurrent: 0x" + Integer.toHexString(EGL14.eglGetError()))
        }
    }

    private fun destroyWindowSurface() {
        if (windowSurface == EGL14.EGL_NO_SURFACE) return
        makeCurrent(idleSurface)
        EGL14.eglDestroySurface(display, windowSurface)
        windowSurface = EGL14.EGL_NO_SURFACE
    }

    private fun swap() {
        if (!EGL14.eglSwapBuffers(display, windowSurface)) {
            val err = EGL14.eglGetError()
            if (err != EGL14.EGL_SUCCESS) Log.w(TAG, "eglSwapBuffers: 0x" + Integer.toHexString(err))
        }
    }

    private fun countFps(now: Long) {
        frames++
        if (now - fpsWindowStart >= 1000) {
            WallpaperStatus.fps = frames
            frames = 0
            fpsWindowStart = now
        }
    }

    private fun fail(msg: String) {
        Log.e(TAG, msg)
        WallpaperStatus.lastError = msg
    }

    private fun runOnGlAndWait(block: () -> Unit) {
        if (Thread.currentThread() == thread) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        val posted = gl.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        if (posted) latch.await(2, TimeUnit.SECONDS)
    }

    private fun buildProgram(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) fail("shader: " + GLES30.glGetShaderInfoLog(s))
            return s
        }
        val p = GLES30.glCreateProgram()
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
        return p
    }

    companion object {
        const val BENCH_SETTLE_MS = 3000L
        const val BENCH_MEASURE_MS = 8000L
        val CLK_TCK = android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).coerceAtLeast(1)
        private const val TAG = "GlRenderer"
        private const val DARK_THRESHOLD = 10        // max channel value 0..255
        private const val DARK_CHECKS_TO_SKIP = 6     // seconds
        private const val STILL_POINTS_X = 4
        private const val STILL_POINTS_Y = 8
        private const val STILL_MEAN_DIFF = 1.5f      // mean change per channel 0..255, per second
        private const val STILL_CHECKS_TO_SKIP = 5    // seconds
        private const val IDLE_MAX_SKIPS = 3
        private const val SOFT_CUT_SECONDS = 3.0
        private const val WARMUP_FRAMES = 30
        private const val HARD_CUT_SENSITIVITY = 2.0f // projectM default

        private const val BLIT_VS = """#version 300 es
out vec2 uv;
void main() {
    vec2 p = vec2(float((gl_VertexID & 1) * 2 - 1), float((gl_VertexID >> 1) * 2 - 1));
    uv = p * 0.5 + 0.5;
    gl_Position = vec4(p, 0.0, 1.0);
}"""

        private const val BLIT_FS = """#version 300 es
precision mediump float;
in vec2 uv;
uniform sampler2D tex;
out vec4 color;
void main() { color = texture(tex, uv); }"""
    }
}
