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

    /** Apps removed from the Apps list; they are also ignored by the wallpaper. */
    fun hiddenApps(ctx: Context): Set<String> = sp(ctx).getStringSet("hidden_apps", emptySet())!!.toSet()

    fun setAppHidden(ctx: Context, pkg: String, hidden: Boolean) {
        val s = hiddenApps(ctx).toMutableSet()
        if (hidden) s.add(pkg) else s.remove(pkg)
        sp(ctx).edit().putStringSet("hidden_apps", s).apply()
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

    // --- app appearance (the app's own screens, not the wallpaper or widgets)
    const val THEME_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2
    fun themeMode(ctx: Context): Int = sp(ctx).getInt("theme_mode", THEME_SYSTEM)
    fun setThemeMode(ctx: Context, v: Int) = sp(ctx).edit().putInt("theme_mode", v).apply()
    fun dynamicColor(ctx: Context): Boolean = sp(ctx).getBoolean("dynamic_color", true)
    fun setDynamicColor(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("dynamic_color", v).apply()

    // --- visual quality
    fun fps(ctx: Context): Int = sp(ctx).getInt("fps", 30)
    fun setFps(ctx: Context, v: Int) = sp(ctx).edit().putInt("fps", v).apply()

    /** Render resolution in percent of the screen (50, 75 or 100). */
    fun renderScale(ctx: Context): Int = sp(ctx).getInt("render_scale", 100)
    fun setRenderScale(ctx: Context, v: Int) = sp(ctx).edit().putInt("render_scale", v).apply()

    /** Fixed at projectM's default; the setting was removed (no visible benefit). */
    fun beatSensitivity(@Suppress("UNUSED_PARAMETER") ctx: Context): Float = 1.0f

    fun autoSkipDark(ctx: Context): Boolean = sp(ctx).getBoolean("auto_skip_dark", true)
    fun setAutoSkipDark(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("auto_skip_dark", v).apply()

    // --- battery & behavior
    fun animateOnLockScreen(ctx: Context): Boolean = sp(ctx).getBoolean("animate_lock_screen", true)
    fun setAnimateOnLockScreen(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("animate_lock_screen", v).apply()

    fun pauseInBatterySaver(ctx: Context): Boolean = sp(ctx).getBoolean("pause_battery_saver", true)
    fun setPauseInBatterySaver(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("pause_battery_saver", v).apply()

    /** 0 = never, otherwise pause below this battery percentage (ignored while charging). */
    fun lowBatteryPercent(ctx: Context): Int = sp(ctx).getInt("low_battery_percent", 0)
    fun setLowBatteryPercent(ctx: Context, v: Int) = sp(ctx).edit().putInt("low_battery_percent", v).apply()

    fun pauseWhenHot(ctx: Context): Boolean = sp(ctx).getBoolean("pause_when_hot", true)
    fun setPauseWhenHot(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("pause_when_hot", v).apply()

    fun switchOnDrop(ctx: Context): Boolean = sp(ctx).getBoolean("switch_on_drop", false)
    fun setSwitchOnDrop(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("switch_on_drop", v).apply()

    // --- home screen: touch effect and readability
    /** When music stops: false = freeze (default), true = keep animating gently. */
    fun idleMotion(ctx: Context): Boolean = sp(ctx).getBoolean("idle_motion", false)
    fun setIdleMotion(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("idle_motion", v).apply()

    /** Diagnostics: the wallpaper plays only hidden presets (to review them before removal). */
    fun reviewHidden(ctx: Context): Boolean = sp(ctx).getBoolean("review_hidden", false)
    fun setReviewHidden(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("review_hidden", v).apply()

    fun touchEffects(ctx: Context): Boolean = sp(ctx).getBoolean("touch_effects", false)
    fun setTouchEffects(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("touch_effects", v).apply()

    /** 0.4 subtle, 1.0 normal, 1.6 strong. */
    fun touchStrength(ctx: Context): Float = sp(ctx).getFloat("touch_strength", 1.0f)
    fun setTouchStrength(ctx: Context, v: Float) = sp(ctx).edit().putFloat("touch_strength", v).apply()

    fun dimEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("dim_enabled", false)
    fun setDimEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("dim_enabled", v).apply()

    fun dimPercent(ctx: Context): Int = sp(ctx).getInt("dim_percent", 30)
    fun setDimPercent(ctx: Context, v: Int) = sp(ctx).edit().putInt("dim_percent", v).apply()

    fun darkenEdges(ctx: Context): Boolean = sp(ctx).getBoolean("darken_edges", false)
    fun setDarkenEdges(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("darken_edges", v).apply()

    /** Overlay.TYPE_* (0 ripple, 1 rays, 2 sparks, 3 kaleido, 4 random). */
    fun touchEffectType(ctx: Context): Int = sp(ctx).getInt("touch_effect_type", 0)
    fun setTouchEffectType(ctx: Context, v: Int) = sp(ctx).edit().putInt("touch_effect_type", v).apply()

    /** Height of each (top and bottom) dark band, % of screen height. */
    fun edgeHeightPercent(ctx: Context): Int = sp(ctx).getInt("edge_height_percent", 14)
    fun setEdgeHeightPercent(ctx: Context, v: Int) = sp(ctx).edit().putInt("edge_height_percent", v).apply()

    /** Keep the current preset until unlocked (no timer, drop, new-track or dark-skip switches). */
    fun presetLocked(ctx: Context): Boolean = sp(ctx).getBoolean("preset_locked", false)
    fun setPresetLocked(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("preset_locked", v).apply()

    /** Index into [MeshSizes.all], or [MeshSizes.AUTO] (default): chosen per preset. */
    fun meshIndex(ctx: Context): Int = sp(ctx).getInt("mesh_index2", MeshSizes.AUTO)
    fun setMeshIndex(ctx: Context, v: Int) = sp(ctx).edit().putInt("mesh_index2", v).apply()

    /** Experimental: fade into the full-screen view instead of a cut (Diagnostics). */
    fun smoothFullScreenEntry(ctx: Context): Boolean = sp(ctx).getBoolean("smooth_fullscreen_entry", false)
    fun setSmoothFullScreenEntry(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("smooth_fullscreen_entry", v).apply()

    fun debugOverlay(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_OVERLAY, true)

    fun setDebugOverlay(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean(KEY_OVERLAY, on).apply()
    }
}
