package com.bytelog.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp

private val SeedDark = with(SeedTones) {
    darkColorScheme(
        primary = dPrimary, onPrimary = dOnPrimary, primaryContainer = dPrimaryContainer, onPrimaryContainer = dOnPrimaryContainer,
        inversePrimary = lPrimary,
        secondary = dSecondary, onSecondary = dOnSecondary, secondaryContainer = dSecondaryContainer, onSecondaryContainer = dOnSecondaryContainer,
        tertiary = dTertiary, onTertiary = dOnTertiary, tertiaryContainer = dTertiaryContainer, onTertiaryContainer = dOnTertiaryContainer,
        background = dSurface, onBackground = dOnSurface, surface = dSurface, onSurface = dOnSurface,
        surfaceVariant = dSurfaceVariant, onSurfaceVariant = dOnSurfaceVariant, surfaceTint = dPrimary,
        inverseSurface = dOnSurface, inverseOnSurface = Color(0xFF392E2B),
        outline = dOutline, outlineVariant = dOutlineVariant,
        surfaceBright = dBright, surfaceDim = dSurface,
        surfaceContainerLowest = dLowest, surfaceContainerLow = dLow, surfaceContainer = dContainer,
        surfaceContainerHigh = dHigh, surfaceContainerHighest = dHighest
    )
}

private val SeedLight = with(SeedTones) {
    lightColorScheme(
        primary = lPrimary, onPrimary = lOnPrimary, primaryContainer = lPrimaryContainer, onPrimaryContainer = lOnPrimaryContainer,
        inversePrimary = dPrimary,
        secondary = lSecondary, onSecondary = lOnSecondary, secondaryContainer = lSecondaryContainer, onSecondaryContainer = lOnSecondaryContainer,
        tertiary = lTertiary, onTertiary = lOnTertiary, tertiaryContainer = lTertiaryContainer, onTertiaryContainer = lOnTertiaryContainer,
        background = lSurface, onBackground = lOnSurface, surface = lSurface, onSurface = lOnSurface,
        surfaceVariant = lSurfaceVariant, onSurfaceVariant = lOnSurfaceVariant, surfaceTint = lPrimary,
        inverseSurface = Color(0xFF392E2B), inverseOnSurface = Color(0xFFFFEDE8),
        outline = lOutline, outlineVariant = lOutlineVariant,
        surfaceBright = lSurface, surfaceDim = lDim,
        surfaceContainerLowest = lLowest, surfaceContainerLow = lLow, surfaceContainer = lContainer,
        surfaceContainerHigh = lHigh, surfaceContainerHighest = lHighest
    )
}

/** The Living Flow corner family (see [FluidRadius]). */
val ExpressiveShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

/** Surface tones follow the active accent. Card text always has an opaque base. */
fun fluidize(scheme: ColorScheme, dark: Boolean, solid: Boolean = false): ColorScheme {
    val base = if (dark) Color.Black else Color.White
    val card = if (dark) Color(0xFF1C1C1E) else Color.White
    fun tone(amount: Float) = lerp(card, scheme.primary, amount)
    val page = lerp(base, scheme.primary, if (dark) 0.04f else 0.065f)
    return scheme.copy(
        background = page, surface = page, surfaceContainerLowest = base,
        surfaceContainerLow = tone(0.035f), surfaceContainer = card,
        surfaceContainerHigh = tone(0.10f), surfaceContainerHighest = tone(0.17f),
        surfaceVariant = tone(0.15f), outlineVariant = tone(if (solid) 0.44f else 0.32f),
        surfaceBright = if (dark) tone(0.25f) else base,
        surfaceDim = if (dark) base else tone(0.19f)
    )
}

/** Tomato accents tuned for the neutral Living Flow surfaces (contrast checked against white and #F2F3F5). */
private fun fluidSeedLight(solid: Boolean) = fluidize(SeedLight.copy(
    primary = Color(0xFFCC3B17), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE3D9), onPrimaryContainer = Color(0xFF5A1500),
    secondaryContainer = Color(0xFFFCE5DC), onSecondaryContainer = Color(0xFF4A1D10)
), dark = false, solid = solid)

private fun fluidSeedDark(solid: Boolean) = fluidize(SeedDark.copy(
    primary = Color(0xFFFF7A55), onPrimary = Color(0xFF2B0A00),
    primaryContainer = Color(0xFF5A2010), onPrimaryContainer = Color(0xFFFFDBD0),
    secondaryContainer = Color(0xFF3A2620), onSecondaryContainer = Color(0xFFFFDBD0)
), dark = true, solid = solid)

/** Light, dark or follow the system. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * How big everything is drawn: text, spacing, buttons and cards scale together, so a smaller size fits more on screen
 * with the same proportions. It multiplies the phone's own display and font size settings rather than replacing them.
 */
enum class UiSize(val label: String, val scale: Float) {
    COMFORTABLE("Comfortable", 1f),
    COMPACT("Compact", 0.92f),
    DENSE("Dense", 0.85f);

