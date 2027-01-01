package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val OmniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun OmniFilesTheme(
    accent: OmniAccent = OmniAccent.EMERALD,
    useDynamicColor: Boolean = false,
    pureOledBlack: Boolean = true,
    useLightMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val colorScheme = if (useLightMode) {
        if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicLightColorScheme(context).copy(
                background = LightCanvas,
                surface = LightSurface,
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = LightSurface,
                surfaceContainer = LightSurface,
                surfaceContainerHigh = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
                outline = LightOutline,
                outlineVariant = LightOutline
            )
        } else {
            lightColorScheme(
                primary = LightAccentTeal,
                onPrimary = Color.White,
                primaryContainer = LightAccentTealContainer,
                onPrimaryContainer = Color(0xFF134B45),
                secondary = Color(0xFF4A7BB8),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFDDE8F6),
                onSecondaryContainer = Color(0xFF1E3A5F),
                tertiary = Color(0xFF7766BD),
                onTertiary = Color.White,
                tertiaryContainer = Color(0xFFE9E4F8),
                onTertiaryContainer = Color(0xFF332761),
                error = LightCoralRed,
                onError = Color.White,
                errorContainer = LightCoralRedContainer,
                onErrorContainer = Color(0xFF6B1E25),
                background = LightCanvas,
                onBackground = LightTextPrimary,
                surface = LightSurface,
                onSurface = LightTextPrimary,
                surfaceVariant = LightSurfaceHigh,
                onSurfaceVariant = LightTextSecondary,
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = LightSurface,
                surfaceContainer = LightSurface,
                surfaceContainerHigh = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
                outline = LightOutline,
                outlineVariant = LightOutline
            )
        }
    } else {
        val bg = if (pureOledBlack) OledBlack else Color(0xFF14181D)
        val surface = OledSurface
        val high = OledSurfaceHigh

        if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicDarkColorScheme(context).copy(
                background = bg,
                surface = surface,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surface,
                surfaceContainer = surface,
                surfaceContainerHigh = high,
                surfaceContainerHighest = OledSurfaceHighest,
                outline = OledOutline,
                outlineVariant = OledOutlineVariant
            )
        } else {
            darkColorScheme(
                primary = accent.primary,
                onPrimary = Color(0xFF0E2120),
                primaryContainer = accent.container,
                onPrimaryContainer = accent.primary,
                secondary = CobaltBlue,
                onSecondary = Color(0xFF102235),
                secondaryContainer = CobaltBlueContainer,
                onSecondaryContainer = CobaltBlue,
                tertiary = CyberViolet,
                onTertiary = Color(0xFF1F1938),
                tertiaryContainer = CyberVioletContainer,
                onTertiaryContainer = CyberViolet,
                error = CoralRed,
                onError = Color(0xFF2B1214),
                errorContainer = CoralRedContainer,
                onErrorContainer = CoralRed,
                background = bg,
                onBackground = TextPrimary,
                surface = surface,
                onSurface = TextPrimary,
                surfaceVariant = high,
                onSurfaceVariant = TextSecondary,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surface,
                surfaceContainer = surface,
                surfaceContainerHigh = high,
                surfaceContainerHighest = OledSurfaceHighest,
                outline = OledOutline,
                outlineVariant = OledOutlineVariant
            )
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OmniTypography,
        shapes = OmniShapes,
        content = content
    )
}
