package com.mystify.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mystify.android.domain.model.AppSettings
import com.mystify.android.domain.model.Skin

@Immutable
data class ThemePreset(
    val id: String,
    val name: String,
    val base: Color,
    val panel: Color,
    val raised: Color,
    val hover: Color,
    val text: Color,
    val muted: Color,
    val accent: Color
)

object MystifyPresets {
    val defaultSpotify = ThemePreset(
        id = "default",
        name = "Mystify Default",
        base = Color(0xFF000000),
        panel = Color(0xFF121212),
        raised = Color(0xFF1E1E1E),
        hover = Color(0xFF2A2A2A),
        text = Color(0xFFFFFFFF),
        muted = Color(0xFFB3B3B3),
        accent = Color(0xFF1ED760)
    )

    val defaultGlass = ThemePreset(
        id = "default",
        name = "Liquid Glass",
        base = Color(0xFF100F27),
        panel = Color(0xFF221C3F),
        raised = Color(0xFF332959),
        hover = Color(0xFF453875),
        text = Color(0xFFFFFFFF),
        muted = Color(0xFFC5BFE0),
        accent = Color(0xFFF39ACF)
    )

    // Matches Mystify desktop presets in crates/mystify/src/themes.rs
    val gallery: List<ThemePreset> = listOf(
        ThemePreset("default", "Default", Color(0xFF100F27), Color(0xFF1E1B36), Color(0xFF2D274D), Color(0xFF3E3666), Color(0xFFFFFFFF), Color(0xFFB9B5D1), Color(0xFF1ED760)),
        ThemePreset("catppuccin", "Catppuccin Mocha", Color(0xFF11111B), Color(0xFF1E1E2E), Color(0xFF313244), Color(0xFF45475A), Color(0xFFCDD6F4), Color(0xFFB4BBD6), Color(0xFFCBA6F7)),
        ThemePreset("dracula", "Dracula", Color(0xFF191A21), Color(0xFF282A36), Color(0xFF363948), Color(0xFF44475A), Color(0xFFF8F8F2), Color(0xFFB9BFDA), Color(0xFFBD93F9)),
        ThemePreset("nord", "Nord", Color(0xFF242933), Color(0xFF2E3440), Color(0xFF3B4252), Color(0xFF434C5E), Color(0xFFECEFF4), Color(0xFFC3CBD9), Color(0xFF88C0D0)),
        ThemePreset("gruvbox", "Gruvbox", Color(0xFF1D2021), Color(0xFF282828), Color(0xFF3C3836), Color(0xFF504945), Color(0xFFEBDBB2), Color(0xFFC9BAA0), Color(0xFFFABD2F)),
        ThemePreset("tokyo-night", "Tokyo Night", Color(0xFF13131A), Color(0xFF1A1B26), Color(0xFF292E42), Color(0xFF3B4261), Color(0xFFC0CAF5), Color(0xFFA9B1D6), Color(0xFF7AA2F7)),
        ThemePreset("rose-pine", "Rosé Pine", Color(0xFF13111C), Color(0xFF1F1D2E), Color(0xFF2A2740), Color(0xFF403D52), Color(0xFFE0DEF4), Color(0xFFAAA6C3), Color(0xFFEBBCBA)),
        ThemePreset("everforest", "Everforest", Color(0xFF1E2326), Color(0xFF2D353B), Color(0xFF36403F), Color(0xFF434E53), Color(0xFFE0D5BA), Color(0xFFB5BFB0), Color(0xFFA7C080)),
        ThemePreset("solarized", "Solarized Dark", Color(0xFF00212B), Color(0xFF002B36), Color(0xFF073642), Color(0xFF11485A), Color(0xFFEEE8D5), Color(0xFFA3B1B1), Color(0xFF2AA198)),
        ThemePreset("one-dark", "One Dark", Color(0xFF1B1E23), Color(0xFF282C34), Color(0xFF353B45), Color(0xFF3E4451), Color(0xFFDCE0E8), Color(0xFFB3BAC6), Color(0xFF61AFEF)),
        ThemePreset("midnight", "Midnight", Color(0xFF000000), Color(0xFF0A0A0A), Color(0xFF181818), Color(0xFF262626), Color(0xFFFFFFFF), Color(0xFFB0B0B0), Color(0xFFE8E8E8)),
        ThemePreset("synthwave", "Synthwave", Color(0xFF150D26), Color(0xFF241B3A), Color(0xFF352954), Color(0xFF473870), Color(0xFFFFFFFF), Color(0xFFC0B3E0), Color(0xFFFF7EDB)),
        ThemePreset("ocean", "Ocean", Color(0xFF06141F), Color(0xFF0B2030), Color(0xFF123047), Color(0xFF1B4260), Color(0xFFE6F4FF), Color(0xFF9CBDD4), Color(0xFF38BDF8)),
        ThemePreset("sunset", "Sunset", Color(0xFF1A0E14), Color(0xFF28141D), Color(0xFF3D1F2A), Color(0xFF55293A), Color(0xFFFFEEE6), Color(0xFFDAB3AB), Color(0xFFFF8A5C)),
        ThemePreset("forest", "Forest", Color(0xFF0B1510), Color(0xFF12211A), Color(0xFF1C3227), Color(0xFF274436), Color(0xFFE9F5EC), Color(0xFFA3C2AE), Color(0xFF5FD38D)),
        ThemePreset("cherry", "Cherry", Color(0xFF17090E), Color(0xFF240F16), Color(0xFF3A1823), Color(0xFF522232), Color(0xFFFFE9EE), Color(0xFFDCAEB9), Color(0xFFFF6B95))
    )

