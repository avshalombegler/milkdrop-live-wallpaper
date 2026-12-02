package com.avshalom.milkdropwallpaper

import android.Manifest
import android.app.StatusBarManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings

/** Small helpers used by the Compose screens. */
object AppActions {

    fun isWallpaperActive(ctx: Context): Boolean {
        val info = WallpaperManager.getInstance(ctx).wallpaperInfo ?: return false
        return info.packageName == ctx.packageName &&
            info.serviceName == MilkdropWallpaperService::class.java.name
    }

    fun openWallpaperPicker(ctx: Context) {
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(ctx, MilkdropWallpaperService::class.java),
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(direct)
        } catch (_: Exception) {
            try {
                ctx.startActivity(
                    Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (_: Exception) {
            }
        }
    }

    fun hasMic(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasNotificationAccess(ctx: Context) = PlaybackMonitor(ctx).hasNotificationAccess()

    fun openNotificationAccess(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun canPinWidgets(ctx: Context) = AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported

    fun pinWidget(ctx: Context, provider: Class<*>) {
        try {
            AppWidgetManager.getInstance(ctx).requestPinAppWidget(ComponentName(ctx, provider), null, null)
        } catch (_: Exception) {
        }
    }

    fun canAddTile() = Build.VERSION.SDK_INT >= 33

    fun addTile(ctx: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(ctx, NextPresetTile::class.java),
                ctx.getString(R.string.tile_label),
                Icon.createWithResource(ctx, R.drawable.ic_skip_next),
                ctx.mainExecutor,
            ) { }
        } catch (_: Exception) {
        }
    }

    fun appLabel(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    fun appIcon(ctx: Context, pkg: String, sizePx: Int): Bitmap? = try {
        val d = ctx.packageManager.getApplicationIcon(pkg)
        if (d is BitmapDrawable && d.bitmap != null) {
            Bitmap.createScaledBitmap(d.bitmap, sizePx, sizePx, true)
        } else {
            val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            d.setBounds(0, 0, sizePx, sizePx)
            d.draw(c)
            b
        }
    } catch (_: Exception) {
        null
    }

    fun versionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
}
