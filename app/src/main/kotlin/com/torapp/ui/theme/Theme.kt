package com.torapp.ui.theme

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.ColorScheme
import android.os.Build
import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// The logo's three colours: its play button, its bar and its background.
private val Violet = Color(0xFFA78BFA)
private val Teal = Color(0xFF5FD0C5)
private val Ink = Color(0xFF1A102E)
private val Amber = Color(0xFFF0C560)
private val Rose = Color(0xFFEE7D92)

private val DarkColors = darkColorScheme(
    primary = Violet,
    onPrimary = Ink,
    primaryContainer = Color(0xFF473183),
    onPrimaryContainer = Color(0xFFE7DBFF),
    secondary = Teal,
    onSecondary = Color(0xFF04211F),
    secondaryContainer = Color(0xFF17544F),
    onSecondaryContainer = Color(0xFFB7F2EC),
    tertiary = Amber,
    onTertiary = Color(0xFF2A1E00),
    background = Ink,
    onBackground = Color(0xFFF1ECFF),
    surface = Color(0xFF2B1D4A),
    onSurface = Color(0xFFF1ECFF),
    surfaceVariant = Color(0xFF3A2A60),
    onSurfaceVariant = Color(0xFFB9A9E0),
    surfaceContainerLowest = Color(0xFF140C24),
    surfaceContainerLow = Color(0xFF211539),
    surfaceContainer = Color(0xFF241741),
    surfaceContainerHigh = Color(0xFF2B1D4A),
    surfaceContainerHighest = Color(0xFF3A2A60),
    outline = Color(0xFF6A558F),
    outlineVariant = Color(0xFF4A3870),
    error = Rose,
    onError = Color(0xFF2A0A10),
    errorContainer = Color(0xFF4A1A24),
    onErrorContainer = Color(0xFFFFD9DF),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF6D4FD1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9DEFF),
    onPrimaryContainer = Color(0xFF22005D),
    secondary = Color(0xFF0F7A71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB7F2EC),
    onSecondaryContainer = Color(0xFF00201E),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color.White,
    background = Color(0xFFF6F2FF),
    onBackground = Color(0xFF1A102E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A102E),
    surfaceVariant = Color(0xFFEAE2FA),
    onSurfaceVariant = Color(0xFF4D4268),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF9FF),
    surfaceContainer = Color(0xFFEFE9FC),
    surfaceContainerHigh = Color(0xFFF4EFFD),
    surfaceContainerHighest = Color(0xFFEAE2FA),
    outline = Color(0xFF7B7094),
    outlineVariant = Color(0xFFD6CBEE),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

/**
 * Cards and bars here are drawn in the surface colour, which in the wallpaper
 * schemes matches the background; lift it so that they still show.
 */
private fun ColorScheme.lifted(): ColorScheme = copy(surface = surfaceContainer)

/** The same colours on black, with panels only just lifted off it. */
private fun ColorScheme.onBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color(0xFF0B0B0D),
    surfaceVariant = Color(0xFF19171E),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0D),
    surfaceContainer = Color(0xFF111014),
    surfaceContainerHigh = Color(0xFF17151B),
    surfaceContainerHighest = Color(0xFF1E1B23),
)

@Composable
fun TorAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            (if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
                .lifted()
        darkTheme -> DarkColors
        else -> LightColors
    }
    val colors = if (darkTheme && pureBlack) base.onBlack() else base
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Shows during transitions, so it follows the theme too.
            window.decorView.setBackgroundColor(colors.background.toArgb())
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = TorAppTypography,
        shapes = TorAppShapes,
        content = content,
    )
}