    companion object {
        val DEFAULT = COMPACT
        fun fromName(name: String?): UiSize = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** True when the device can supply its own (wallpaper) colours. */
val supportsDeviceColors: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

enum class ColorStyle(val label: String, val description: String) {
    MONOTONE("Monotone", "Neutral greys with colour for status and alerts."),
    BALANCED("Balanced", "Soft surfaces with your usual accent colours."),
    VIVID("Vivid", "Stronger colours on cards, controls and charts."),
    NEUTRAL("Neutral", "A light wash of your accent across quiet greys."),
    MONOCHROME("Monochrome", "Black, white and grey with high-contrast controls."),
    TONAL_SPOT("Tonal Spot", "Soft accents with gently tinted surfaces."),
    VIBRANT("Vibrant", "A saturated main colour with bright companion tones."),
    RAINBOW("Rainbow", "Colourful accents on neutral backgrounds."),
    EXPRESSIVE("Expressive", "A surprising shift in hue with contrasting accents."),
    FIDELITY("Fidelity", "Stays close to your colour and adds a complement."),
    CONTENT("Content", "Pairs your colour with neighbouring hues."),
    FRUIT_SALAD("Fruit Salad", "Shifts the first two accents and keeps your original hue."),
    CMF("CMF", "A coordinated family of shades from your chosen colour.");

    val isMaterial get() = this != MONOTONE && this != BALANCED && this != VIVID
    val usesSeed get() = this != MONOTONE && this != MONOCHROME
}

fun ColorStyle.extras(dark: Boolean, scheme: ColorScheme): ByteExtraColors {
    val base = if (dark) DarkExtraColors else LightExtraColors
    if (this == ColorStyle.BALANCED) return base
    if (this == ColorStyle.MONOCHROME) return ColorStyle.MONOTONE.extras(dark, scheme)
    if (isMaterial) return base.copy(
        protein = scheme.primary, carbs = scheme.secondary, fat = scheme.tertiary,
        water = scheme.tertiary, waterContainer = scheme.tertiaryContainer,
        onWaterContainer = scheme.onTertiaryContainer
    )
    fun accent(color: Color, tone: Int): Color {
        val seed = SeedScheme.seedOf(color)
        return if (this == ColorStyle.MONOTONE) SeedScheme.Palette(0f, 0f).tone(if (dark) 120 - tone else tone)
            else SeedScheme.Palette(seed.hue, 90f).tone(if (dark) 80 else 39)
    }
    return base.copy(
        protein = accent(base.protein, 26), carbs = accent(base.carbs, 38), fat = accent(base.fat, 47),
        water = accent(base.water, 32),
        waterContainer = if (this == ColorStyle.MONOTONE) (if (dark) Color(0xFF303030) else Color(0xFFEEEEEE)) else base.waterContainer,
        onWaterContainer = if (this == ColorStyle.MONOTONE) (if (dark) Color.White else Color.Black) else base.onWaterContainer
    )
}

@Composable
fun byteColorScheme(darkTheme: Boolean, dynamicColor: Boolean, solid: Boolean = false,
                    seedColor: Color? = null, colorStyle: ColorStyle = ColorStyle.BALANCED): ColorScheme {
    val context = LocalContext.current
    return androidx.compose.runtime.remember(context, darkTheme, dynamicColor, solid, seedColor, colorStyle) {
        byteColorSchemeFor(context, darkTheme, dynamicColor, solid, seedColor, colorStyle)
    }
}

fun byteColorSchemeFor(context: android.content.Context, darkTheme: Boolean, dynamicColor: Boolean,
                       solid: Boolean = true, seedColor: Color? = null,
                       colorStyle: ColorStyle = ColorStyle.BALANCED): ColorScheme {
    if (colorStyle.isMaterial) {
        val seed = seedColor ?: if (dynamicColor && supportsDeviceColors) {
            Color(context.getColor(android.R.color.system_accent1_500))
        } else BrandTomato
        return materialPalette(colorStyle, seed, darkTheme)
    }
    val device = if (dynamicColor && supportsDeviceColors && seedColor == null) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    if (colorStyle != ColorStyle.BALANCED) {
        val palette = SeedScheme.scheme(seedColor ?: device?.primary ?: BrandTomato, darkTheme, colorStyle)
        val scheme = fluidize(palette, darkTheme, solid)
        return if (colorStyle == ColorStyle.VIVID) scheme.copy(
            surfaceContainer = lerp(scheme.surfaceContainer, palette.primaryContainer, 0.24f),
            surfaceContainerHigh = lerp(scheme.surfaceContainerHigh, palette.secondaryContainer, 0.44f),
            surfaceContainerHighest = lerp(scheme.surfaceContainerHighest, palette.primaryContainer, 0.54f)
        ) else scheme
    }
    return when {
        seedColor != null -> fluidize(SeedScheme.scheme(seedColor, darkTheme), darkTheme, solid)
        device != null -> fluidize(device, darkTheme, solid)
        darkTheme -> fluidSeedDark(solid)
        else -> fluidSeedLight(solid)
    }
}

@Composable
fun ByteLogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    reduceTransparency: Boolean = false,
    seedColor: Color? = null,
    colorStyle: ColorStyle = ColorStyle.BALANCED,
    content: @Composable () -> Unit
) {
    val colorScheme = byteColorScheme(darkTheme, dynamicColor, solid = reduceTransparency, seedColor = seedColor, colorStyle = colorStyle)
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalReduceMotion provides rememberReduceMotion(),
        LocalByteExtraColors provides androidx.compose.runtime.remember(colorStyle, darkTheme, colorScheme) { colorStyle.extras(darkTheme, colorScheme) },
        LocalFluid provides (if (darkTheme) DarkFluid else LightFluid).copy(
            solidThin = colorScheme.surfaceContainerHigh, solidThick = colorScheme.surfaceContainerLow,
            glassThin = colorScheme.surfaceContainerHigh.copy(alpha = 0.87f),
            glassRegular = colorScheme.surfaceContainer.copy(alpha = 0.92f),
            glassThick = colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
            edgeTop = Color.Transparent, edgeBottom = Color.Transparent
        ),
        LocalReduceTransparency provides reduceTransparency
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}

/** Draws [content] at [size]: everything (text, spacing, buttons) scales together on top of the phone's own settings. */
@Composable
fun UiScale(size: UiSize, content: @Composable () -> Unit) {
    val base = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * size.scale, base.fontScale),
        content = content
    )
}
