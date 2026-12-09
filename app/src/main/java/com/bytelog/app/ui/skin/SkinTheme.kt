package com.bytelog.app.ui.skin

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bytelog.app.R
import com.bytelog.app.ui.theme.ByteExtraColors
import com.bytelog.app.ui.theme.FluidColors
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.theme.LocalFluid
import com.bytelog.app.ui.theme.LocalReduceTransparency
import com.bytelog.app.ui.theme.LocalSkinBackground
import com.bytelog.app.ui.theme.supportsDeviceColors

/**
 * Puts [skin]'s theme over the app's (which stays in place for [AppSkin.CLASSIC]). The skins draw solid tonal
 * surfaces instead of Living Flow glass, so shared pages (settings, recipes...) read as part of the skin.
 */
@Composable
fun SkinTheme(skin: AppSkin, dark: Boolean, deviceColors: Boolean, seedColor: Color? = null, content: @Composable () -> Unit) {
    if (skin == AppSkin.CLASSIC) {
        CompositionLocalProvider(LocalAppSkin provides skin, content = content)
        return
    }
    val context = LocalContext.current
    val device = deviceColors && supportsDeviceColors && seedColor == null
    // Liquid builds its vessels from one accent: the picked colour, else the wallpaper's primary
    val dynamic = if (device) (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)) else null
    val liquidSeed = seedColor ?: dynamic?.let { (if (dark) dynamicLightColorScheme(context) else it).primary }
    val scheme = remember(skin, dark, seedColor, dynamic) {
        when (skin) {
            AppSkin.EXPRESSIVE -> when {
                seedColor != null -> com.bytelog.app.ui.theme.SeedScheme.scheme(seedColor, dark)
                dynamic != null -> dynamic
                dark -> ExpressiveDark
                else -> ExpressiveLight
            }
            else -> if (liquidSeed != null) liquidSchemeFor(liquidSeed, dark) else if (dark) LiquidDark else LiquidLight
        }
    }
    val palette = remember(dark, liquidSeed) {
        if (liquidSeed != null) liquidPaletteFor(liquidSeed, dark) else if (dark) LiquidDarkPalette else LiquidLightPalette
    }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            w.decorView.setBackgroundColor(android.graphics.Color.argb(255, (scheme.background.red * 255).toInt(), (scheme.background.green * 255).toInt(), (scheme.background.blue * 255).toInt()))
            WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    CompositionLocalProvider(
        LocalAppSkin provides skin,
        LocalSkinBackground provides scheme.background,
        LocalReduceTransparency provides true,
        LocalFluid provides solidFluid(scheme, dark),
        LocalLiquidPalette provides palette,
        LocalByteExtraColors provides if (skin == AppSkin.LIQUID) liquidExtras(dark, palette) else expressiveExtras(dark)
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = if (skin == AppSkin.LIQUID) LiquidType else ExpressiveType,
            shapes = if (skin == AppSkin.LIQUID) LiquidShapes else ExpressiveSkinShapes,
            content = content
        )
    }
}

/** Shared pages draw "glass" from these: opaque tonal containers in the skin's colours. */
private fun solidFluid(cs: ColorScheme, dark: Boolean) = FluidColors(
    dark = dark,
    glassThin = cs.surfaceContainerLow, glassRegular = cs.surfaceContainer, glassThick = cs.surfaceContainerHigh,
    solidThin = cs.surfaceContainerLow, solidThick = cs.surfaceContainerHigh,
    edgeTop = Color.Transparent, edgeBottom = Color.Transparent,
    shadow = if (dark) Color(0x66000000) else Color(0x14000000),
    touchGlow = if (dark) Color(0x1AFFFFFF) else Color(0x14000000),
    scrim = if (dark) Color(0x99000000) else Color(0x52000000)
)

// ---------------------------------------------------------------------------------------------------------------
// Material 3 Expressive: the baseline violet tonal palette (or the wallpaper's), big shapes, emphasized type
// ---------------------------------------------------------------------------------------------------------------

