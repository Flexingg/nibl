package com.bytelog.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme

/**
 * Salt's Wear OS theme, built entirely on Wear Compose Material 3 Expressive.
 *
 * Follows the watch's dynamic color theme (Settings -> Display -> Color theme / Match watch face
 * on Wear OS 6+) and falls back to a tomato-seeded tonal palette when dynamic color is off.
 * Shapes and typography come straight from the Material 3 defaults so the app sits next to the
 * system apps (Fitbit, Weather, Messages) without looking out of place.
 */
private val FallbackColorScheme = ColorScheme(
    primary = Color(0xFFFFB4A1),
    primaryDim = Color(0xFFF2876B),
    primaryContainer = Color(0xFF8C2A12),
    onPrimary = Color(0xFF5C1500),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFFE7BDB2),
    secondaryDim = Color(0xFFC9A197),
    secondaryContainer = Color(0xFF5D3F36),
    onSecondary = Color(0xFF442A22),
    onSecondaryContainer = Color(0xFFFFDBD1),
    tertiary = Color(0xFFDDC48C),
    tertiaryDim = Color(0xFFC0A870),
    tertiaryContainer = Color(0xFF574500),
    onTertiary = Color(0xFF3D2F04),
    onTertiaryContainer = Color(0xFFFAE0A6),
    surfaceContainerLow = Color(0xFF1A1110),
    surfaceContainer = Color(0xFF261D1B),
    surfaceContainerHigh = Color(0xFF332825),
    onSurface = Color(0xFFF1DFDA),
    onSurfaceVariant = Color(0xFFD8C2BC),
    outline = Color(0xFFA08C87),
    outlineVariant = Color(0xFF53433F),
    background = Color.Black,
    onBackground = Color(0xFFF1DFDA),
    error = Color(0xFFFFB4AB),
    errorDim = Color(0xFFFF897D),
    errorContainer = Color(0xFF93000A),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6)
)

/**
 * A bold tonal swatch for a metric tile: [container] is the tile body, [fill] the brighter band
 * that grows with progress, [content] the text/icon color and [accent] a softer highlight.
 */
@Immutable
data class MetricTone(
    val container: Color,
    val fill: Color,
    val content: Color,
    val accent: Color
)

/**
 * Semantic metric tones. Macros and water keep fixed hues so "blue = protein" stays learnable
 * across every watch theme; the calorie hero follows the dynamic primary color instead.
 */
object NiblTones {
    val Protein = MetricTone(
        container = Color(0xFF2A44B8),
        fill = Color(0xFF4262E0),
        content = Color(0xFFE6EBFF),
        accent = Color(0xFFB4C5FF)
    )
    val Carbs = MetricTone(
        container = Color(0xFF6A4F00),
        fill = Color(0xFF8C6B00),
        content = Color(0xFFFFEFC7),
        accent = Color(0xFFFFD86B)
    )
    val Fat = MetricTone(
        container = Color(0xFF7E2453),
        fill = Color(0xFFA2356D),
        content = Color(0xFFFFE3EE),
        accent = Color(0xFFFFB0CF)
    )
    val Water = MetricTone(
        container = Color(0xFF0B5A54),
        fill = Color(0xFF13786F),
        content = Color(0xFFDDFFF8),
        accent = Color(0xFF8EF1E1)
    )
    val Assistant = MetricTone(
        container = Color(0xFF5A35B0),
        fill = Color(0xFF7650D6),
        content = Color(0xFFF2EAFF),
        accent = Color(0xFFD5C2FF)
    )

    /** The calorie tone is derived from the live (possibly dynamic) color scheme. */
    @Composable
    fun calories(over: Boolean): MetricTone {
        val scheme = MaterialTheme.colorScheme
        return if (over) {
            MetricTone(
                container = scheme.errorContainer,
                fill = scheme.errorDim.copy(alpha = 0.55f),
                content = scheme.onErrorContainer,
                accent = scheme.error
            )
        } else {
            MetricTone(
                container = scheme.primaryContainer,
                fill = scheme.primaryDim.copy(alpha = 0.45f),
                content = scheme.onPrimaryContainer,
                accent = scheme.primary
            )
        }
    }
}

/** Success green for confirmations (kept constant so it always reads as "done"). */
val NiblSuccess = Color(0xFF7DDC9A)
val NiblSuccessContainer = Color(0xFF0F5223)

@Composable
fun NiblWearTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = dynamicColorScheme(context) ?: FallbackColorScheme
    MaterialTheme(colorScheme = scheme, content = content)
}
