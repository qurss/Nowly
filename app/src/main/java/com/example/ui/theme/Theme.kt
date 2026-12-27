package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = CoralPrimary,
    onPrimary = Color.White,
    primaryContainer = CoralContainerLight,
    onPrimaryContainer = CoralOnContainerLight,
    secondary = MintSecondary,
    onSecondary = Color.White,
    secondaryContainer = MintContainerLight,
    onSecondaryContainer = MintOnContainerLight,
    tertiary = CobaltTertiary,
    onTertiary = Color.White,
    tertiaryContainer = CobaltContainerLight,
    onTertiaryContainer = CobaltOnContainerLight,
    background = AlabasterBg,
    onBackground = MidnightInk,
    surface = AlabasterSurface,
    onSurface = MidnightInk,
    surfaceVariant = AlabasterSurfaceLow,
    onSurfaceVariant = MutedInk,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = AlabasterSurfaceLow,
    surfaceContainer = AlabasterSurface,
    surfaceContainerHigh = AlabasterSurfaceHigh,
    surfaceContainerHighest = AlabasterOutlineVar,
    outline = AlabasterOutline,
    outlineVariant = AlabasterOutlineVar,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = Color(0xFF7A271A),
)

private val DarkColors = darkColorScheme(
    primary = CoralPrimaryDark,
    onPrimary = Color(0xFF2D0701),
    primaryContainer = CoralContainerDark,
    onPrimaryContainer = CoralOnContainerDark,
    secondary = MintSecondaryDark,
    onSecondary = Color(0xFF002114),
    secondaryContainer = MintContainerDark,
    onSecondaryContainer = MintOnContainerDark,
    tertiary = CobaltTertiaryDark,
    onTertiary = Color(0xFF0F0A4A),
    tertiaryContainer = CobaltContainerDark,
    onTertiaryContainer = CobaltOnContainerDark,
    background = ObsidianBg,
    onBackground = WarmWhiteInk,
    surface = ObsidianSurface,
    onSurface = WarmWhiteInk,
    surfaceVariant = ObsidianSurfaceLow,
    onSurfaceVariant = MutedWhiteInk,
    surfaceContainerLowest = Color(0xFF0C0B12),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceLow,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = Color(0xFF36344D),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVar,
    error = ErrorDark,
    onError = Color(0xFF3B0603),
    errorContainer = ErrorContainerDark,
    onErrorContainer = Color(0xFFFFDAD6),
)

val NowlyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

data class NowlySemanticColors(
    val warning: Color,
    val warningContainer: Color,
    val isDark: Boolean,
)

val LocalNowlyColors = staticCompositionLocalOf {
    NowlySemanticColors(
        warning = AmberAccent,
        warningContainer = AmberContainerLight,
        isDark = false,
    )
}

@Composable
fun NowlyTheme(
    darkModePreference: String = "system",
    content: @Composable () -> Unit,
) {
    val useDark = when (darkModePreference) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (useDark) DarkColors else LightColors
    val semantic = if (useDark) {
        NowlySemanticColors(
            warning = Color(0xFFFBBF24),
            warningContainer = AmberContainerDark,
            isDark = true,
        )
    } else {
        NowlySemanticColors(
            warning = AmberAccent,
            warningContainer = AmberContainerLight,
            isDark = false,
        )
    }

    CompositionLocalProvider(LocalNowlyColors provides semantic) {
        MaterialTheme(
            colorScheme = colors,
            typography = NowlyTypography,
            shapes = NowlyShapes,
            content = content,
        )
    }
}