val ExpressiveLight = lightColorScheme(
    primary = Color(0xFF6750A4), onPrimary = Color.White, primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF4F378B),
    inversePrimary = Color(0xFFD0BCFF),
    secondary = Color(0xFF625B71), onSecondary = Color.White, secondaryContainer = Color(0xFFE8DEF8), onSecondaryContainer = Color(0xFF4A4458),
    tertiary = Color(0xFF7D5260), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFD8E4), onTertiaryContainer = Color(0xFF633B48),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF8C1D18),
    background = Color(0xFFFEF7FF), onBackground = Color(0xFF1D1B20), surface = Color(0xFFFEF7FF), onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC), onSurfaceVariant = Color(0xFF49454F), outline = Color(0xFF79747E), outlineVariant = Color(0xFFCAC4D0),
    inverseSurface = Color(0xFF322F35), inverseOnSurface = Color(0xFFF5EFF7), surfaceTint = Color(0xFF6750A4),
    surfaceBright = Color(0xFFFEF7FF), surfaceDim = Color(0xFFDED8E1),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F2FA), surfaceContainer = Color(0xFFF3EDF7),
    surfaceContainerHigh = Color(0xFFECE6F0), surfaceContainerHighest = Color(0xFFE6E0E9)
)

val ExpressiveDark = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72), primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    inversePrimary = Color(0xFF6750A4),
    secondary = Color(0xFFCCC2DC), onSecondary = Color(0xFF332D41), secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8), onTertiary = Color(0xFF492532), tertiaryContainer = Color(0xFF633B48), onTertiaryContainer = Color(0xFFFFD8E4),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF141218), onBackground = Color(0xFFE6E0E9), surface = Color(0xFF141218), onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F), onSurfaceVariant = Color(0xFFCAC4D0), outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F),
    inverseSurface = Color(0xFFE6E0E9), inverseOnSurface = Color(0xFF322F35), surfaceTint = Color(0xFFD0BCFF),
    surfaceBright = Color(0xFF3B383E), surfaceDim = Color(0xFF141218),
    surfaceContainerLowest = Color(0xFF0F0D13), surfaceContainerLow = Color(0xFF1D1B20), surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930), surfaceContainerHighest = Color(0xFF36343B)
)

private fun expressiveExtras(dark: Boolean) = if (dark) ByteExtraColors(
    protein = Color(0xFF9ECAFF), carbs = Color(0xFFF6BE5C), fat = Color(0xFFFFB0C8),
    water = Color(0xFF7CD0E4), waterContainer = Color(0xFF004F5B), onWaterContainer = Color(0xFFA6EEFF), success = Color(0xFF8BD8A0)
) else ByteExtraColors(
    protein = Color(0xFF2B5EA7), carbs = Color(0xFF8A5A00), fat = Color(0xFFA43C66),
    water = Color(0xFF00687A), waterContainer = Color(0xFFB0EBFF), onWaterContainer = Color(0xFF001F26), success = Color(0xFF1E6C3B)
)

val ExpressiveSkinShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(40.dp)
)

/** Emphasized type: heavier, tighter display sizes for numbers and titles; calm body text. */
val ExpressiveType = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-1).sp),
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp)
)

// ---------------------------------------------------------------------------------------------------------------
// Liquid: lavender paper, terracotta calories, royal violet protein, teal water; Fraunces, Jakarta and JetBrains
// ---------------------------------------------------------------------------------------------------------------

val SaltDisplay = FontFamily(Font(R.font.salt_fraunces_bold, FontWeight.Bold), Font(R.font.salt_fraunces_black, FontWeight.Black))
val SaltSans = FontFamily(
    Font(R.font.salt_jakarta_medium, FontWeight.Medium), Font(R.font.salt_jakarta_medium, FontWeight.Normal),
    Font(R.font.salt_jakarta_semibold, FontWeight.SemiBold), Font(R.font.salt_jakarta_extrabold, FontWeight.Bold),
    Font(R.font.salt_jakarta_extrabold, FontWeight.ExtraBold)
)
val SaltMono = FontFamily(Font(R.font.salt_mono_bold, FontWeight.Bold), Font(R.font.salt_mono_bold, FontWeight.Normal))

