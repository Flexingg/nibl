package com.bytelog.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** A picked theme colour makes a readable scheme, whatever the colour. */
class SeedSchemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return max(la, lb) / min(la, lb)
    }

    private val seeds = ThemeColor.Presets.map { Color(it) } + listOf(Color(0xFFFFFF00), Color(0xFF00FFFF), Color(0xFF808080), Color.Black, Color.White)

    @Test fun onColoursContrastForEverySeed() {
        for (seed in seeds) for (dark in listOf(false, true)) for (style in ColorStyle.entries) {
            val s = SeedScheme.scheme(seed, dark, style)
            val what = "seed #%08X dark=$dark".format(seed.value.toLong() ushr 32)
            assertTrue("primary $what", contrast(s.primary, s.onPrimary) >= 4.5f)
            assertTrue("primary container $what", contrast(s.primaryContainer, s.onPrimaryContainer) >= 4.5f)
            assertTrue("surface $what", contrast(s.surface, s.onSurface) >= 7f)
            assertTrue("secondary container $what", contrast(s.secondaryContainer, s.onSecondaryContainer) >= 4.5f)
            assertTrue("tertiary $what", contrast(s.tertiary, s.onTertiary) >= 4.5f)
            assertTrue("primary on surface $what", contrast(s.primary, s.surface) >= 3f)
        }
    }

    @Test fun primaryKeepsTheSeedsHue() {
        val seed = Color(0xFF1E88E5) // blue
        val s = SeedScheme.scheme(seed, dark = false)
        val seedHue = SeedScheme.seedOf(seed).hue
        val primaryHue = SeedScheme.seedOf(s.primary).hue
        val diff = kotlin.math.abs(((seedHue - primaryHue + 540f) % 360f) - 180f)
        assertTrue("hue moved $diff°", diff < 12f)
        assertTrue(s.primary.blue > s.primary.red)
    }

    @Test fun tonesFollowLightness() {
        val p = SeedScheme.primary(SeedScheme.seedOf(Color(0xFFE0533A)))
        assertEquals(Color.White, p.tone(100))
        assertEquals(Color.Black, p.tone(0))
        val (l40, _, _) = SeedScheme.colorToLab(p.tone(40))
        val (l90, _, _) = SeedScheme.colorToLab(p.tone(90))
        assertEquals(40f, l40, 1.5f)
        assertEquals(90f, l90, 1.5f)
    }

    @Test fun sliderColoursRoundTrip() {
        val c = SeedScheme.fromHue(200f, 0.6f)
        val seed = SeedScheme.seedOf(c)
        assertEquals(200f, seed.hue, 3f)
    }
}
