package com.avshalom.milkdropwallpaper

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface

/**
 * Live preview of the wallpaper's current preset inside the app (Home card).
 *
 * A second projectM instance that only mirrors the wallpaper: it shows whatever preset the
 * wallpaper has (WallpaperStatus.currentPreset) and never switches on its own. It runs only
 * while the app is in front and the wallpaper animates (music, or "keep moving" in silence);
 * the wallpaper itself is frozen then, so only one instance renders at a time. It renders at
 * the wallpaper's rate (the fps setting; 30 in silence), not at every display vsync: MilkDrop
 * motion is per frame, so a 120 Hz preview would move up to 4x faster than the wallpaper.
 */
class PreviewRenderer(
    private val ctx: Context,
    private val surface: Surface,
    w: Int,
    h: Int,
    /** Called on the main thread once the first warmed-up frame is on screen. */
    private val onShown: () -> Unit,
) {

    private val thread = HandlerThread("preview-gl").apply { start() }
    private val gl = Handler(thread.looper)
    private val main = Handler(android.os.Looper.getMainLooper())
    private val probe = AudioProbe()
    private val wave = ByteArray(1024)
    private var lastWaveSeq = -1L

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var pm = 0L
    private var width = w
    private var height = h
    private var shownPreset = ""
    private var running = false
    private var firstFrame = false
    private var lastRenderNs = 0L

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val target = Prefs.fps(ctx)
            val fps = if (WallpaperStatus.playing) target else minOf(target, 30)
            // 2 ms slack so a 120 Hz / 60 Hz display does not skip an extra vsync.
            if (frameTimeNanos - lastRenderNs >= 1_000_000_000L / fps - 2_000_000L) {
                lastRenderNs = frameTimeNanos
                drawFrame()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        gl.post {
            if (!initEgl()) return@post
            val preset = WallpaperStatus.currentPreset
            pm = try {
                ProjectMNative.create(
                    if (preset.endsWith(".milk")) arrayOf(preset) else emptyArray(),
                    PresetInstaller.textureDir(ctx).absolutePath,
                    width, height,
                    3600.0, SOFT_CUT_SECONDS,
                )
            } catch (t: Throwable) {
                Log.w(TAG, "projectM init", t)
                0L
            }
            if (pm == 0L) return@post
            shownPreset = preset
            // Mirror only: no timed switches, no hard cuts.
            ProjectMNative.setPresetLocked(pm, true)
            ProjectMNative.setHardCut(pm, false, 3600.0, 2.0f)
            ProjectMNative.setFps(pm, Prefs.fps(ctx))
            applyMesh(preset)
            // A freshly loaded preset starts almost black and builds its image over the first
            // frames; run those off-screen (no swap) so the preview does not flicker in.
            repeat(WARMUP_FRAMES) { ProjectMNative.renderFrame(pm) }
            probe.start()
            running = true
            firstFrame = true
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    fun resize(w: Int, h: Int) = gl.post {
        width = w
        height = h
        if (pm != 0L) ProjectMNative.resize(pm, w, h)
    }

    /** Stops rendering and frees everything; blocks until done so the surface can go away. */
    fun release() {
        val done = Object()
        var finished = false
        gl.post {
            running = false
            Choreographer.getInstance().removeFrameCallback(frame)
            probe.stop()
            if (pm != 0L) {
                ProjectMNative.destroy(pm)
                pm = 0L
            }
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglReleaseThread()
            }
            synchronized(done) {
                finished = true
                done.notifyAll()
            }
        }
        synchronized(done) {
            val until = System.currentTimeMillis() + 1000
            while (!finished && System.currentTimeMillis() < until) done.wait(100)
        }
        thread.quitSafely()
    }

    private fun drawFrame() {
        if (pm == 0L) return
        val preset = WallpaperStatus.currentPreset
        if (preset != shownPreset && preset.endsWith(".milk")) {
            shownPreset = preset
            ProjectMNative.setPresets(pm, arrayOf(preset), false)
            applyMesh(preset)
        }
        val seq = probe.waveSeq
        if (seq != lastWaveSeq) {
            lastWaveSeq = seq
            val n = probe.copyWave(wave)
            if (n > 0) ProjectMNative.addPcmU8Mono(pm, wave, n)
        }
        ProjectMNative.renderFrame(pm)
        EGL14.eglSwapBuffers(display, eglSurface)
        if (firstFrame) {
            firstFrame = false
            main.post(onShown)
        }
    }

    private fun applyMesh(preset: String) {
        if (pm == 0L || !preset.endsWith(".milk")) return
        MeshSizes.forPreset(ctx, preset).let { ProjectMNative.setMeshSize(pm, it.w, it.h) }
    }

    private fun initEgl(): Boolean {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return false
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] == 0) return false
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        if (context == EGL14.EGL_NO_CONTEXT) return false
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)
    }

    private companion object {
        const val TAG = "preview"
        const val SOFT_CUT_SECONDS = 1.5
        const val WARMUP_FRAMES = 30
    }
}