/** The Liquid palette as named colours, for the hand-drawn vessels (the [ColorScheme] carries the same tones). */
data class LiquidPalette(
    val paper: Color, val ink: Color, val inkMuted: Color, val chip: Color, val chipStrong: Color,
    val calInk: Color, val calDeep: Color, val calTint: Color, val calEdge: Color, val calLiquid: List<Color>,
    val proInk: Color, val proDeep: Color, val proTint: Color, val proEdge: Color, val proLiquid: List<Color>,
    val hydInk: Color, val hydDeep: Color, val hydTint: Color, val hydEdge: Color, val hydLiquid: List<Color>,
    val label: Color, val primary: Color, val onPrimary: Color, val card: Color,
    val dark: Boolean = false
)

/** The Liquid palette in use: the built-in lavender one, or one grown from the theme colour. */
val LocalLiquidPalette = staticCompositionLocalOf { LiquidLightPalette }

val LiquidLightPalette = LiquidPalette(
    paper = Color(0xFFFEF7FF), ink = Color(0xFF1D1B20), inkMuted = Color(0xFF625B71), chip = Color(0xFFF3EDF7), chipStrong = Color(0xFFE8DEF8),
    calInk = Color(0xFF410E0B), calDeep = Color(0xFFB3261E), calTint = Color(0x73FFDAD6), calEdge = Color(0x99FFB4AB),
    calLiquid = listOf(Color(0xB8FF8A80), Color(0xADFFAB91), Color(0xA6F48FB1), Color(0xB3FFCC80)),
    proInk = Color(0xFF21005D), proDeep = Color(0xFF6750A4), proTint = Color(0x8CEADDFF), proEdge = Color(0xB3D0BCFF),
    proLiquid = listOf(Color(0xBFB39DDB), Color(0xB39575CD), Color(0xADCE93D8), Color(0xB89FA8DA)),
    hydInk = Color(0xFF00363D), hydDeep = Color(0xFF006874), hydTint = Color(0xB3D8F3F8), hydEdge = Color(0xFF84D2E0),
    hydLiquid = listOf(Color(0x8C4DD0E1), Color(0x8080DEEA), Color(0xBFB2EBF2)),
    label = Color(0xD9FFFFFF), primary = Color(0xFF6750A4), onPrimary = Color.White, card = Color(0xE6FFFFFF)
)

val LiquidDarkPalette = LiquidPalette(
    paper = Color(0xFF16131B), ink = Color(0xFFEDE6F0), inkMuted = Color(0xFFB9AFC4), chip = Color(0xFF241F2B), chipStrong = Color(0xFF332B3F),
    calInk = Color(0xFFFFDAD6), calDeep = Color(0xFFFFB4AB), calTint = Color(0x403B1411), calEdge = Color(0x66B3261E),
    calLiquid = listOf(Color(0xA6C2453B), Color(0x99D3654D), Color(0x99B24A73), Color(0xA6C9873E)),
    proInk = Color(0xFFEADDFF), proDeep = Color(0xFFD0BCFF), proTint = Color(0x402A1F4A), proEdge = Color(0x806750A4),
    proLiquid = listOf(Color(0xA67A61C2), Color(0x99654AA8), Color(0x99945BA3), Color(0xA6596BAE)),
    hydInk = Color(0xFFA6EEFF), hydDeep = Color(0xFF4FD8EB), hydTint = Color(0x40002F35), hydEdge = Color(0x80006874),
    hydLiquid = listOf(Color(0x8000838F), Color(0x80009AA8), Color(0xA64FD8EB)),
    label = Color(0xCC231E2A), primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72), card = Color(0xE62A2431),
    dark = true
)

/**
 * Liquid in the theme colour: the paper, chips, protein vessel and accents take the colour's tonal palette, while
 * calories stay warm and water stays teal so the three vessels still read apart at a glance.
 */
