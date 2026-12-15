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

// Black, white and grey only. No accent colour anywhere; only errors keep a muted red.
private val JarvisDark = darkColorScheme(
    primary = Color(0xFFF2F2F2),
    onPrimary = Color(0xFF111111),
    primaryContainer = Color(0xFF2B2B2B),
    onPrimaryContainer = Color(0xFFF2F2F2),
    secondary = Color(0xFFD0D0D0),
    onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0xFF2B2B2B),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF111111),
    tertiaryContainer = Color(0xFF2B2B2B),
    onTertiaryContainer = Color(0xFFF2F2F2),
    background = Color(0xFF101010),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF101010),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF2E2E2E),
    onSurfaceVariant = Color(0xFFB5B5B5),
    surfaceTint = Color(0xFFF2F2F2),
    surfaceContainerLowest = Color(0xFF0A0A0A),
    surfaceContainerLow = Color(0xFF161616),
    surfaceContainer = Color(0xFF1C1C1C),
    surfaceContainerHigh = Color(0xFF252525),
    surfaceContainerHighest = Color(0xFF2F2F2F),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFE5A09B),
    onError = Color(0xFF3B0B08),
    errorContainer = Color(0xFF5A1A16),
    onErrorContainer = Color(0xFFF6D5D2)
)

private val JarvisLight = lightColorScheme(
    primary = Color(0xFF151515),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEBEBEB),
    onPrimaryContainer = Color(0xFF151515),
    secondary = Color(0xFF3D3D3D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFEFEF),
    onSecondaryContainer = Color(0xFF151515),
    tertiary = Color(0xFF5A5A5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEBEBEB),
    onTertiaryContainer = Color(0xFF151515),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF151515),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF151515),
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF5C5C5C),
    surfaceTint = Color(0xFF151515),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F8F8),
    surfaceContainer = Color(0xFFF3F3F3),
    surfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFFE6E6E6),
    outline = Color(0xFF7A7A7A),
    outlineVariant = Color(0xFFD4D4D4),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val JarvisShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Plain black and white, light and dark. Follows the phone's dark mode. */
@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) JarvisDark else JarvisLight,
        shapes = JarvisShapes,
        content = content
    )
}
