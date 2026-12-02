@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.avshalom.milkdropwallpaper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.avshalom.milkdropwallpaper.Prefs
import com.avshalom.milkdropwallpaper.PresetInstaller
import com.avshalom.milkdropwallpaper.PresetLibrary
import com.avshalom.milkdropwallpaper.R
import com.avshalom.milkdropwallpaper.WallpaperCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PresetsScreen() {
    val ctx = LocalContext.current
    // Bumped whenever a setting that affects the playlist changes, to refresh the counts.
    var version by remember { mutableIntStateOf(0) }
    fun playlistChanged() {
        WallpaperCommands.send(WallpaperCommands.Cmd.RELOAD_PRESETS)
        version++
    }

    val categories by produceState<Map<String, Int>>(emptyMap()) {
        value = withContext(Dispatchers.IO) {
            PresetInstaller.ensure(ctx)
            PresetLibrary.categories(ctx)
        }
    }
    val stats by produceState(Stats(), version, categories) {
        value = withContext(Dispatchers.IO) {
            val sel = PresetLibrary.selection(ctx)
            Stats(
                installed = categories.values.sum(),
                inRotation = sel.files.size,
                favorites = PresetLibrary.favorites(ctx).size,
                hidden = PresetLibrary.hidden(ctx).size,
                favoritesFallback = sel.favoritesFallback,
            )
        }
    }

    var newTrack by remember { mutableStateOf(Prefs.switchOnNewTrack(ctx)) }
    var duration by remember { mutableIntStateOf(Prefs.presetDurationSec(ctx)) }
    var favOnly by remember { mutableStateOf(Prefs.favoritesOnly(ctx)) }
    var disabled by remember { mutableStateOf(Prefs.disabledCategories(ctx)) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionCard(stringResource(R.string.presets_playback)) {
            SwitchRow(stringResource(R.string.presets_new_track), stringResource(R.string.presets_new_track_sub), newTrack) {
                newTrack = it
                Prefs.setSwitchOnNewTrack(ctx, it)
            }
            ChoiceRow(
                stringResource(R.string.presets_duration),
                listOf("15s" to 15, "30s" to 30, "1m" to 60, "2m" to 120, "5m" to 300),
                duration,
            ) {
                duration = it
                Prefs.setPresetDurationSec(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
        }

        SectionCard(stringResource(R.string.presets_selection)) {
            SwitchRow(
                stringResource(R.string.presets_favorites_only),
                if (favOnly && stats.favoritesFallback) stringResource(R.string.presets_favorites_fallback)
                else stringResource(R.string.presets_favorites_count, stats.favorites),
                favOnly,
            ) {
                favOnly = it
                Prefs.setFavoritesOnly(ctx, it)
                playlistChanged()
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.presets_categories), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((cat, count) in categories) {
                    val on = cat !in disabled
                    FilterChip(
                        selected = on,
                        onClick = {
                            Prefs.setCategoryEnabled(ctx, cat, !on)
                            disabled = Prefs.disabledCategories(ctx)
                            playlistChanged()
                        },
                        label = { Text("$cat · $count") },
                    )
                }
            }
        }

        SectionCard(stringResource(R.string.presets_library)) {
            Text(
                stringResource(R.string.presets_stats, stats.installed, stats.inRotation, stats.favorites, stats.hidden),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stats.hidden > 0) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    PresetLibrary.clearHidden(ctx)
                    playlistChanged()
                }) {
                    Icon(painterResource(R.drawable.ic_restore), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.presets_restore_hidden))
                }
            }
        }
    }
}

private data class Stats(
    val installed: Int = 0,
    val inRotation: Int = 0,
    val favorites: Int = 0,
    val hidden: Int = 0,
    val favoritesFallback: Boolean = false,
)
