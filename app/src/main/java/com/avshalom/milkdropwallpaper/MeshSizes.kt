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

    fun current(ctx: android.content.Context): Size = all[Prefs.meshIndex(ctx).coerceIn(all.indices)]
}
