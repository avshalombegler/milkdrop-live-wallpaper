package com.avshalom.milkdropwallpaper

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Switchable launcher icons, implemented as activity-aliases of MainActivity. */
object AppIcons {
    data class Option(val alias: String, val label: Int, val preview: Int, val enabledByDefault: Boolean)

    val options = listOf(
        Option(".IconVortex", R.string.icon_vortex, R.drawable.icon_preview_vortex, true),
        Option(".IconKaleidoscope", R.string.icon_kaleidoscope, R.drawable.icon_preview_kaleidoscope, false),
        Option(".IconTunnel", R.string.icon_tunnel, R.drawable.icon_preview_tunnel, false),
        Option(".IconRosette", R.string.icon_rosette, R.drawable.icon_preview_rosette, false),
        Option(".IconSquares", R.string.icon_squares, R.drawable.icon_preview_squares, false),
        Option(".IconNeonSwirl", R.string.icon_neon_swirl, R.drawable.icon_preview_neon_swirl, false),
        Option(".IconRingTunnel", R.string.icon_ring_tunnel, R.drawable.icon_preview_ring_tunnel, false),
        Option(".IconPrismStar", R.string.icon_prism_star, R.drawable.icon_preview_prism_star, false),
        Option(".IconWaveVortex", R.string.icon_wave_vortex, R.drawable.icon_preview_wave_vortex, false),
        Option(".IconLightPetals", R.string.icon_light_petals, R.drawable.icon_preview_light_petals, false),
        Option(".IconRainbowSwirl", R.string.icon_rainbow_swirl, R.drawable.icon_preview_rainbow_swirl, false),
    )

    private fun component(ctx: Context, o: Option) = ComponentName(ctx.packageName, ctx.packageName + o.alias)

    private fun isEnabled(ctx: Context, o: Option): Boolean =
        when (ctx.packageManager.getComponentEnabledSetting(component(ctx, o))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> o.enabledByDefault
            else -> false
        }

    fun current(ctx: Context): Option = options.firstOrNull { isEnabled(ctx, it) } ?: options.first()

    /** Enables the chosen icon first, then disables the others, so there is always a launcher entry. */
    fun select(ctx: Context, chosen: Option) {
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(
            component(ctx, chosen), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
        )
        for (o in options) {
            if (o == chosen) continue
            pm.setComponentEnabledSetting(
                component(ctx, o), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
        }
    }
}
