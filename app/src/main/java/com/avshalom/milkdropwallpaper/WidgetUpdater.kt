package com.avshalom.milkdropwallpaper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

    fun rowViews(ctx: Context) = RemoteViews(ctx.packageName, R.layout.widget_row).apply {
        val path = WallpaperStatus.currentPreset
        val active = WallpaperStatus.engineRunning && path.endsWith(".milk")
        if (active) {
            setTextViewText(R.id.preset_name, PresetLibrary.displayName(path))
            setTextViewText(R.id.preset_category, PresetLibrary.category(path))
        } else {
            setTextViewText(R.id.preset_name, ctx.getString(R.string.widget_inactive))
            setTextViewText(R.id.preset_category, "")
        }
        val fav = active && PresetLibrary.isFavorite(ctx, path)
        setImageViewResource(R.id.btn_favorite, if (fav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        setOnClickPendingIntent(R.id.btn_next, action(ctx, WidgetActionReceiver.ACTION_NEXT))
        setOnClickPendingIntent(R.id.btn_favorite, action(ctx, WidgetActionReceiver.ACTION_FAVORITE))
        setOnClickPendingIntent(R.id.btn_hide, action(ctx, WidgetActionReceiver.ACTION_HIDE))
        setOnClickPendingIntent(
            R.id.preset_text,
            PendingIntent.getActivity(
                ctx, 10, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
    }

    private fun action(ctx: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, action.hashCode(),
            Intent(ctx, WidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
