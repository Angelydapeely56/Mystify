package io.github.angelydapeely56.mystify.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object MystifyPalette {
    val BgBase = Color(0xFF0E0E14)
    val AmbientDefault = Color(0xFF282648)
    val GlassFill = Color.White.copy(alpha = 0.08f)
    val GlassFillStrong = Color.White.copy(alpha = 0.13f)
    val GlassFillSubtle = Color.White.copy(alpha = 0.05f)
    val GlassBorder = Color.White.copy(alpha = 0.14f)
    val GlassBorderStrong = Color.White.copy(alpha = 0.22f)
    val FloatingBarBg = Color(0xE6181822)

    val Lavender = Color(0xFFD6C8FF)
    val LavenderDeep = Color(0xFF8C72F8)
    val Rose = Color(0xFFFF7BA5)
    val TextPrimary = Color(0xFFF6F5FA)
    val TextSecondary = Color(0xFFA7A6B8)
    val TextDim = Color(0xFF6F6E82)
    val Danger = Color(0xFFFF6B7A)

    val LikedGradient = listOf(Color(0xFFB39DFF), Color(0xFFE9E2FF))
}

val MystifyColorScheme = darkColorScheme(
    primary = MystifyPalette.Lavender,
    onPrimary = Color(0xFF1A1430),
    background = MystifyPalette.BgBase,
    onBackground = MystifyPalette.TextPrimary,
    surface = Color(0xFF161620),
    onSurface = MystifyPalette.TextPrimary,
    surfaceVariant = Color(0xFF222230),
    onSurfaceVariant = MystifyPalette.TextSecondary,
)

fun ambientColorFromRgb(raw: Long, fallback: Color = MystifyPalette.AmbientDefault): Color {
    val rgb = (raw and 0xFFFFFFL).toInt()
    if (rgb == 0) return fallback
    val r = ((rgb shr 16) and 0xFF) / 255f
    val g = ((rgb shr 8) and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    return Color(
        red = (r * 0.65f + 0.06f).coerceIn(0f, 1f),
        green = (g * 0.65f + 0.06f).coerceIn(0f, 1f),
        blue = (b * 0.65f + 0.08f).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

fun Modifier.glassSurface(
    corner: Dp = 16.dp,
    fill: Color = MystifyPalette.GlassFill,
    borderColor: Color = MystifyPalette.GlassBorder,
): Modifier = this.glassShape(RoundedCornerShape(corner), fill, borderColor)

fun Modifier.glassShape(
    shape: Shape,
    fill: Color = MystifyPalette.GlassFill,
    borderColor: Color = MystifyPalette.GlassBorder,
): Modifier = this
    .clip(shape)
    .background(fill, shape)
    .border(0.75.dp, borderColor, shape)

fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
