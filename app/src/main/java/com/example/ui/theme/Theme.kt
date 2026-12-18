package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.config.HologramThemePalette

private val RaphaelShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun RaphaelTheme(
    palette: HologramThemePalette = HologramThemePalette.CYAN_CORE,
    content: @Composable () -> Unit
) {
    val accent = when (palette) {
        HologramThemePalette.CYAN_CORE -> HoloCyan
        HologramThemePalette.ABYSSAL_SAPPHIRE -> HoloSapphire
        HologramThemePalette.MYSTERY_VIOLET -> HoloViolet
        HologramThemePalette.EMERALD_MATRIX -> HoloEmerald
    }

    val colorScheme = darkColorScheme(
        primary = accent,
        onPrimary = AbyssalVoid,
        primaryContainer = accent.copy(alpha = 0.16f),
        onPrimaryContainer = TextPrimary,
        secondary = HoloSapphire,
        onSecondary = AbyssalVoid,
        secondaryContainer = ElevatedHoloSurface,
        onSecondaryContainer = TextPrimary,
        tertiary = HoloViolet,
        onTertiary = Color.White,
        background = AbyssalVoid,
        onBackground = TextPrimary,
        surface = DeepSpaceSurface,
        onSurface = TextPrimary,
        surfaceVariant = ElevatedHoloSurface,
        onSurfaceVariant = TextSecondary,
        outline = HoloPanelBorder,
        error = HoloCrimson,
        onError = Color.White
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RaphaelTypography,
        shapes = RaphaelShapes,
        content = content
    )
}
