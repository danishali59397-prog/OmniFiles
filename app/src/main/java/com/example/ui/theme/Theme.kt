package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val OmniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OmniFilesTheme(
    accent: OmniAccent = OmniAccent.EMERALD,
    useDynamicColor: Boolean = false,
    pureOledBlack: Boolean = true,
    content: @Composable () -> Unit
) {
    val bg = if (pureOledBlack) OledBlack else OledSurface
    val surface = if (pureOledBlack) OledSurface else OledSurfaceContainer
    val container = if (pureOledBlack) OledSurfaceContainer else OledSurfaceHigh

    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current).copy(
            background = bg,
            surface = surface,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = container,
            surfaceContainerHigh = OledSurfaceHigh,
            surfaceContainerHighest = OledSurfaceHighest,
            outline = OledOutline,
            outlineVariant = OledOutlineVariant
        )
    } else {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = Color(0xFF001A11),
            primaryContainer = accent.container,
            onPrimaryContainer = accent.primary,
            secondary = CobaltBlue,
            onSecondary = Color(0xFF001C36),
            secondaryContainer = CobaltBlueContainer,
            onSecondaryContainer = CobaltBlue,
            tertiary = CyberViolet,
            onTertiary = Color(0xFF1B0A3F),
            tertiaryContainer = CyberVioletContainer,
            onTertiaryContainer = CyberViolet,
            error = CoralRed,
            onError = Color(0xFF2B0007),
            errorContainer = CoralRedContainer,
            onErrorContainer = CoralRed,
            background = bg,
            onBackground = TextPrimary,
            surface = surface,
            onSurface = TextPrimary,
            surfaceVariant = OledSurfaceHigh,
            onSurfaceVariant = TextSecondary,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = container,
            surfaceContainerHigh = OledSurfaceHigh,
            surfaceContainerHighest = OledSurfaceHighest,
            outline = OledOutline,
            outlineVariant = OledOutlineVariant
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OmniTypography,
        shapes = OmniShapes,
        content = content
    )
}
