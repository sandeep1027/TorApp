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

private val Violet = Color(0xFFA78BFA)
private val VioletBright = Color(0xFFD8B4FE)
private val Teal = Color(0xFF5FD0C5)
private val Amber = Color(0xFFF0C560)
private val Rose = Color(0xFFEE7D92)
private val Mint = Color(0xFF86D6A2)

private val DarkColors = darkColorScheme(
    primary = Violet,
    onPrimary = Color(0xFF1A102E),
    primaryContainer = Color(0xFF33245C),
    onPrimaryContainer = VioletBright,
    secondary = Teal,
    onSecondary = Color(0xFF04211F),
    secondaryContainer = Color(0xFF123A37),
    onSecondaryContainer = Color(0xFFB7F2EC),
    tertiary = Amber,
    onTertiary = Color(0xFF2A1E00),
    background = Color(0xFF0E0B14),
    onBackground = Color(0xFFE9E4F5),
    surface = Color(0xFF171221),
    onSurface = Color(0xFFE9E4F5),
    surfaceVariant = Color(0xFF241C33),
    onSurfaceVariant = Color(0xFFB9A7E6),
    outline = Color(0xFF4A3D63),
    outlineVariant = Color(0xFF332A45),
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
    secondary = Color(0xFF0F6F68),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB7F2EC),
    onSecondaryContainer = Color(0xFF00201E),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color.White,
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1B1726),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1726),
    surfaceVariant = Color(0xFFEDE6F7),
    onSurfaceVariant = Color(0xFF4A4260),
    outline = Color(0xFF7B7390),
    outlineVariant = Color(0xFFD5CCE5),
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
