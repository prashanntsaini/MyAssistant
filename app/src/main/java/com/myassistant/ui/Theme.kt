package com.myassistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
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
    background = Color(0xFF000000),
    onBackground = Color(0xFFECECF5),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFECECF5),
    surfaceVariant = Color(0xFF262638),
    onSurfaceVariant = Color(0xFFB4B4C8),
    surfaceTint = Color(0xFF9A8CFF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0E0E12),
    surfaceContainer = Color(0xFF16161B),
    surfaceContainerHigh = Color(0xFF1F1F26),
    surfaceContainerHighest = Color(0xFF2A2A33),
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
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111114),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111114),
    surfaceVariant = Color(0xFFE8E6F5),
    onSurfaceVariant = Color(0xFF5A5A75),
    surfaceTint = Color(0xFF5B4BE0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF1F1F4),
    surfaceContainerHigh = Color(0xFFEBEBEF),
    surfaceContainerHighest = Color(0xFFE4E4E9),
    outline = Color(0xFF7A7A96),
    outlineVariant = Color(0xFFD6D4EA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private fun shapesFor(level: Int): Shapes = when (level) {
    0 -> Shapes(
        extraSmall = RoundedCornerShape(2.dp), small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(8.dp), extraLarge = RoundedCornerShape(12.dp)
    )
    2 -> Shapes(
        extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(20.dp), medium = RoundedCornerShape(28.dp),
        large = RoundedCornerShape(36.dp), extraLarge = RoundedCornerShape(48.dp)
    )
    else -> Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)
    )
}

private fun typographyFor(style: Int, bold: Boolean, spacing: Float): Typography {
    val base = Typography()
    if (style == 0 && !bold && spacing == 0f) return base
    val family = DevPrefs.fontFamilyOf(style) ?: FontFamily.Default
    fun TextStyle.f(): TextStyle = copy(
        fontFamily = family, fontWeight = if (bold) FontWeight.Bold else fontWeight,
        letterSpacing = if (spacing != 0f) spacing.sp else letterSpacing
    )
    return base.copy(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f(), headlineMedium = base.headlineMedium.f(), headlineSmall = base.headlineSmall.f(),
        titleLarge = base.titleLarge.f(), titleMedium = base.titleMedium.f(), titleSmall = base.titleSmall.f(),
        bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
        labelLarge = base.labelLarge.f(), labelMedium = base.labelMedium.f(), labelSmall = base.labelSmall.f()
    )
}

/** True when the app is dark: follows the phone, unless Developer options force light or dark. */
@Composable
fun appIsDark(): Boolean = when (DevPrefs.themeMode.value) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

/** Aurora theme, light and dark. Follows the phone's dark mode unless Developer options say otherwise. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    DevPrefs.init(LocalContext.current)
    val dark = appIsDark()
    var scheme = if (dark) AppDark else AppLight
    DevPrefs.accents.getOrNull(DevPrefs.accent.value)?.base?.let { c ->
        scheme = if (dark) {
            val p = lerp(c, Color.White, 0.28f)
            scheme.copy(
                primary = p, onPrimary = Color(0xFF101010), primaryContainer = lerp(Color.Black, c, 0.4f),
                onPrimaryContainer = lerp(Color.White, c, 0.2f), surfaceTint = p
            )
        } else {
            scheme.copy(
                primary = c, onPrimary = Color.White, primaryContainer = lerp(Color.White, c, 0.18f),
                onPrimaryContainer = lerp(Color.Black, c, 0.45f), surfaceTint = c
            )
        }
    }
    if (!dark && DevPrefs.lightTone.value != 0) {
        val tone = if (DevPrefs.lightTone.value == 1) Color(0xFFFBF6EE) else Color(0xFFF1F6FD)
        scheme = scheme.copy(background = tone, surface = tone, surfaceContainerLowest = tone)
    }
    if (dark && !DevPrefs.pureBlack.value) {
        val grey = Color(0xFF121218)
        scheme = scheme.copy(
            background = grey, surface = grey, surfaceContainerLowest = grey,
            surfaceContainerLow = Color(0xFF1A1A21), surfaceContainer = Color(0xFF202028)
        )
    }
    val density = LocalDensity.current
    val shapes = remember(DevPrefs.corners.value) { shapesFor(DevPrefs.corners.value) }
    val typography = remember(DevPrefs.fontStyle.value, DevPrefs.boldText.value, DevPrefs.letterSpacing.value) {
        typographyFor(DevPrefs.fontStyle.value, DevPrefs.boldText.value, DevPrefs.letterSpacing.value)
    }
    DevWindowEffects(dark)
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * DevPrefs.uiScale.value, density.fontScale * DevPrefs.textScale.value)
    ) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = typography, content = content)
    }
}
