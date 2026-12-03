@file:OptIn(ExperimentalMaterial3Api::class)

package com.avshalom.milkdropwallpaper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.avshalom.milkdropwallpaper.ui.AppsScreen
import com.avshalom.milkdropwallpaper.ui.HomeScreen
import com.avshalom.milkdropwallpaper.ui.MilkdropTheme
import com.avshalom.milkdropwallpaper.ui.PresetsScreen
import com.avshalom.milkdropwallpaper.ui.SettingsScreen
import com.avshalom.milkdropwallpaper.ui.rememberTick

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MilkdropTheme { MilkdropApp() }
        }
    }
}

private enum class Tab(val label: Int, val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_nav_home),
    PRESETS(R.string.tab_presets, R.drawable.ic_nav_presets),
    APPS(R.string.tab_apps, R.drawable.ic_nav_apps),
    SETTINGS(R.string.tab_settings, R.drawable.ic_nav_settings),
}

@Composable
private fun MilkdropApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val tick by rememberTick()

    // Back from another tab returns to Home; back on Home leaves the app.
    BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (tab == Tab.HOME) R.string.app_name else tab.label))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(painterResource(t.icon), null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.HOME -> HomeScreen(tick)
                Tab.PRESETS -> PresetsScreen()
                Tab.APPS -> AppsScreen(tick)
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }
}