    fun find(id: String, skin: Skin): ThemePreset {
        if (id == "default") {
            return if (skin == Skin.GLASS) defaultGlass else defaultSpotify
        }
        return gallery.firstOrNull { it.id == id }
            ?: if (skin == Skin.GLASS) defaultGlass else defaultSpotify
    }
}

@Immutable
data class MystifyColors(
    val skin: Skin,
    val bgBase: Color,
    val bgGradientTop: Color,
    val bgGlow: Color,
    val bgPanel: Color,
    val bgRaised: Color,
    val bgHover: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textFaint: Color,
    val accent: Color,
    val inkOnAccent: Color,
    val borderSubtle: Color,
    val imageOutline: Color,
    val error: Color,
    val isGlass: Boolean
)

object MystifySpacing {
    val ScreenPadding = 16.dp
    val GroupGap = 20.dp
    val ItemGap = 12.dp
    val TightGap = 8.dp
    val PanelRadius = 16.dp
    val CardRadius = 16.dp
    val InnerRadius = 8.dp
    val MinTouchTarget = 48.dp
    val BottomPlayerClearance = 164.dp
}

fun contrastInkOn(background: Color): Color {
    return if (background.luminance() > 0.42f) Color(0xFF0A0A0C) else Color(0xFFFFFFFF)
}

fun buildMystifyColors(settings: AppSettings, dynamicAccent: Color? = null): MystifyColors {
    val preset = MystifyPresets.find(settings.presetId, settings.skin)
    val accent = if (settings.dynamicAccent && dynamicAccent != null) dynamicAccent else preset.accent
    val isGlass = settings.skin == Skin.GLASS
    val clampedAlpha = settings.glassOpacity.coerceIn(0.35f, 0.92f)
    val bgTop = if (isGlass) lerp(preset.panel, preset.raised, 0.5f) else preset.base
    val glassFill = if (isGlass) {
        Color.White.copy(alpha = 0.08f + (1f - clampedAlpha) * 0.08f)
    } else {
        preset.panel
    }
    val glassStroke = if (isGlass) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.07f)
    }
    return MystifyColors(
        skin = settings.skin,
        bgBase = preset.base,
        bgGradientTop = bgTop,
        bgGlow = accent.copy(alpha = if (isGlass) 0.22f else 0.10f),
        bgPanel = preset.panel,
        bgRaised = preset.raised,
        bgHover = preset.hover,
        glassSurface = glassFill,
        glassBorder = glassStroke,
        textPrimary = preset.text,
        textSecondary = preset.muted,
        textFaint = lerp(preset.muted, preset.panel, 0.35f),
        accent = accent,
        inkOnAccent = contrastInkOn(accent),
        borderSubtle = Color.White.copy(alpha = 0.08f),
        imageOutline = Color.White.copy(alpha = 0.10f),
        error = Color(0xFFFF6B6B),
        isGlass = isGlass
    )
}

val LocalMystifyColors = staticCompositionLocalOf {
    buildMystifyColors(AppSettings())
}

private val MystifyTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun MystifyTheme(
    settings: AppSettings,
    dynamicAccent: Color? = null,
    content: @Composable () -> Unit
) {
    val colors = remember(
        settings.skin,
        settings.presetId,
        settings.dynamicAccent,
        settings.glassOpacity,
        dynamicAccent
    ) {
        buildMystifyColors(settings, dynamicAccent)
    }
    val scheme = remember(colors) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.inkOnAccent,
            background = colors.bgBase,
            onBackground = colors.textPrimary,
            surface = colors.bgPanel,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.bgRaised,
            onSurfaceVariant = colors.textSecondary,
            error = colors.error,
            onError = Color(0xFF140505),
            outline = colors.borderSubtle
        )
    }

    CompositionLocalProvider(LocalMystifyColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MystifyTypography,
            content = content
        )
    }
}
