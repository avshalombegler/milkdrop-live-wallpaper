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

/** 4x1: current preset name + next / favorite / never show. */
class PresetRowWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, WidgetUpdater.rowViews(ctx))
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
            ACTION_FAVORITE -> {
                val fav = PresetLibrary.toggleFavorite(ctx, current)
                toast(ctx, if (fav) R.string.toast_favorite_on else R.string.toast_favorite_off)
                WidgetUpdater.updateAll(ctx)
            }
            ACTION_HIDE -> {
                PresetLibrary.hide(ctx, current)
                WallpaperCommands.send(WallpaperCommands.Cmd.HIDE_CURRENT)
                toast(ctx, R.string.toast_hidden)
            }
        }
    }

    private fun toast(ctx: Context, res: Int) = Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show()

    companion object {
        const val ACTION_NEXT = "com.avshalom.milkdropwallpaper.NEXT"
        const val ACTION_FAVORITE = "com.avshalom.milkdropwallpaper.FAVORITE"
        const val ACTION_HIDE = "com.avshalom.milkdropwallpaper.HIDE"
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
