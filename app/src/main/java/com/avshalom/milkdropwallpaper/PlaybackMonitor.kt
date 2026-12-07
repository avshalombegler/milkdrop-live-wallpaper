package com.avshalom.milkdropwallpaper

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState

/** Answers "is an allowed app playing right now?" */
class PlaybackMonitor(private val ctx: Context) {

    data class Session(val pkg: String, val state: Int)

    data class Decision(
        val playing: Boolean,
        val source: String,
        val method: String,
    )

    private val listenerComponent = ComponentName(ctx, MediaListenerService::class.java)
    private val sessionManager = ctx.getSystemService(MediaSessionManager::class.java)
    private val audioManager = ctx.getSystemService(AudioManager::class.java)

    fun hasNotificationAccess(): Boolean =
        ctx.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(listenerComponent)

    /** Null when notification access is missing. */
    fun sessions(): List<Session>? {
        if (!hasNotificationAccess()) return null
        return try {
            sessionManager.getActiveSessions(listenerComponent).map {
                Session(it.packageName, it.playbackState?.state ?: PlaybackState.STATE_NONE)
            }
        } catch (e: SecurityException) {
            null
        }
    }

    fun isMusicActive(): Boolean = audioManager.isMusicActive

    fun decide(): Decision {
        val blocked = Prefs.blocked(ctx) + Prefs.hiddenApps(ctx)
        val sessions = sessions()
        if (sessions != null) {
            val playing = sessions.filter { it.state == PlaybackState.STATE_PLAYING }
            playing.forEach { Prefs.markSeen(ctx, it.pkg) }
            val allowed = playing.filter { it.pkg !in blocked }
            return when {
                allowed.isNotEmpty() ->
                    Decision(true, allowed.joinToString { it.pkg }, "media-session")
                playing.isNotEmpty() ->
                    Decision(false, "blocked: " + playing.joinToString { it.pkg }, "media-session")
                else -> Decision(false, "-", "media-session")
            }
        }
        // Fallback without notification access: cannot tell which app, only "something plays".
        val active = isMusicActive()
        return Decision(active, if (active) "unknown app" else "-", "isMusicActive")
    }

    enum class PlayerState { PLAYING, IGNORED, PAUSED, UNKNOWN_APP, NONE }

    /** What the home screen shows as the audio source. [pkg] is null for UNKNOWN_APP / NONE. */
    data class Player(val state: PlayerState, val pkg: String? = null)

    /**
     * The most relevant player right now: an allowed app playing, else an ignored app playing,
     * else an allowed app paused. Without notification access only "something plays" is known.
     */
    fun player(): Player {
        val sessions = sessions()
            ?: return Player(if (isMusicActive()) PlayerState.UNKNOWN_APP else PlayerState.NONE)
        val blocked = Prefs.blocked(ctx) + Prefs.hiddenApps(ctx)
        val playing = sessions.filter { it.state == PlaybackState.STATE_PLAYING }
        playing.firstOrNull { it.pkg !in blocked }?.let { return Player(PlayerState.PLAYING, it.pkg) }
        playing.firstOrNull()?.let { return Player(PlayerState.IGNORED, it.pkg) }
        sessions.firstOrNull { it.state == PlaybackState.STATE_PAUSED && it.pkg !in blocked }
            ?.let { return Player(PlayerState.PAUSED, it.pkg) }
        return Player(PlayerState.NONE)
    }

    companion object {
        fun stateName(state: Int): String = when (state) {
            PlaybackState.STATE_PLAYING -> "PLAYING"
            PlaybackState.STATE_PAUSED -> "PAUSED"
            PlaybackState.STATE_STOPPED -> "STOPPED"
            PlaybackState.STATE_BUFFERING -> "BUFFERING"
            PlaybackState.STATE_NONE -> "NONE"
            PlaybackState.STATE_ERROR -> "ERROR (idle/stale session)"
            PlaybackState.STATE_CONNECTING -> "CONNECTING"
            else -> "STATE_$state"
        }

        /** Installed apps that expose a MediaBrowserService, plus apps seen playing. */
        fun mediaApps(ctx: Context): List<Pair<String, String>> {
            val pm = ctx.packageManager
            @Suppress("DEPRECATION")
            val fromQuery = pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
                .map { it.serviceInfo.packageName }
            val all = (fromQuery + Prefs.seen(ctx)).distinct().filter { it != ctx.packageName }
            return all.map { pkg ->
                val label = try {
                    @Suppress("DEPRECATION")
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (e: Exception) {
                    pkg
                }
                pkg to label
            }.sortedBy { it.second.lowercase() }
        }
    }
}
