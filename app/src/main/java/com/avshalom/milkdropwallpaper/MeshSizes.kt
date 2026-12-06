package com.avshalom.milkdropwallpaper

/**
 * Resolution of the grid presets warp the image on (MilkDrop's "mesh"). projectM's default
 * 32x24 is landscape-shaped; on a tall phone screen each cell is about 3x taller than wide,
 * so vertical motion is coarse. The other options are portrait-shaped. Per-vertex equations
 * run on every point every frame, so cost grows with the point count.
 */
object MeshSizes {
    data class Size(val w: Int, val h: Int) {
        val points get() = (w + 1) * (h + 1)
        val label get() = "${w}x$h"
    }

    val all = listOf(
        Size(32, 24),  // projectM default
        Size(24, 48),
        Size(32, 64),
        Size(48, 96),
        Size(64, 128),
        Size(96, 192),
    )

    /** Prefs value for "pick per preset" (the default). */
    const val AUTO = -1

    // Measured on a Poco X8 Pro Max (mesh benchmark): extra render time per grid point is
    // about 0.1 us plus 0.043 us per per_pixel_ line of the preset.
    private const val BASE_US_PER_POINT = 0.1
    private const val US_PER_POINT_PER_LINE = 0.043
    private const val BUDGET_US = 2500.0
    private val autoChoices = listOf(Size(48, 96), Size(32, 64), Size(24, 48))  // densest first

    /**
     * Densest portrait grid whose estimated per-vertex cost stays within the budget; at least
     * 24x48 (twice the default's vertical resolution, still 60 fps on the heaviest preset).
     */
    fun autoFor(perPixelLines: Int): Size {
        val usPerPoint = BASE_US_PER_POINT + US_PER_POINT_PER_LINE * perPixelLines
        return autoChoices.firstOrNull { it.points * usPerPoint <= BUDGET_US } ?: autoChoices.last()
    }

    private val lineCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Number of per-vertex ("per_pixel_") equation lines in a preset file (cached). */
    fun perPixelLines(path: String): Int = lineCache.getOrPut(path) {
        try {
            java.io.File(path).useLines { lines -> lines.count { it.trimStart().startsWith("per_pixel_") } }
        } catch (e: Exception) {
            0
        }
    }

    /** The grid for a preset: the fixed size chosen in Diagnostics, or the automatic one. */
    fun forPreset(ctx: android.content.Context, path: String): Size {
        val i = Prefs.meshIndex(ctx)
        return if (i in all.indices) all[i] else autoFor(perPixelLines(path))
    }
}
