package com.avshalom.milkdropwallpaper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.avshalom.milkdropwallpaper.AppActions
import com.avshalom.milkdropwallpaper.PlaybackMonitor
import com.avshalom.milkdropwallpaper.Prefs
import com.avshalom.milkdropwallpaper.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MediaApp(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun AppsScreen(tick: Long) {
    val ctx = LocalContext.current
    val hasNotif = remember(tick) { AppActions.hasNotificationAccess(ctx) }
    val iconPx = (40 * ctx.resources.displayMetrics.density).toInt()
    val apps by produceState(emptyList<MediaApp>()) {
        value = withContext(Dispatchers.IO) {
            PlaybackMonitor.mediaApps(ctx).map { (pkg, label) ->
                MediaApp(pkg, label, AppActions.appIcon(ctx, pkg, iconPx)?.asImageBitmap())
            }
        }
    }
    var blocked by remember { mutableStateOf(Prefs.blocked(ctx)) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!hasNotif) {
            SectionCard(stringResource(R.string.apps_need_access_title)) {
                Text(stringResource(R.string.apps_need_access_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = { AppActions.openNotificationAccess(ctx) }) {
                    Text(stringResource(R.string.perm_notif))
                }
            }
        }
        SectionCard(stringResource(R.string.apps_title)) {
            Text(
                stringResource(R.string.apps_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            for (app in apps) {
                val on = app.pkg !in blocked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            Prefs.setAllowed(ctx, app.pkg, !on)
                            blocked = Prefs.blocked(ctx)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (app.icon != null) {
                        Image(app.icon, null, Modifier.size(40.dp))
                    } else {
                        Spacer(Modifier.size(40.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = on, onCheckedChange = {
                        Prefs.setAllowed(ctx, app.pkg, it)
                        blocked = Prefs.blocked(ctx)
                    })
                }
            }
        }
    }
}
