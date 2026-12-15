package com.myassistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Aurora look: deep midnight surfaces in dark mode, soft lavender-white in light mode, one indigo-violet accent.
private val AppDark = darkColorScheme(
    primary = Color(0xFF9A8CFF),
    onPrimary = Color(0xFF14103A),
    primaryContainer = Color(0xFF2A2563),
    onPrimaryContainer = Color(0xFFE3DFFF),
    secondary = Color(0xFF7FB2FF),
    onSecondary = Color(0xFF0A1B3A),
    secondaryContainer = Color(0xFF1E2A4A),
    onSecondaryContainer = Color(0xFFDCE8FF),
    tertiary = Color(0xFFF08CC8),
    onTertiary = Color(0xFF3A0F2A),
    tertiaryContainer = Color(0xFF4A1F3A),
    onTertiaryContainer = Color(0xFFFFD8EE),
    background = Color(0xFF0B0B14),
    onBackground = Color(0xFFECECF5),
    surface = Color(0xFF0B0B14),
    onSurface = Color(0xFFECECF5),
    surfaceVariant = Color(0xFF262638),
    onSurfaceVariant = Color(0xFFB4B4C8),
    surfaceTint = Color(0xFF9A8CFF),
    surfaceContainerLowest = Color(0xFF07070E),
    surfaceContainerLow = Color(0xFF111120),
    surfaceContainer = Color(0xFF171728),
    surfaceContainerHigh = Color(0xFF202034),
    surfaceContainerHighest = Color(0xFF2A2A42),
    outline = Color(0xFF8686A0),
    outlineVariant = Color(0xFF34344C),
    error = Color(0xFFFF9C94),
    onError = Color(0xFF3B0B08),
    errorContainer = Color(0xFF5A1A16),
    onErrorContainer = Color(0xFFF6D5D2)
)

private val AppLight = lightColorScheme(
    primary = Color(0xFF5B4BE0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E2FF),
    onPrimaryContainer = Color(0xFF1B1259),
    secondary = Color(0xFF2F6BDB),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE8FF),
    onSecondaryContainer = Color(0xFF0A1B3A),
    tertiary = Color(0xFFC2398F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8EE),
    onTertiaryContainer = Color(0xFF3A0F2A),
    background = Color(0xFFFAF9FF),
    onBackground = Color(0xFF16162A),
    surface = Color(0xFFFAF9FF),
    onSurface = Color(0xFF16162A),
    surfaceVariant = Color(0xFFE8E6F5),
    onSurfaceVariant = Color(0xFF5A5A75),
    surfaceTint = Color(0xFF5B4BE0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F2FF),
    surfaceContainer = Color(0xFFEFEDFC),
    surfaceContainerHigh = Color(0xFFE9E7F9),
    surfaceContainerHighest = Color(0xFFE2E0F4),
    outline = Color(0xFF7A7A96),
    outlineVariant = Color(0xFFD6D4EA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Aurora theme, light and dark. Follows the phone's dark mode. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) AppDark else AppLight,
        shapes = AppShapes,
        content = content
    )
}
