package com.avshalom.milkdropwallpaper

import android.content.Context
import java.io.File
import kotlin.random.Random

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

    fun unhide(ctx: Context, absolutePath: String) {
        sp(ctx).edit().putStringSet(KEY_HIDDEN, hidden(ctx) - relative(ctx, absolutePath)).apply()
    }

    /** True when the hide button currently means "restore" (review mode, preset is hidden). */
    fun restoresCurrent(ctx: Context, absolutePath: String): Boolean =
        Prefs.reviewHidden(ctx) && relative(ctx, absolutePath) in hidden(ctx)

    /**
     * The hide button: normally hides the preset; in review mode (playing only hidden presets)
     * it restores it instead, which also takes it out of the review list.
     */
    fun hideOrRestore(ctx: Context, absolutePath: String) {
        if (restoresCurrent(ctx, absolutePath)) unhide(ctx, absolutePath) else hide(ctx, absolutePath)
    }

    /** Hidden presets that are installed in this build, sorted (relative paths). */
    fun hiddenInstalled(ctx: Context): List<String> {
        val hidden = hidden(ctx)
        return installedRelative(ctx).filter { it in hidden }
    }

    /**
     * Removes favorites / hidden entries whose preset is no longer installed (e.g. removed from
     * the build). Skipped if nothing is installed, so a failed copy never wipes the lists.
     */
    fun pruneMissing(ctx: Context) {
        val installed = installedRelative(ctx).toHashSet()
        if (installed.isEmpty()) return
        val fav = favorites(ctx)
        val hid = hidden(ctx)
        val keptFav = fav.filter { it in installed }.toSet()
        val keptHid = hid.filter { it in installed }.toSet()
        if (keptFav.size == fav.size && keptHid.size == hid.size) return
        sp(ctx).edit()
            .putStringSet(KEY_FAVORITES, keptFav)
            .putStringSet(KEY_HIDDEN, keptHid)
            .apply()
        android.util.Log.i("PresetLibrary", "pruned ${fav.size - keptFav.size} favorites, ${hid.size - keptHid.size} hidden")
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
        // Review mode (Diagnostics): only the hidden presets, ignoring categories and favorites.
        if (Prefs.reviewHidden(ctx)) {
            val review = installedRelative(ctx).filter { it in hidden }
            if (review.isNotEmpty()) return Selection(review.map { File(base, it).absolutePath }.toTypedArray(), false)
        }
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
     * The order the wallpaper plays the selection in: category first, then a preset from it.
     * A category's share of screen time grows with the square root of its size, so a large
     * category gets more time than a small one but does not take over (e.g. 943 presets next
     * to ten categories of 50 get ~30% instead of ~65%). Categories are interleaved with a
     * smooth weighted round-robin; within a category presets are shuffled and reshuffled when
     * used up. The list repeats presets and is played sequentially (projectM's shuffle is off).
     */
    fun playOrder(ctx: Context): Array<String> {
        val files = playableFiles(ctx)
        val base = PresetInstaller.presetDir(ctx).absolutePath + "/"
        val groups = files.groupBy { topCategory(it.removePrefix(base)) }.values.toList().shuffled()
        if (groups.size <= 1) return files.toList().shuffled().toTypedArray()

        val weights = groups.map { Math.sqrt(it.size.toDouble()) }
        val totalWeight = weights.sum()
        // Long enough for every preset of every category to come up at least once.
        val length = groups.indices.maxOf { Math.ceil(groups[it].size * totalWeight / weights[it]).toInt() }
            .coerceAtMost(MAX_PLAY_ORDER)

        val queues = groups.map { it.shuffled().toMutableList() }
        val next = IntArray(groups.size)
        val current = DoubleArray(groups.size) { Random.nextDouble() * weights[it] }
        val order = ArrayList<String>(length)
        repeat(length) {
            for (g in groups.indices) current[g] += weights[g]
            val g = groups.indices.maxBy { current[it] }
            current[g] -= totalWeight
            if (next[g] == queues[g].size) {
                val last = queues[g].last()
                queues[g].shuffle()
                if (queues[g].size > 1 && queues[g][0] == last) queues[g].add(queues[g].removeAt(0))
                next[g] = 0
            }
            order.add(queues[g][next[g]++])
        }
        return order.toTypedArray()
    }

    /** Upper bound on the play order length (playlist memory). */
    private const val MAX_PLAY_ORDER = 20_000

    fun totalInstalled(ctx: Context): Int =
        PresetInstaller.presetDir(ctx).walkTopDown().count { it.isFile && it.name.endsWith(".milk") }
}
