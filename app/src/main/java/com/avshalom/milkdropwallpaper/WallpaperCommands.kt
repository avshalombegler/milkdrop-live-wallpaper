package com.avshalom.milkdropwallpaper

import java.util.concurrent.CopyOnWriteArraySet

/**
 * In-process command bus from widgets / tile / app to running wallpaper engines
 * (everything lives in the same app process).
 */
object WallpaperCommands {
    enum class Cmd { NEXT_PRESET, PREVIOUS_PRESET, NEXT_PRESET_CUT, PREVIOUS_PRESET_CUT, HIDE_CURRENT, RELOAD_PRESETS, APPLY_SETTINGS, BENCHMARK_MESH }

    private val listeners = CopyOnWriteArraySet<(Cmd) -> Unit>()

    fun register(l: (Cmd) -> Unit) {
        listeners.add(l)
    }

    fun unregister(l: (Cmd) -> Unit) {
        listeners.remove(l)
    }

    /** Returns false when no MilkDrop wallpaper engine is running. */
    fun send(cmd: Cmd): Boolean {
        if (listeners.isEmpty()) return false
        listeners.forEach { it(cmd) }
        return true
    }
}
