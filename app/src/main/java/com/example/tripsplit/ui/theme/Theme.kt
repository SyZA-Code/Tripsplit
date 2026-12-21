package com.example.tripsplit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// A deliberately small palette: neutral surfaces, one calm green accent.
private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7EDE5),
    onPrimaryContainer = Color(0xFF0B3A2F),
    secondaryContainer = Color(0xFFE7ECEA),
    onSecondaryContainer = Color(0xFF1B2421),
    background = Color(0xFFFAFAF9),
    onBackground = Color(0xFF1A1C1B),
    surface = Color(0xFFFAFAF9),
    onSurface = Color(0xFF1A1C1B),
    surfaceVariant = Color(0xFFEFF1F0),
    onSurfaceVariant = Color(0xFF5F6663),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF4F5F4),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    outline = Color(0xFFC4C9C7),
    outlineVariant = Color(0xFFE3E6E4),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD5BF),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF1F4E42),
    onPrimaryContainer = Color(0xFFD7EDE5),
    secondaryContainer = Color(0xFF2B3330),
    onSecondaryContainer = Color(0xFFDDE4E1),
    background = Color(0xFF121413),
    onBackground = Color(0xFFE2E3E2),
    surface = Color(0xFF121413),
    onSurface = Color(0xFFE2E3E2),
    surfaceVariant = Color(0xFF232826),
    onSurfaceVariant = Color(0xFFA3ABA7),
    surfaceContainerLow = Color(0xFF1A1D1C),
    surfaceContainer = Color(0xFF1E2120),
    surfaceContainerHigh = Color(0xFF242826),
    outline = Color(0xFF59605D),
    outlineVariant = Color(0xFF2E3431),
)

/**
 * App theme. Dynamic (wallpaper) color is intentionally off so the app keeps its calm,
 * consistent look on every device.
 */
@Composable
fun TripSplitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = TripSplitTypography,
        content = content,
    )
}
