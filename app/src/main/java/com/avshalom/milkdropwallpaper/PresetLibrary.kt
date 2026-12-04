package com.avshalom.milkdropwallpaper

import android.content.Context
import java.io.File

/** Favorites / hidden presets, keyed by path relative to the preset folder (e.g. "Fractal/x.milk"). */
object PresetLibrary {
    private const val FILE = "presets"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_HIDDEN = "hidden"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun relative(ctx: Context, absolutePath: String): String {
        val base = PresetInstaller.presetDir(ctx).absolutePath + "/"
        return absolutePath.removePrefix(base)
    }

    fun displayName(path: String): String =
        path.substringAfterLast('/').removeSuffix(".milk").ifBlank { "-" }

    fun category(path: String): String {
        val rel = path.substringBeforeLast('/', "")
        return rel.substringAfterLast('/')
    }

    fun favorites(ctx: Context): Set<String> = sp(ctx).getStringSet(KEY_FAVORITES, emptySet())!!.toSet()
    fun hidden(ctx: Context): Set<String> = sp(ctx).getStringSet(KEY_HIDDEN, emptySet())!!.toSet()

    fun isFavorite(ctx: Context, absolutePath: String) = relative(ctx, absolutePath) in favorites(ctx)

    /** Toggles favorite; returns the new state. */
    fun toggleFavorite(ctx: Context, absolutePath: String): Boolean {
        val rel = relative(ctx, absolutePath)
        val set = favorites(ctx).toMutableSet()
        val nowFavorite = if (rel in set) {
            set.remove(rel); false
        } else {
            set.add(rel); true
        }
        sp(ctx).edit().putStringSet(KEY_FAVORITES, set).apply()
        return nowFavorite
    }

    fun hide(ctx: Context, absolutePath: String) {
        val rel = relative(ctx, absolutePath)
        sp(ctx).edit()
            .putStringSet(KEY_HIDDEN, hidden(ctx) + rel)
            .putStringSet(KEY_FAVORITES, favorites(ctx) - rel)
            .apply()
    }

    fun clearHidden(ctx: Context) {
        sp(ctx).edit().remove(KEY_HIDDEN).apply()
    }

    /** Top-level category of a relative path ("Fractal/x.milk" -> "Fractal"). */
    private fun topCategory(rel: String) = rel.substringBefore('/', "")

    private fun installedRelative(ctx: Context): List<String> {
        val base = PresetInstaller.presetDir(ctx)
        return base.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".milk", ignoreCase = true) }
            .map { it.relativeTo(base).path }
            .sorted()
            .toList()
    }

    /** Category name -> number of installed presets. */
    fun categories(ctx: Context): Map<String, Int> =
        installedRelative(ctx).groupingBy { topCategory(it) }.eachCount().toSortedMap()

    data class Selection(val files: Array<String>, val favoritesFallback: Boolean)

    /**
     * Presets the wallpaper should play: not hidden, in an enabled category, and — in
     * favorites-only mode — a favorite. If favorites-only would leave nothing to play,
     * it falls back to all enabled presets so the wallpaper never goes empty.
     */
    fun selection(ctx: Context): Selection {
        val base = PresetInstaller.presetDir(ctx)
        val hidden = hidden(ctx)
        val disabled = Prefs.disabledCategories(ctx)
        var pool = installedRelative(ctx).filter { it !in hidden }
        val byCategory = pool.filter { topCategory(it) !in disabled }
        if (byCategory.isNotEmpty()) pool = byCategory
        var fallback = false
        if (Prefs.favoritesOnly(ctx)) {
            val favs = favorites(ctx)
            val onlyFavs = pool.filter { it in favs }
            if (onlyFavs.isNotEmpty()) pool = onlyFavs else fallback = true
        }
        return Selection(pool.map { File(base, it).absolutePath }.toTypedArray(), fallback)
    }

    fun playableFiles(ctx: Context): Array<String> = selection(ctx).files

    /**
     * The order the wallpaper plays the selection in: category first, then a preset from it,
     * so every category gets the same share of screen time however many presets it holds.
     * Each round visits every category once in random order; a category that runs out of
     * presets reshuffles and starts over. The list repeats presets of small categories and
     * is played sequentially (projectM's own shuffle is off).
     */
    fun playOrder(ctx: Context): Array<String> {
        val files = playableFiles(ctx)
        val base = PresetInstaller.presetDir(ctx).absolutePath + "/"
        val groups = files.groupBy { topCategory(it.removePrefix(base)) }.values.toList()
        if (groups.size <= 1) return files.toList().shuffled().toTypedArray()

        val rounds = minOf(groups.maxOf { it.size }, MAX_PLAY_ORDER / groups.size)
        val queues = groups.map { it.shuffled().toMutableList() }
        val next = IntArray(groups.size)
        val order = ArrayList<String>(rounds * groups.size)
        var lastGroup = -1
        repeat(rounds) {
            val visit = groups.indices.shuffled().toMutableList()
            // Avoid the same category twice in a row across a round boundary.
            if (visit[0] == lastGroup) visit.add(visit.removeAt(0))
            for (g in visit) {
                if (next[g] == queues[g].size) {
                    val last = queues[g].last()
                    queues[g].shuffle()
                    if (queues[g].size > 1 && queues[g][0] == last) queues[g].add(queues[g].removeAt(0))
                    next[g] = 0
                }
                order.add(queues[g][next[g]++])
            }
            lastGroup = visit.last()
        }
        return order.toTypedArray()
    }

    /** Upper bound on the play order length (playlist memory). */
    private const val MAX_PLAY_ORDER = 20_000

    fun totalInstalled(ctx: Context): Int =
        PresetInstaller.presetDir(ctx).walkTopDown().count { it.isFile && it.name.endsWith(".milk") }
}
