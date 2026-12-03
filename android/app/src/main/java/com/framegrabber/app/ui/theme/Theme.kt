package com.framegrabber.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = OnAmber,
    primaryContainer = AmberContainer,
    onPrimaryContainer = OnAmberContainer,
    secondary = Paper,
    onSecondary = Ink,
    secondaryContainer = SurfaceContainerHigh,
    onSecondaryContainer = Paper,
    tertiary = Sage,
    onTertiary = OnSage,
    tertiaryContainer = SageContainer,
    onTertiaryContainer = OnSageContainer,
    background = Ink,
    onBackground = Paper,
    surface = Surface,
    onSurface = Paper,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = Muted,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    outline = Outline,
    outlineVariant = OutlineVariant,
    error = Rust,
    onError = OnRust,
    errorContainer = RustContainer,
    onErrorContainer = OnRustContainer,
    scrim = Ink,
)

private val LightColors = lightColorScheme(
    primary = DaylightAmber,
    onPrimary = DaylightOnAmber,
    primaryContainer = DaylightAmberContainer,
    onPrimaryContainer = DaylightOnAmberContainer,
    secondary = DaylightInk,
    onSecondary = DaylightSurface,
    secondaryContainer = DaylightContainer,
    onSecondaryContainer = DaylightInk,
    tertiary = DaylightSage,
    onTertiary = DaylightSurface,
    tertiaryContainer = DaylightSageContainer,
    onTertiaryContainer = DaylightInk,
    background = Daylight,
    onBackground = DaylightInk,
    surface = DaylightSurface,
    onSurface = DaylightInk,
    surfaceVariant = DaylightContainer,
    onSurfaceVariant = DaylightMuted,
    surfaceContainer = DaylightContainer,
    surfaceContainerHigh = DaylightContainerHigh,
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineSoft,
    error = DaylightRust,
    onError = DaylightSurface,
    errorContainer = DaylightRustContainer,
    onErrorContainer = DaylightInk,
)

/**
 * The app is dark by default. A tool that reads a screen frame by frame is used in dim rooms,
 * and a dark ground keeps the photographs the only bright thing on the display.
 */
@Composable
fun FrameGrabberTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content,
    )
}
