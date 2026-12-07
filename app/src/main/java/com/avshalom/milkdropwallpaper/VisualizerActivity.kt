package com.avshalom.milkdropwallpaper

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Full-screen view of the live wallpaper. The window is transparent and shows the
 * wallpaper behind it, so no second projectM instance is needed: the wallpaper engine
 * simply becomes visible and animates. A tap closes it; a horizontal swipe switches preset
 * instantly (finger right-to-left = next, in every language, like the home buttons).
 *
 * The wallpaper needs a moment to wake up and draw after becoming visible; until then the
 * screen would be black. A snapshot of the in-app preview (or the frozen thumbnail) covers
 * that moment and fades out once the opening transition has ended (the app is no longer
 * behind it) and the wallpaper has drawn a few frames.
 */
class VisualizerActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var cover: ImageView? = null
    private var startFrames = 0L
    private var startedAt = 0L
    /** The app stays visible under this window until the opening transition ends. */
    @Volatile private var entered = false
    private var smooth = false

    private val waitForWallpaper = object : Runnable {
        override fun run() {
            val c = cover ?: return
            val drawn = WallpaperStatus.liveFrames - startFrames >= FRAMES_BEFORE_REVEAL
            val timedOut = SystemClock.uptimeMillis() - startedAt > MAX_COVER_MS
            if ((entered && drawn) || timedOut) {
                c.animate().alpha(0f).setDuration(if (smooth) SMOOTH_FADE_MS else CUT_FADE_MS).withEndAction {
                    (c.parent as? FrameLayout)?.removeView(c)
                    cover = null
                }.start()
            } else {
                handler.postDelayed(this, 16)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        smooth = intent.getBooleanExtra(EXTRA_SMOOTH, false)
        if (Build.VERSION.SDK_INT >= 34) {
            if (smooth) {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, R.anim.hold)
            } else {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.none, R.anim.none)
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this).apply {
            setOnTouchListener { _, e ->
                onTouch(e)
                true
            }
        }
        val snapshot = WallpaperStatus.previewSnapshot.also { WallpaperStatus.previewSnapshot = null }
            ?: WallpaperStatus.thumbnailFile(this).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        if (snapshot != null) {
            cover = ImageView(this).apply {
                setImageBitmap(snapshot)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            root.addView(cover, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        setContentView(root)
        startFrames = WallpaperStatus.liveFrames
        startedAt = SystemClock.uptimeMillis()
        if (cover != null) handler.post(waitForWallpaper)
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        entered = true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var moved = false

    /** Tap (no movement) closes; a mostly horizontal swipe of [SWIPE_DP] or more switches preset. */
    private fun onTouch(e: MotionEvent) {
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) moved = true
            }
            MotionEvent.ACTION_UP -> {
                val dx = e.x - downX
                val dy = e.y - downY
                val minSwipe = SWIPE_DP * resources.displayMetrics.density
                when {
                    !moved -> close()
                    Math.abs(dx) >= minSwipe && Math.abs(dx) > 1.5f * Math.abs(dy) ->
                        WallpaperCommands.send(
                            if (dx < 0) WallpaperCommands.Cmd.NEXT_PRESET_CUT else WallpaperCommands.Cmd.PREVIOUS_PRESET_CUT,
                        )
                    // Short or vertical movement: ignored, so the view never closes by accident.
                }
            }
        }
    }

    private fun close() {
        finish()
        // Works on every version for closing (the Android 14 close override was ignored on HyperOS 4).
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    companion object {
        /** Boolean: fade in (experimental) instead of a direct cut. */
        const val EXTRA_SMOOTH = "smooth"
        private const val FRAMES_BEFORE_REVEAL = 3
        /** Minimum horizontal travel for a preset swipe. */
        private const val SWIPE_DP = 60f
        private const val MAX_COVER_MS = 2000L
        // Cross-fade from the snapshot to the live wallpaper.
        private const val SMOOTH_FADE_MS = 450L
        // With a cut the snapshot only bridges a few frames; hide it quickly.
        private const val CUT_FADE_MS = 120L
    }
}
