package com.avshalom.milkdropwallpaper.ui

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
 * classic blue scheme below.
 */
@Composable
fun MilkdropTheme(content: @Composable () -> Unit) {
    val dark = appInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && AppearanceState.dynamic ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> BlueDark
        else -> BlueLight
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

// Classic blue (seed #1A73E8), generated with Material Color Utilities (fidelity scheme),
// used when dynamic colors are off or unavailable.
private val BlueLight = lightColorScheme(
    primary = Color(0xFF005BBF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1A73E8),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFFADC7FF),
    secondary = Color(0xFF475E8C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB2C9FE),
    onSecondaryContainer = Color(0xFF3D5481),
    tertiary = Color(0xFF9E4300),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC55500),
    onTertiaryContainer = Color(0xFF0E0200),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C23),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C23),
    surfaceVariant = Color(0xFFDEE2F2),
    onSurfaceVariant = Color(0xFF414754),
    surfaceTint = Color(0xFF005BC0),
    inverseSurface = Color(0xFF2D3038),
    inverseOnSurface = Color(0xFFEFF0FA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    outline = Color(0xFF727785),
    outlineVariant = Color(0xFFC1C6D6),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF9F9FF),
    surfaceContainer = Color(0xFFECEDF7),
    surfaceContainerHigh = Color(0xFFE6E8F2),
    surfaceContainerHighest = Color(0xFFE0E2EC),
    surfaceContainerLow = Color(0xFFF2F3FD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD8D9E3),
)

private val BlueDark = darkColorScheme(
    primary = Color(0xFFADC7FF),
    onPrimary = Color(0xFF002E68),
    primaryContainer = Color(0xFF1A73E8),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF005BC0),
    secondary = Color(0xFFAFC7FB),
    onSecondary = Color(0xFF15305B),
    secondaryContainer = Color(0xFF2E4673),
    onSecondaryContainer = Color(0xFF9EB5E8),
    tertiary = Color(0xFFFFB691),
    onTertiary = Color(0xFF552100),
    tertiaryContainer = Color(0xFFC55500),
    onTertiaryContainer = Color(0xFF0E0200),
    background = Color(0xFF10131A),
    onBackground = Color(0xFFE0E2EC),
    surface = Color(0xFF10131A),
    onSurface = Color(0xFFE0E2EC),
    surfaceVariant = Color(0xFF414754),
    onSurfaceVariant = Color(0xFFC1C6D6),
    surfaceTint = Color(0xFFADC7FF),
    inverseSurface = Color(0xFFE0E2EC),
    inverseOnSurface = Color(0xFF2D3038),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8B909F),
    outlineVariant = Color(0xFF414754),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF363941),
    surfaceContainer = Color(0xFF1D2027),
    surfaceContainerHigh = Color(0xFF272A31),
    surfaceContainerHighest = Color(0xFF32353C),
    surfaceContainerLow = Color(0xFF191C23),
    surfaceContainerLowest = Color(0xFF0B0E15),
    surfaceDim = Color(0xFF10131A),
)
