package com.avshalom.milkdropwallpaper.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.avshalom.milkdropwallpaper.AppActions
import com.avshalom.milkdropwallpaper.DiagnosticsActivity
import com.avshalom.milkdropwallpaper.NextPresetWidget
import com.avshalom.milkdropwallpaper.Prefs
import com.avshalom.milkdropwallpaper.ButtonsWidget3
import com.avshalom.milkdropwallpaper.R
import com.avshalom.milkdropwallpaper.WallpaperCommands

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    var newTrack by remember { mutableStateOf(Prefs.switchOnNewTrack(ctx)) }
    var onDrop by remember { mutableStateOf(Prefs.switchOnDrop(ctx)) }
    var duration by remember { mutableIntStateOf(Prefs.presetDurationSec(ctx)) }
    var idleMotion by remember { mutableStateOf(Prefs.idleMotion(ctx)) }
    var touch by remember { mutableStateOf(Prefs.touchEffects(ctx)) }
    var touchStrength by remember { mutableStateOf(Prefs.touchStrength(ctx)) }
    var dimOn by remember { mutableStateOf(Prefs.dimEnabled(ctx)) }
    var dimPct by remember { mutableIntStateOf(Prefs.dimPercent(ctx)) }
    var edgesOn by remember { mutableStateOf(Prefs.darkenEdges(ctx)) }
    var edgeH by remember { mutableIntStateOf(Prefs.edgeHeightPercent(ctx)) }
    var effect by remember { mutableIntStateOf(Prefs.touchEffectType(ctx).let { if (it == 2) 0 else it }) }
    fun applyNow() = WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
    var fps by remember { mutableIntStateOf(Prefs.fps(ctx)) }
    var renderScale by remember { mutableIntStateOf(Prefs.renderScale(ctx)) }
    var skipDark by remember { mutableStateOf(Prefs.autoSkipDark(ctx)) }
    var lock by remember { mutableStateOf(Prefs.animateOnLockScreen(ctx)) }
    var saver by remember { mutableStateOf(Prefs.pauseInBatterySaver(ctx)) }
    var hot by remember { mutableStateOf(Prefs.pauseWhenHot(ctx)) }
    var lowBattery by remember { mutableIntStateOf(Prefs.lowBatteryPercent(ctx)) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionCard(stringResource(R.string.presets_playback)) {
            ChoiceRow(
                stringResource(if (onDrop) R.string.presets_duration_max else R.string.presets_duration),
                listOf("15s" to 15, "30s" to 30, "1m" to 60, "2m" to 120, "5m" to 300),
                duration,
            ) {
                duration = it
                Prefs.setPresetDurationSec(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
            SwitchRow(stringResource(R.string.presets_new_track), null, newTrack) {
                newTrack = it
                Prefs.setSwitchOnNewTrack(ctx, it)
            }
            SwitchRow(stringResource(R.string.settings_drop), stringResource(R.string.settings_drop_sub), onDrop) {
                onDrop = it
                Prefs.setSwitchOnDrop(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
            SwitchRow(stringResource(R.string.settings_skip_dark), stringResource(R.string.settings_skip_dark_sub), skipDark) {
                skipDark = it
                Prefs.setAutoSkipDark(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
        }

        SectionCard(stringResource(R.string.settings_home_screen)) {
            SwitchRow(stringResource(R.string.settings_idle_motion), stringResource(R.string.settings_idle_motion_sub), idleMotion) {
                idleMotion = it
                Prefs.setIdleMotion(ctx, it)
                applyNow()
            }
            SwitchRow(stringResource(R.string.settings_touch), stringResource(R.string.settings_touch_sub), touch) {
                touch = it
                Prefs.setTouchEffects(ctx, it)
                applyNow()
            }
            if (touch) {
                ChipChoice(
                    stringResource(R.string.settings_touch_type),
                    listOf(
                        stringResource(R.string.effect_ripple) to 0,
                        stringResource(R.string.effect_rays) to 1,
                        stringResource(R.string.effect_kaleido) to 3,
                        stringResource(R.string.effect_random) to 4,
                    ),
                    effect,
                ) {
                    effect = it
                    Prefs.setTouchEffectType(ctx, it)
                    applyNow()
                }
                ChoiceRow(
                    stringResource(R.string.settings_touch_strength),
                    listOf(
                        stringResource(R.string.level_subtle) to 0.4f,
                        stringResource(R.string.level_normal) to 1.0f,
                        stringResource(R.string.level_strong) to 1.6f,
                    ),
                    touchStrength,
                ) {
                    touchStrength = it
                    Prefs.setTouchStrength(ctx, it)
                    applyNow()
                }
            }
            SwitchRow(stringResource(R.string.settings_dim), stringResource(R.string.settings_dim_sub), dimOn) {
                dimOn = it
                Prefs.setDimEnabled(ctx, it)
                applyNow()
            }
            if (dimOn) {
                ChoiceRow(
                    stringResource(R.string.settings_dim_level),
                    listOf("15%" to 15, "30%" to 30, "45%" to 45, "60%" to 60),
                    dimPct,
                ) {
                    dimPct = it
                    Prefs.setDimPercent(ctx, it)
                    applyNow()
                }
            }
            SwitchRow(stringResource(R.string.settings_edges), stringResource(R.string.settings_edges_sub), edgesOn) {
                edgesOn = it
                Prefs.setDarkenEdges(ctx, it)
                applyNow()
            }
            if (edgesOn) {
                ChoiceRow(
                    stringResource(R.string.settings_edge_height),
                    listOf(
                        stringResource(R.string.height_low) to 8,
                        stringResource(R.string.height_medium) to 14,
                        stringResource(R.string.height_high) to 20,
                        stringResource(R.string.height_max) to 26,
                    ),
                    edgeH,
                ) {
                    edgeH = it
                    Prefs.setEdgeHeightPercent(ctx, it)
                    applyNow()
                }
            }
        }

        // The wallpaper listens to these preferences itself.
        SectionCard(stringResource(R.string.settings_battery)) {
            ChoiceRow(stringResource(R.string.settings_fps), listOf("\u200E30 fps" to 30, "\u200E60 fps" to 60), fps) {
                fps = it
                Prefs.setFps(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
            Text(
                stringResource(R.string.settings_fps_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChoiceRow(
                stringResource(R.string.settings_render_scale),
                listOf("\u200E50%" to 50, "\u200E75%" to 75, stringResource(R.string.settings_render_full) to 100),
                renderScale,
            ) {
                renderScale = it
                Prefs.setRenderScale(ctx, it)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
            Text(
                stringResource(R.string.settings_render_scale_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SwitchRow(stringResource(R.string.settings_lock), null, lock) {
                lock = it
                Prefs.setAnimateOnLockScreen(ctx, it)
            }
            SwitchRow(stringResource(R.string.settings_saver), null, saver) {
                saver = it
                Prefs.setPauseInBatterySaver(ctx, it)
            }
            SwitchRow(stringResource(R.string.settings_hot), stringResource(R.string.settings_hot_sub), hot) {
                hot = it
                Prefs.setPauseWhenHot(ctx, it)
            }
            ChoiceRow(
                stringResource(R.string.settings_low_battery),
                listOf(stringResource(R.string.never) to 0, "15%" to 15, "20%" to 20, "30%" to 30),
                lowBattery,
            ) {
                lowBattery = it
                Prefs.setLowBatteryPercent(ctx, it)
            }
        }

        SectionCard(stringResource(R.string.settings_appearance)) {
            ChoiceRow(
                stringResource(R.string.settings_theme),
                listOf(
                    stringResource(R.string.theme_system) to Prefs.THEME_SYSTEM,
                    stringResource(R.string.theme_light) to Prefs.THEME_LIGHT,
                    stringResource(R.string.theme_dark) to Prefs.THEME_DARK,
                ),
                AppearanceState.mode,
            ) {
                AppearanceState.mode = it
                Prefs.setThemeMode(ctx, it)
            }
            if (Build.VERSION.SDK_INT >= 31) {
                SwitchRow(stringResource(R.string.settings_dynamic), stringResource(R.string.settings_dynamic_sub), AppearanceState.dynamic) {
                    AppearanceState.dynamic = it
                    Prefs.setDynamicColor(ctx, it)
                }
            }
        }

        SectionCard(stringResource(R.string.settings_shortcuts)) {
            if (AppActions.canPinWidgets(ctx)) {
                NavRow(stringResource(R.string.settings_add_small_widget)) {
                    AppActions.pinWidget(ctx, NextPresetWidget::class.java)
                }
                NavRow(stringResource(R.string.settings_add_row_widget)) {
                    AppActions.pinWidget(ctx, ButtonsWidget3::class.java)
                }
                NavRow(stringResource(R.string.settings_add_controls_widget)) {
                    AppActions.pinWidget(ctx, com.avshalom.milkdropwallpaper.PresetControlsWidget::class.java)
                }
            } else {
                Text(stringResource(R.string.settings_widgets_manual), style = MaterialTheme.typography.bodyMedium)
            }
            if (AppActions.canAddTile()) {
                NavRow(stringResource(R.string.settings_add_tile)) { AppActions.addTile(ctx) }
            }
        }

        SectionCard(stringResource(R.string.settings_wallpaper)) {
            NavRow(stringResource(R.string.action_set_wallpaper)) { AppActions.openWallpaperPicker(ctx) }
            NavRow(stringResource(R.string.perm_notif)) { AppActions.openNotificationAccess(ctx) }
        }

        SectionCard(stringResource(R.string.privacy_title)) {
            for (res in listOf(R.string.privacy_mic, R.string.privacy_notif, R.string.privacy_net)) {
                Text(
                    stringResource(res),
                    Modifier.padding(vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard(stringResource(R.string.settings_advanced)) {
            NavRow(stringResource(R.string.settings_diagnostics), stringResource(R.string.settings_diagnostics_sub)) {
                ctx.startActivity(Intent(ctx, DiagnosticsActivity::class.java))
            }
            Text(
                stringResource(R.string.settings_version, AppActions.versionName(ctx)),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
