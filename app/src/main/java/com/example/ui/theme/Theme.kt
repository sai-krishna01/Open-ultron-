package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalUltronAccent = staticCompositionLocalOf { UltronAccent.ULTRON }

private val UltronShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OpenUltronTheme(
    accent: UltronAccent = UltronAccent.ULTRON,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = accent.container,
        onPrimaryContainer = accent.secondary,
        secondary = accent.secondary,
        onSecondary = HudVoid,
        secondaryContainer = HudSurfaceElevated,
        onSecondaryContainer = HudTextPrimary,
        tertiary = StatusAmber,
        onTertiary = HudVoid,
        tertiaryContainer = StatusAmberContainer,
        onTertiaryContainer = StatusAmber,
        background = HudVoid,
        onBackground = HudTextPrimary,
        surface = HudSurface,
        onSurface = HudTextPrimary,
        surfaceVariant = HudSurfaceElevated,
        onSurfaceVariant = HudTextSecondary,
        surfaceContainerLowest = HudVoid,
        surfaceContainerLow = HudSurface,
        surfaceContainer = HudSurfaceElevated,
        surfaceContainerHigh = HudSurfaceHighest,
        surfaceContainerHighest = HudSurfaceHighest,
        outline = HudOutline,
        outlineVariant = HudOutlineSubtle,
        error = StatusDanger,
        onError = HudTextPrimary,
        errorContainer = StatusDangerContainer,
        onErrorContainer = StatusDanger
    )

    CompositionLocalProvider(LocalUltronAccent provides accent) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = UltronTypography,
            shapes = UltronShapes,
            content = content
        )
    }
}
