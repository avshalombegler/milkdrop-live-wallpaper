package com.avshalom.milkdropwallpaper.ui

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.avshalom.milkdropwallpaper.Prefs
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The app's appearance settings as Compose state, so a change re-themes the open screen. */
object AppearanceState {
    var mode by mutableIntStateOf(Prefs.THEME_SYSTEM)
    var dynamic by mutableStateOf(true)

    fun load(ctx: Context) {
        mode = Prefs.themeMode(ctx)
        dynamic = Prefs.dynamicColor(ctx)
    }
}

/** True when the app should draw in its dark scheme. */
@Composable
fun appInDarkTheme(): Boolean = when (AppearanceState.mode) {
    Prefs.THEME_LIGHT -> false
    Prefs.THEME_DARK -> true
    else -> isSystemInDarkTheme()
}

/**
 * Material 3. Light/dark follows the device unless the user picked one; colors are the
 * system's dynamic (Material You) colors on Android 12+ unless turned off, then the
 * Material 3 baseline scheme.
 */
@Composable
fun MilkdropTheme(content: @Composable () -> Unit) {
    val dark = appInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && AppearanceState.dynamic ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp),
        ),
        content = content,
    )
}
