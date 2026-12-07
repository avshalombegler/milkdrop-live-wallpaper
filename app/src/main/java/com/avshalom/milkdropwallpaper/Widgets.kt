package com.avshalom.milkdropwallpaper

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** 1x1: next preset. */
class NextPresetWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, WidgetUpdater.smallViews(ctx))
    }
}

/**
 * 3x1 by default: never show / favorite / next; widened to 4 cells it shows all 5 buttons,
 * like the 5-button widget (the two differ only in their starting size).
 * Renamed from PresetRowWidget: HyperOS's widget picker kept showing that component's
 * old size and text from an earlier build, even after a reboot.
 */
class ButtonsWidget3 : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, WidgetUpdater.controlsViews(ctx))
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: android.os.Bundle) {
        mgr.updateAppWidget(id, WidgetUpdater.controlsViews(ctx))
    }
}

/** 4x1: previous / lock / never show / favorite / next (3 buttons when shrunk). */
class PresetControlsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, WidgetUpdater.controlsViews(ctx))
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: android.os.Bundle) {
        // Logged to tune WIDE_MIN_DP against the sizes this launcher reports.
        android.util.Log.i(
            "MilkdropWidget",
            "size: min ${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}" +
                " max ${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)} dp",
        )
        mgr.updateAppWidget(id, WidgetUpdater.controlsViews(ctx))
    }
}

/** Handles widget button taps. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val current = WallpaperStatus.currentPreset
        val running = WallpaperStatus.engineRunning && current.endsWith(".milk")
        if (!running) {
            toast(ctx, R.string.toast_inactive)
            WidgetUpdater.updateAll(ctx)
            return
        }
        when (intent.action) {
            ACTION_NEXT -> WallpaperCommands.send(WallpaperCommands.Cmd.NEXT_PRESET)
            ACTION_PREVIOUS -> WallpaperCommands.send(WallpaperCommands.Cmd.PREVIOUS_PRESET)
            ACTION_LOCK -> {
                Prefs.setPresetLocked(ctx, !Prefs.presetLocked(ctx))
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
                WidgetUpdater.updateAll(ctx)
            }
            ACTION_FAVORITE -> {
                // The filled / empty heart is the feedback; no toast.
                PresetLibrary.toggleFavorite(ctx, current)
                WidgetUpdater.updateAll(ctx)
            }
            ACTION_HIDE -> {
                PresetLibrary.hideOrRestore(ctx, current)
                WallpaperCommands.send(WallpaperCommands.Cmd.HIDE_CURRENT)
                WidgetUpdater.updateAll(ctx)
            }
        }
    }

    private fun toast(ctx: Context, res: Int) = Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show()

    companion object {
        const val ACTION_NEXT = "com.avshalom.milkdropwallpaper.NEXT"
        const val ACTION_FAVORITE = "com.avshalom.milkdropwallpaper.FAVORITE"
        const val ACTION_HIDE = "com.avshalom.milkdropwallpaper.HIDE"
        const val ACTION_PREVIOUS = "com.avshalom.milkdropwallpaper.PREVIOUS"
        const val ACTION_LOCK = "com.avshalom.milkdropwallpaper.LOCK"
    }
}

/** Quick Settings tile: next preset. */
class NextPresetTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (WallpaperStatus.engineRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!WallpaperCommands.send(WallpaperCommands.Cmd.NEXT_PRESET)) {
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                updateTile()
            }
        }
    }
}
