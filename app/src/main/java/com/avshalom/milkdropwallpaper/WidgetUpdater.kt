package com.avshalom.milkdropwallpaper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews

/** Builds and refreshes both home-screen widgets. */
object WidgetUpdater {

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val small = mgr.getAppWidgetIds(ComponentName(ctx, NextPresetWidget::class.java))
        if (small.isNotEmpty()) mgr.updateAppWidget(small, smallViews(ctx))
        val row = mgr.getAppWidgetIds(ComponentName(ctx, PresetRowWidget::class.java))
        if (row.isNotEmpty()) mgr.updateAppWidget(row, rowViews(ctx))
    }

    fun smallViews(ctx: Context) = RemoteViews(ctx.packageName, R.layout.widget_next).apply {
        setOnClickPendingIntent(R.id.widget_root, action(ctx, WidgetActionReceiver.ACTION_NEXT))
    }

    /** Android 12+: the launcher picks the layout that fits the widget's current size. */
    fun rowViews(ctx: Context): RemoteViews {
        val narrow = rowLayout(ctx, R.layout.widget_row, wide = false)
        if (Build.VERSION.SDK_INT < 31) return narrow
        val wide = rowLayout(ctx, R.layout.widget_row_wide, wide = true)
        return RemoteViews(mapOf(SizeF(150f, 40f) to narrow, SizeF(250f, 40f) to wide))
    }

    private fun rowLayout(ctx: Context, layout: Int, wide: Boolean) = RemoteViews(ctx.packageName, layout).apply {
        val path = WallpaperStatus.currentPreset
        val active = WallpaperStatus.engineRunning && path.endsWith(".milk")
        val fav = active && PresetLibrary.isFavorite(ctx, path)
        setImageViewResource(R.id.btn_favorite, if (fav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        setOnClickPendingIntent(R.id.btn_next, action(ctx, WidgetActionReceiver.ACTION_NEXT))
        setOnClickPendingIntent(R.id.btn_favorite, action(ctx, WidgetActionReceiver.ACTION_FAVORITE))
        setOnClickPendingIntent(R.id.btn_hide, action(ctx, WidgetActionReceiver.ACTION_HIDE))
        if (wide) {
            val locked = Prefs.presetLocked(ctx)
            setImageViewResource(R.id.btn_lock, if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
            // Locked: inverted colors so the state is obvious at a glance.
            setInt(R.id.btn_lock, "setBackgroundResource", if (locked) R.drawable.widget_btn_bg_active else R.drawable.widget_btn_bg)
            if (Build.VERSION.SDK_INT >= 31) {
                setColorStateList(
                    R.id.btn_lock, "setImageTintList",
                    ColorStateList.valueOf(ctx.getColor(if (locked) R.color.widget_bg else R.color.widget_icon)),
                )
            }
            setOnClickPendingIntent(R.id.btn_lock, action(ctx, WidgetActionReceiver.ACTION_LOCK))
            setOnClickPendingIntent(R.id.btn_previous, action(ctx, WidgetActionReceiver.ACTION_PREVIOUS))
        }
    }

    private fun action(ctx: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, action.hashCode(),
            Intent(ctx, WidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
