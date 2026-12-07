package com.avshalom.milkdropwallpaper.ui

import android.Manifest
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.avshalom.milkdropwallpaper.PlaybackMonitor
import com.avshalom.milkdropwallpaper.PreviewRenderer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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

    // The live preview (and full screen) only while this screen is in front and the wallpaper
    // animates: music plays, or "keep moving without music" is on and nothing pauses it.
    val monitor = remember { PlaybackMonitor(ctx) }
    val playingNow = remember(tick) { running && monitor.decide().playing }
    val animatingNow = remember(tick) {
        playingNow || (running && Prefs.idleMotion(ctx) && WallpaperStatus.pauseReason == null)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val showLive = animatingNow && resumed && AppActions.hasMic(ctx)
    var previewView by remember { mutableStateOf<TextureView?>(null) }

    SectionCard {
        if (running) {
            Text(
                PresetLibrary.category(path),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                stringResource(R.string.home_no_preset),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .width(150.dp)
                    .aspectRatio(thumb?.let { it.width.toFloat() / it.height } ?: 0.46f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    // Full screen only while the wallpaper is live behind it.
                    .clickable(enabled = animatingNow) {
                        // Covers the moment until the wallpaper draws (see VisualizerActivity).
                        WallpaperStatus.previewSnapshot = previewView?.takeIf { showLive }?.bitmap
                        val smooth = Prefs.smoothFullScreenEntry(ctx)
                        // A direct cut by default; the fade is an experimental option in Diagnostics.
                        // The app holds (stays fully visible) under the fade so nothing shows through.
                        val options = android.app.ActivityOptions.makeCustomAnimation(
                            ctx,
                            if (smooth) android.R.anim.fade_in else R.anim.none,
                            if (smooth) R.anim.hold else R.anim.none,
                        )
                        ctx.startActivity(
                            android.content.Intent(ctx, VisualizerActivity::class.java)
                                .putExtra(VisualizerActivity.EXTRA_SMOOTH, smooth),
                            options.toBundle(),
                        )
                    },
            ) {
                if (thumb != null && running) {
                    Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                if (showLive) LivePreview(Modifier.fillMaxSize()) { previewView = it }
            }
        }
        Spacer(Modifier.height(12.dp))
        PlayerIndicator(tick, monitor)
        Spacer(Modifier.height(14.dp))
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
                // In review mode (Diagnostics) the same button restores a hidden preset.
                val restores = remember(path, tick) { PresetLibrary.restoresCurrent(ctx, path) }
                BigButton(
                    if (restores) R.drawable.ic_restore else R.drawable.ic_block,
                    stringResource(if (restores) R.string.widget_restore else R.string.widget_hide),
                    enabled = running,
                ) {
                    PresetLibrary.hideOrRestore(ctx, path)
                    WallpaperCommands.send(WallpaperCommands.Cmd.HIDE_CURRENT)
                    WidgetUpdater.updateAll(ctx)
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

/**
 * One line under the preview: which app the wallpaper is listening to right now.
 * The app icon is attached to the left of the app name, in every language
 * (the icon and name form one left-to-right unit inside a Hebrew line).
 */
@Composable
private fun PlayerIndicator(tick: Long, monitor: PlaybackMonitor) {
    val ctx = LocalContext.current
    val player = remember(tick) { monitor.player() }
    val pkg = player.pkg
    val iconPx = with(LocalDensity.current) { 20.dp.roundToPx() }
    val label = remember(pkg) { pkg?.let { AppActions.appLabel(ctx, it) } }
    val icon = remember(pkg) { pkg?.let { AppActions.appIcon(ctx, it, iconPx)?.asImageBitmap() } }
    val format = when (player.state) {
        PlaybackMonitor.PlayerState.PLAYING -> stringResource(R.string.home_player_playing)
        PlaybackMonitor.PlayerState.PAUSED -> stringResource(R.string.home_player_paused)
        PlaybackMonitor.PlayerState.IGNORED -> stringResource(R.string.home_player_ignored)
        PlaybackMonitor.PlayerState.UNKNOWN_APP -> stringResource(R.string.home_player_unknown)
        PlaybackMonitor.PlayerState.NONE -> stringResource(R.string.home_player_none)
    }
    val playing = player.state == PlaybackMonitor.PlayerState.PLAYING
    val dim = if (playing) 1f else 0.6f
    val color = if (playing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    // Separate pieces instead of one mixed-direction string: the parent Row orders them by the
    // UI direction, while icon + name is its own left-to-right unit (icon always left of the name).
    val parts = format.split("%1\$s", limit = 2)
    val before = parts[0].trim()
    val after = parts.getOrNull(1)?.trim().orEmpty()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pkg == null) {
            // States without an app name keep a generic note at the start of the line.
            Icon(
                painterResource(R.drawable.ic_music_note),
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim),
            )
            Spacer(Modifier.width(8.dp))
            Text(format, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            return@Row
        }
        if (before.isNotEmpty()) {
            Text(before, style = style, color = color, maxLines = 1)
            Spacer(Modifier.width(6.dp))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Image(icon, null, Modifier.size(20.dp).alpha(dim))
                    Spacer(Modifier.width(6.dp))
                }
                Text(label ?: "", style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (after.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(after, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/** A TextureView (clips to rounded corners, unlike SurfaceView) driven by [PreviewRenderer]. */
@Composable
private fun LivePreview(modifier: Modifier, onView: (TextureView) -> Unit) {
    AndroidView(
        modifier = modifier,
        factory = { c ->
            TextureView(c).also(onView).apply {
                // Hidden until the preview has warmed up, then faded in over the frozen image.
                alpha = 0f
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var renderer: PreviewRenderer? = null
                    private var surface: Surface? = null

                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val sf = Surface(st)
                        surface = sf
                        renderer = PreviewRenderer(c.applicationContext, sf, w, h) {
                            animate().alpha(1f).setDuration(200).start()
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        renderer?.resize(w, h)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        renderer?.release()
                        renderer = null
                        surface?.release()
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
    )
}
