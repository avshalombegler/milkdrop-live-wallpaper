package com.avshalom.milkdropwallpaper.ui

import android.Manifest
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.avshalom.milkdropwallpaper.AppActions
import com.avshalom.milkdropwallpaper.Prefs
import com.avshalom.milkdropwallpaper.PresetLibrary
import com.avshalom.milkdropwallpaper.WidgetUpdater
import com.avshalom.milkdropwallpaper.R
import com.avshalom.milkdropwallpaper.VisualizerActivity
import com.avshalom.milkdropwallpaper.WallpaperCommands
import com.avshalom.milkdropwallpaper.WallpaperStatus

@Composable
fun HomeScreen(tick: Long) {
    val ctx = LocalContext.current
    // Re-evaluated on every tick.
    val active = remember(tick) { AppActions.isWallpaperActive(ctx) }
    val hasMic = remember(tick) { AppActions.hasMic(ctx) }
    val hasNotif = remember(tick) { AppActions.hasNotificationAccess(ctx) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!hasMic || !hasNotif) PermissionsCard(hasMic, hasNotif)
        if (!active) {
            SectionCard(stringResource(R.string.home_not_active_title)) {
                Text(stringResource(R.string.home_not_active_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { AppActions.openWallpaperPicker(ctx) }) {
                    Icon(painterResource(R.drawable.ic_wallpaper), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_set_wallpaper))
                }
            }
        }
        PresetCard(tick, active)
    }
}

@Composable
private fun PermissionsCard(hasMic: Boolean, hasNotif: Boolean) {
    val ctx = LocalContext.current
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    SectionCard(stringResource(R.string.perm_title)) {
        Text(stringResource(R.string.perm_body), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        if (!hasMic) {
            FilledTonalButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                Text(stringResource(R.string.perm_mic))
            }
        }
        if (!hasNotif) {
            FilledTonalButton(onClick = { AppActions.openNotificationAccess(ctx) }) {
                Text(stringResource(R.string.perm_notif))
            }
        }
    }
}

@Composable
private fun PresetCard(tick: Long, active: Boolean) {
    val ctx = LocalContext.current
    val path = WallpaperStatus.currentPreset
    val running = active && WallpaperStatus.engineRunning && path.endsWith(".milk")
    var favVersion by remember { mutableIntStateOf(0) }
    val isFav = remember(tick, favVersion, path) { running && PresetLibrary.isFavorite(ctx, path) }
    var lockVersion by remember { mutableIntStateOf(0) }
    val locked = remember(tick, lockVersion) { Prefs.presetLocked(ctx) }
    val thumbVersion = WallpaperStatus.thumbnailVersion
    val thumb = remember(thumbVersion) {
        val f = WallpaperStatus.thumbnailFile(ctx)
        if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(108.dp)
                    .aspectRatio(thumb?.let { it.width.toFloat() / it.height } ?: 0.46f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    // Full screen only while music plays (the wallpaper is then live behind it).
                    .clickable(enabled = running && WallpaperStatus.playing && WallpaperStatus.pauseReason == null) {
                        ctx.startActivity(android.content.Intent(ctx, VisualizerActivity::class.java))
                    },
            ) {
                if (thumb != null && running) {
                    Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (running) {
                    Text(
                        PresetLibrary.category(path),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        stringResource(R.string.home_no_preset),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(10.dp))
                StatusPill(running)
            }
        }
        Spacer(Modifier.height(18.dp))
        // Fixed physical order in every language, same as the 4x1 widget:
        // previous, lock, never show, favorite, next.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                BigButton(R.drawable.ic_skip_previous, stringResource(R.string.widget_previous), enabled = running) {
                    WallpaperCommands.send(WallpaperCommands.Cmd.PREVIOUS_PRESET)
                }
                BigButton(
                    if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open,
                    stringResource(R.string.widget_lock),
                    enabled = running,
                    active = locked,
                ) {
                    Prefs.setPresetLocked(ctx, !locked)
                    lockVersion++
                    WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
                    WidgetUpdater.updateAll(ctx)
                }
                BigButton(R.drawable.ic_block, stringResource(R.string.widget_hide), enabled = running) {
                    PresetLibrary.hide(ctx, path)
                    WallpaperCommands.send(WallpaperCommands.Cmd.HIDE_CURRENT)
                }
                BigButton(
                    if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                    stringResource(R.string.widget_favorite),
                    enabled = running,
                ) {
                    PresetLibrary.toggleFavorite(ctx, path)
                    favVersion++
                }
                BigButton(R.drawable.ic_skip_next, stringResource(R.string.widget_next_label), enabled = running) {
                    WallpaperCommands.send(WallpaperCommands.Cmd.NEXT_PRESET)
                }
            }
        }
    }
}

@Composable
private fun BigButton(icon: Int, description: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(56.dp),
        shape = CircleShape,
        // Active (locked): inverted colors, like the widget.
        colors = if (active) {
            IconButtonDefaults.filledIconButtonColors()
        } else {
            IconButtonDefaults.filledTonalIconButtonColors()
        },
    ) {
        Icon(painterResource(icon), description, Modifier.size(26.dp))
    }
}

@Composable
private fun StatusPill(running: Boolean) {
    val ctx = LocalContext.current
    val text = when {
        !running -> stringResource(R.string.status_inactive)
        WallpaperStatus.state == "LIVE" -> stringResource(R.string.status_live, WallpaperStatus.fps)
        WallpaperStatus.pauseReason != null -> stringResource(R.string.status_paused, pauseReasonText(WallpaperStatus.pauseReason!!))
        WallpaperStatus.playing -> stringResource(R.string.status_frozen_app_open)
        else -> stringResource(R.string.status_frozen_idle)
    }
    val pkg = WallpaperStatus.playingPackage
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    if (running && WallpaperStatus.playing && pkg != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.status_playing_from, remember(pkg) { AppActions.appLabel(ctx, pkg) }),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun pauseReasonText(reason: String): String = when {
    reason.startsWith("lock") -> stringResource(R.string.reason_lock)
    reason.startsWith("battery saver") -> stringResource(R.string.reason_saver)
    reason.startsWith("phone is hot") -> stringResource(R.string.reason_hot)
    reason.startsWith("battery below") -> stringResource(R.string.reason_low_battery)
    else -> reason
}
