package com.myassistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * iPhone-style "liquid glass" look.
 * - GlassBackdrop: soft colour glow behind everything, so the glass has something to show through.
 * - Modifier.glass(): translucent surface with a thin bright edge (no real blur, so it works on every Android version).
 * - GlassGroup / GroupRow: iOS grouped lists (rounded block, thin dividers, coloured icon tiles).
 */

private fun glassFill(dark: Boolean) = if (dark) Color(0xFFFFFFFF).copy(alpha = 0.075f) else Color(0xFFFFFFFF).copy(alpha = 0.62f)

private fun glassEdge(dark: Boolean) = Brush.linearGradient(
    if (dark) listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.14f))
    else listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.70f)),
    start = Offset(0f, 0f), end = Offset(400f, 400f)
)

/** A translucent glass surface with a thin lit edge. */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), strong: Boolean = false): Modifier {
    val dark = isSystemInDarkTheme()
    val fill = if (strong) glassFill(dark).copy(alpha = if (dark) 0.13f else 0.80f) else glassFill(dark)
    return this
        .clip(shape)
        .background(fill, shape)
        .border(BorderStroke(0.8.dp, glassEdge(dark)), shape)
}

/** The soft colour glow behind the whole app. */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = if (dark) listOf(Color(0xFF07070F), Color(0xFF0D0B1E)) else listOf(Color(0xFFF3F1FF), Color(0xFFE9F1FF))
    val a = if (dark) 0.40f else 0.38f
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(base))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun blob(color: Color, cx: Float, cy: Float, r: Float) =
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = a), Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
            blob(AuroraViolet, w * 0.15f, h * 0.10f, w * 0.85f)
            blob(AuroraBlue, w * 0.95f, h * 0.38f, w * 0.80f)
            blob(AuroraPink, w * 0.10f, h * 0.85f, w * 0.80f)
        }
        content()
    }
}

/** Small grey section title above a group, like iOS ("ACCOUNT"). */
@Composable
fun GroupTitle(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(start = 32.dp, end = 16.dp, top = 22.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Small grey note under a group. */
@Composable
fun GroupFooter(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 32.dp, end = 28.dp, top = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** An iOS grouped block: rounded glass, rows inside, thin dividers between them. */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).glass(RoundedCornerShape(20.dp)), content = content)
}

/** The thin line between two rows, starting after the icon like in iOS. */
@Composable
fun GroupDivider(inset: Boolean = true) {
    Box(
        Modifier.fillMaxWidth().padding(start = if (inset) 62.dp else 16.dp).height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    )
}

/** Rounded coloured square with anything white inside, the iOS Settings look. */
@Composable
fun IconTileBox(color: Color, content: @Composable () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.70f)))),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Rounded coloured square with a white icon. */
@Composable
fun IconTile(icon: ImageVector, color: Color) {
    IconTileBox(color) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp)) }
}

/** A row that opens something: tile, title, optional subtitle, optional value, arrow. */
@Composable
fun GroupRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    arrow: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value != null) {
            Text(value, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (arrow) {
            Spacer(Modifier.width(2.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

/** iOS-style green switch row. */
@Composable
fun GroupSwitch(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent, uncheckedBorderColor = Color.Transparent)
        )
    }
}

/** A plain text row inside a group (hints, values). */
@Composable
fun GroupText(text: String, color: Color = Color.Unspecified, weight: FontWeight? = null) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = weight)
}

/** A full-width centred text button inside a group, in the iOS blue. */
@Composable
fun GroupAction(text: String, color: Color = Color(0xFF0A84FF), onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
        Text(text, color = color, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun GroupGap(height: Int = 4) = Spacer(Modifier.height(height.dp))

/** Arrangement used by pages that stack groups. */
val GroupSpacing = Arrangement.spacedBy(0.dp)

val IosBlue = Color(0xFF0A84FF)
val IosGreen = Color(0xFF34C759)
val IosOrange = Color(0xFFFF9500)
val IosRed = Color(0xFFFF3B30)
val IosPurple = Color(0xFFAF52DE)
val IosPink = Color(0xFFFF2D55)
val IosTeal = Color(0xFF30B0C7)
val IosGrey = Color(0xFF8E8E93)
val IosIndigo = Color(0xFF5E5CE6)
val IosYellow = Color(0xFFFFCC00)

/** Translucent fill for Surface(color = ...) places. */
@Composable
fun glassSurface(strong: Boolean = false): Color {
    val dark = isSystemInDarkTheme()
    return if (strong) glassFill(dark).copy(alpha = if (dark) 0.13f else 0.80f) else glassFill(dark)
}

/** Thin lit edge for Surface(border = ...) places. */
@Composable
fun glassBorder(): BorderStroke = BorderStroke(0.8.dp, glassEdge(isSystemInDarkTheme()))

/** Page title with a back arrow, shared by the glass screens. */
@Composable
fun GlassHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.IconButton(onClick = onBack) {
            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}
