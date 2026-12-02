package com.avshalom.milkdropwallpaper

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/**
 * Event-driven "is an allowed app playing?" watcher.
 * Reacts immediately to play/pause through MediaController callbacks, so the wallpaper
 * can freeze on the exact last frame. A slow safety poll catches missed events.
 */
class PlaybackWatcher(
    private val ctx: Context,
    private val onChange: (PlaybackMonitor.Decision) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val monitor = PlaybackMonitor(ctx)
    private val sessionManager = ctx.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(ctx, MediaListenerService::class.java)
    private val controllers = mutableListOf<MediaController>()
    private var usingSessions = false
    private var started = false
    private var last: PlaybackMonitor.Decision? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = evaluate()
        override fun onSessionDestroyed() = evaluate()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        rebind(list ?: emptyList())
        evaluate()
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> evaluate() }

    private val poll = object : Runnable {
        override fun run() {
            evaluate()
            handler.postDelayed(this, if (usingSessions) 5000L else 1000L)
        }
    }

    fun start() {
        if (started) return
        started = true
        usingSessions = false
        if (monitor.hasNotificationAccess()) {
            try {
                sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
                rebind(sessionManager.getActiveSessions(listenerComponent))
                usingSessions = true
            } catch (_: SecurityException) {
            }
        }
        Prefs.register(ctx, prefsListener)
        last = null
        evaluate()
        handler.postDelayed(poll, 1000)
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(poll)
        try {
            sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Exception) {
        }
        unbindAll()
        Prefs.unregister(ctx, prefsListener)
    }

    private fun rebind(list: List<MediaController>) {
        unbindAll()
        for (c in list) {
            c.registerCallback(controllerCallback, handler)
            controllers.add(c)
        }
    }

    private fun unbindAll() {
        for (c in controllers) {
            try {
                c.unregisterCallback(controllerCallback)
            } catch (_: Exception) {
            }
        }
        controllers.clear()
    }

    private fun evaluate() {
        if (!started) return
        val d = monitor.decide()
        val prev = last
        if (prev == null || prev.playing != d.playing || prev.source != d.source) {
            last = d
            onChange(d)
        }
    }
}
