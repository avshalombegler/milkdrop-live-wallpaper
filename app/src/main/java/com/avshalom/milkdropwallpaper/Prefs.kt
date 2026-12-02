package com.avshalom.milkdropwallpaper

import android.content.Context

/** Per-app allowlist. Stored as a "blocked" set so newly found apps are allowed by default. */
object Prefs {
    private const val FILE = "settings"
    private const val KEY_BLOCKED = "blocked_packages"
    private const val KEY_SEEN = "seen_packages"
    private const val KEY_OVERLAY = "debug_overlay"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun blocked(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_BLOCKED, emptySet())!!.toSet()

    fun setAllowed(ctx: Context, pkg: String, allowed: Boolean) {
        val set = blocked(ctx).toMutableSet()
        if (allowed) set.remove(pkg) else set.add(pkg)
        sp(ctx).edit().putStringSet(KEY_BLOCKED, set).apply()
    }

    fun seen(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_SEEN, emptySet())!!.toSet()

    fun markSeen(ctx: Context, pkg: String) {
        val s = seen(ctx)
        if (pkg !in s) sp(ctx).edit().putStringSet(KEY_SEEN, s + pkg).apply()
    }

    fun register(ctx: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp(ctx).registerOnSharedPreferenceChangeListener(l)

    fun unregister(ctx: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp(ctx).unregisterOnSharedPreferenceChangeListener(l)

    private const val KEY_DURATION = "preset_duration_sec"
    private const val KEY_FAVORITES_ONLY = "favorites_only"
    private const val KEY_DISABLED_CATEGORIES = "disabled_categories"
    private const val KEY_SWITCH_ON_TRACK = "switch_on_new_track"

    fun presetDurationSec(ctx: Context): Int = sp(ctx).getInt(KEY_DURATION, 30)
    fun setPresetDurationSec(ctx: Context, v: Int) = sp(ctx).edit().putInt(KEY_DURATION, v).apply()

    fun favoritesOnly(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_FAVORITES_ONLY, false)
    fun setFavoritesOnly(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(KEY_FAVORITES_ONLY, v).apply()

    fun disabledCategories(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_DISABLED_CATEGORIES, emptySet())!!.toSet()

    fun setCategoryEnabled(ctx: Context, category: String, enabled: Boolean) {
        val set = disabledCategories(ctx).toMutableSet()
        if (enabled) set.remove(category) else set.add(category)
        sp(ctx).edit().putStringSet(KEY_DISABLED_CATEGORIES, set).apply()
    }

    fun switchOnNewTrack(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_SWITCH_ON_TRACK, false)
    fun setSwitchOnNewTrack(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean(KEY_SWITCH_ON_TRACK, v).apply()

    fun debugOverlay(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_OVERLAY, true)

    fun setDebugOverlay(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(KEY_OVERLAY, on).apply()
    }
}
