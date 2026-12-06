package com.bytelog.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.bytelog.app.ui.splash.AnimatedSplashScreen
import com.bytelog.app.ui.theme.ByteLogTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Salt splash plays through (the shaker lands, shakes out the word, hops, opens onto the app) and a tap skips it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SplashScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun playsThroughAndFinishes() {
        var finished = false
        compose.mainClock.autoAdvance = false
        compose.setContent { ByteLogTheme(darkTheme = false, dynamicColor = false) { AnimatedSplashScreen(onSplashFinished = { finished = true }) } }
        compose.onNodeWithContentDescription(com.bytelog.app.Brand.APP, substring = true).assertExists()
        var t = 0L
        val frames = listOf(150L to "1_drop", 360L to "2_land", 700L to "3_tip", 1000L to "4_shake", 1250L to "5_letters",
            1500L to "6_letters", 1760L to "7_hop", 2100L to "8_done", 2350L to "9_reveal")
        for ((at, name) in frames) {
            compose.mainClock.advanceTimeBy(at - t); t = at
            compose.waitForIdle()
            shot("splash_$name")
        }
        assertFalse("still showing before the reveal ends", finished)
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertTrue("hands over to the app", finished)
    }

    @Test
    fun tapSkipsToTheReveal() {
        var finished = false
        compose.mainClock.autoAdvance = false
        compose.setContent { ByteLogTheme(darkTheme = false, dynamicColor = false) { AnimatedSplashScreen(onSplashFinished = { finished = true }) } }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Tap to skip", substring = true).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertTrue("a tap skips the rest", finished)
    }
}