fun liquidPaletteFor(seed: Color, dark: Boolean): LiquidPalette {
    val sd = com.bytelog.app.ui.theme.SeedScheme
    val s = sd.seedOf(seed)
    val p = sd.primary(s); val sec = sd.secondary(s); val n = sd.neutral(s); val nv = sd.neutralVariant(s)
    val near = com.bytelog.app.ui.theme.SeedScheme.Palette((s.hue + 28f) % 360f, maxOf(s.chroma, 36f)); val far = com.bytelog.app.ui.theme.SeedScheme.Palette((s.hue + 332f) % 360f, maxOf(s.chroma, 36f))
    val base = if (dark) LiquidDarkPalette else LiquidLightPalette
    return if (dark) base.copy(
        paper = n.tone(7), ink = n.tone(92), inkMuted = nv.tone(76), chip = n.tone(13), chipStrong = sec.tone(24),
        proInk = p.tone(92), proDeep = p.tone(80), proTint = p.tone(20).copy(alpha = 0.25f), proEdge = p.tone(40).copy(alpha = 0.5f),
        proLiquid = listOf(p.tone(50).copy(alpha = 0.65f), p.tone(42).copy(alpha = 0.6f), near.tone(50).copy(alpha = 0.6f), far.tone(46).copy(alpha = 0.65f)),
        label = n.tone(12).copy(alpha = 0.8f), primary = p.tone(80), onPrimary = p.tone(20), card = n.tone(16).copy(alpha = 0.9f)
    ) else base.copy(
        paper = n.tone(98), ink = n.tone(10), inkMuted = nv.tone(40), chip = n.tone(94), chipStrong = sec.tone(90),
        proInk = p.tone(10), proDeep = p.tone(40), proTint = p.tone(90).copy(alpha = 0.55f), proEdge = p.tone(80).copy(alpha = 0.7f),
        proLiquid = listOf(p.tone(70).copy(alpha = 0.75f), p.tone(60).copy(alpha = 0.7f), near.tone(72).copy(alpha = 0.68f), far.tone(70).copy(alpha = 0.72f)),
        primary = p.tone(40), onPrimary = p.tone(100), card = Color.White.copy(alpha = 0.9f)
    )
}

/** The Liquid colour scheme for shared pages, in the theme colour (calories red and water teal kept). */
fun liquidSchemeFor(seed: Color, dark: Boolean): ColorScheme {
    val base = com.bytelog.app.ui.theme.SeedScheme.scheme(seed, dark)
    val liquid = if (dark) LiquidDark else LiquidLight
    return base.copy(
        tertiary = liquid.tertiary, onTertiary = liquid.onTertiary, tertiaryContainer = liquid.tertiaryContainer, onTertiaryContainer = liquid.onTertiaryContainer,
        errorContainer = liquid.errorContainer, onErrorContainer = liquid.onErrorContainer
    )
}

val LiquidLight = ExpressiveLight.copy(
    secondaryContainer = Color(0xFFE8DEF8), tertiary = Color(0xFF006874), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBCEBF4), onTertiaryContainer = Color(0xFF00363D),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410E0B)
)

val LiquidDark = ExpressiveDark.copy(
    background = Color(0xFF16131B), surface = Color(0xFF16131B), surfaceDim = Color(0xFF16131B),
    surfaceContainerLowest = Color(0xFF110E15), surfaceContainerLow = Color(0xFF1E1A24), surfaceContainer = Color(0xFF241F2B),
    surfaceContainerHigh = Color(0xFF2D2735), surfaceContainerHighest = Color(0xFF383141),
    tertiary = Color(0xFF4FD8EB), onTertiary = Color(0xFF00363D), tertiaryContainer = Color(0xFF004F58), onTertiaryContainer = Color(0xFF97F0FF)
)

private fun liquidExtras(dark: Boolean, palette: LiquidPalette) = if (dark) ByteExtraColors(
    protein = palette.proDeep, carbs = Color(0xFFFFCC80), fat = Color(0xFFF48FB1),
    water = Color(0xFF4FD8EB), waterContainer = Color(0xFF004F58), onWaterContainer = Color(0xFF97F0FF), success = Color(0xFF8BD8A0)
) else ByteExtraColors(
    protein = palette.proDeep, carbs = Color(0xFF8A5A00), fat = Color(0xFFB3261E),
    water = Color(0xFF006874), waterContainer = Color(0xFFBCEBF4), onWaterContainer = Color(0xFF00363D), success = Color(0xFF1E6C3B)
)

val LiquidShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

val LiquidType = Typography(
    displayLarge = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 56.sp, lineHeight = 58.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 42.sp, lineHeight = 46.sp, letterSpacing = (-1).sp),
    displaySmall = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp)
)
