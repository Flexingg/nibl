package com.bytelog.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material3.ColorScheme as M3ColorScheme
import androidx.wear.compose.material3.dynamicColorScheme

/**
 * Resolved Wear OS color tokens: follows the Pixel Watch's Material 3 Expressive dynamic theme
 * (Settings -> Display -> Color theme / Match watch face on Wear OS 6+) and falls back to Nibl's
 * tomato seed palette when dynamic theming is off or unavailable.
 */
@Immutable
data class NiblWearPalette(
    val primary: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val onSurface: Color,
    val muted: Color,
    val error: Color
)

private val FallbackPalette = NiblWearPalette(
    primary = Color(0xFFF2542D),
    primarySoft = Color(0xFFFFB4A1),
    onPrimary = Color(0xFFFFFFFF),
    surface = Color(0xFF1F1715),
    surfaceHigh = Color(0xFF2D221F),
    onSurface = Color(0xFFF1DFDA),
    muted = Color(0xFFC5B1AB),
    error = Color(0xFFFF897D)
)

private val FallbackM3ColorScheme = M3ColorScheme(
    primary = FallbackPalette.primary,
    primaryDim = FallbackPalette.primarySoft,
    primaryContainer = Color(0xFF862200),
    onPrimary = FallbackPalette.onPrimary,
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFF8CCDFF),
    secondaryDim = Color(0xFF5FA8E0),
    secondaryContainer = Color(0xFF004B70),
    onSecondary = Color(0xFF001D32),
    onSecondaryContainer = Color(0xFFCDE5FF),
    tertiary = Color(0xFFF5C46B),
    tertiaryDim = Color(0xFFD8A850),
    tertiaryContainer = Color(0xFF534619),
    onTertiary = Color(0xFF261900),
    onTertiaryContainer = Color(0xFFF5E1A7),
    surfaceContainerLow = Color(0xFF171110),
    surfaceContainer = FallbackPalette.surface,
    surfaceContainerHigh = FallbackPalette.surfaceHigh,
    onSurface = FallbackPalette.onSurface,
    onSurfaceVariant = FallbackPalette.muted,
    outline = Color(0xFFA08C87),
    outlineVariant = Color(0xFF53433F),
    background = Color.Black,
    onBackground = FallbackPalette.onSurface,
    error = FallbackPalette.error,
    errorDim = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LocalNiblWearPalette = staticCompositionLocalOf { FallbackPalette }

object NiblWearColors {
    val Tomato: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.primary
    val TomatoSoft: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.primarySoft
    val OnTomato: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.onPrimary
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.surface
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.surfaceHigh
    val Cream: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.onSurface
    val Muted: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.muted
    val Error: Color @Composable @ReadOnlyComposable get() = LocalNiblWearPalette.current.error

    // Semantic macro & hydration colors stay distinct and readable across every watch theme
    val Protein = Color(0xFF8CCDFF)
    val Carbs = Color(0xFFF5C46B)
    val Fat = Color(0xFFFFB1C1)
    val Water = Color(0xFF8CCDFF)
    val Success = Color(0xFF7DDC9A)
}

@Composable
fun NiblWearTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamicScheme = dynamicColorScheme(context)
    val m3Scheme = dynamicScheme ?: FallbackM3ColorScheme

    val palette = if (dynamicScheme != null) {
        NiblWearPalette(
            primary = dynamicScheme.primary,
            primarySoft = dynamicScheme.primaryDim,
            onPrimary = dynamicScheme.onPrimary,
            surface = dynamicScheme.surfaceContainer,
            surfaceHigh = dynamicScheme.surfaceContainerHigh,
            onSurface = dynamicScheme.onSurface,
            muted = dynamicScheme.onSurfaceVariant,
            error = dynamicScheme.error
        )
    } else {
        FallbackPalette
    }

    val m25Colors = Colors(
        primary = palette.primary,
        primaryVariant = palette.primarySoft,
        secondary = m3Scheme.secondary,
        secondaryVariant = m3Scheme.tertiary,
        background = Color.Black,
        surface = palette.surface,
        error = palette.error,
        onPrimary = palette.onPrimary,
        onSecondary = m3Scheme.onSecondary,
        onBackground = palette.onSurface,
        onSurface = palette.onSurface,
        onSurfaceVariant = palette.muted,
        onError = m3Scheme.onError
    )

    CompositionLocalProvider(LocalNiblWearPalette provides palette) {
        androidx.wear.compose.material3.MaterialTheme(colorScheme = m3Scheme) {
            MaterialTheme(
                colors = m25Colors,
                content = content
            )
        }
    }
}
