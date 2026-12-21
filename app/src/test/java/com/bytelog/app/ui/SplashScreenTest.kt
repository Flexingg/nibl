package com.bytelog.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.LayoutCoordinates
import com.bytelog.app.ui.diary.DiaryFabMenu
import com.bytelog.app.ui.splash.LocalSplashFab
import com.bytelog.app.ui.theme.LocalReduceMotion
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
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

/** The last grain reveals the app, with a tap or reduced motion bypassing the sequence. */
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
        val frames = listOf(192L to "shaker", 416L to "grain", 544L to "impact", 800L to "word",
            1056L to "hop", 1296L to "reveal", 1552L to "landing")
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
    fun tapSkipsTheAnimation() {
        var finished = false
        compose.mainClock.autoAdvance = false
        compose.setContent { ByteLogTheme(darkTheme = false, dynamicColor = false) { AnimatedSplashScreen(onSplashFinished = { finished = true }) } }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Tap to skip", substring = true).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertTrue("a tap skips the rest", finished)
    }

    @Test
    fun reducedMotionHandsOverImmediately() {
        var completions = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                AnimatedSplashScreen { completions++ }
            }
        }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        assertEquals(1, completions)
    }

    private fun startLanding(
        at: Long,
        onHold: (() -> Unit)? = null,
        onRelease: (() -> Unit)? = null,
        onOpen: () -> Unit,
    ): androidx.compose.runtime.State<Boolean> {
        val target = mutableStateOf<LayoutCoordinates?>(null)
        val showing = mutableStateOf(true)
        val expanded = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalSplashFab provides if (showing.value) target else null) {
                    Box {
                        DiaryFabMenu(expanded, {
                            expanded.value = it
                            if (it) onOpen()
                        }, emptyList(), onLongPress = onHold, onLongPressEnd = onRelease)
                        if (showing.value) AnimatedSplashScreen { showing.value = false }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(at)
        compose.waitForIdle()
        assertTrue(showing.value)
        return showing
    }

    @Test
    fun repeatedTapsOnLandedPlusOpenOnlyOnce() {
        var opens = 0
        val showing = startLanding(1584) { opens++ }
        val fab = compose.onNodeWithContentDescription("Add food")
        fab.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithContentDescription("Close menu").performTouchInput { click() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertFalse(showing.value)
        assertEquals(1, opens)
        compose.onNodeWithContentDescription("Close menu").assertExists()
    }

    @Test
    fun pressCrossingSplashRemovalStillOpensOnce() {
        var opens = 0
        val showing = startLanding(1680) { opens++ }
        val fab = compose.onNodeWithContentDescription("Add food")
        fab.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(128)
        compose.waitForIdle()
        assertFalse(showing.value)
        fab.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertEquals(1, opens)
    }

    @Test
    fun holdOnLandingStartsAndReleasesVoiceWithoutOpeningShortcuts() {
        val events = mutableListOf<String>()
        startLanding(1584, { events += "hold" }, { events += "release" }) { events += "open" }
        compose.onNodeWithContentDescription("Add food").performTouchInput { longClick() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf("hold", "release"), events)
    }

    @Test
    fun cancelledHoldReleasesVoiceAndNextTapStillWorks() {
        val events = mutableListOf<String>()
        startLanding(1584, { events += "hold" }, { events += "release" }) { events += "tap" }
        val fab = compose.onNodeWithContentDescription("Add food")
        fab.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(800)
        compose.waitForIdle()
        assertEquals(listOf("hold"), events)
        fab.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(32)
        assertEquals(listOf("hold", "release"), events)
        fab.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(32)
        assertEquals(listOf("hold", "release", "tap"), events)
    }

    @Test
    fun landsOnTheRealButtonAndReleasesIt() {
        val target = mutableStateOf<LayoutCoordinates?>(null)
        val showing = mutableStateOf(true)
        val opened = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ByteLogTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalSplashFab provides if (showing.value) target else null) {
                    Box {
                        DiaryFabMenu(opened, { opened.value = it }, emptyList())
                        if (showing.value) AnimatedSplashScreen { showing.value = false }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1504)
        compose.waitForIdle()
        assertTrue(target.value?.isAttached == true)
        shot("splash_button")
        compose.mainClock.advanceTimeBy(320)
        compose.waitForIdle()
        assertFalse(showing.value)
        compose.onNodeWithContentDescription("Add food").performClick()
        assertTrue(opened.value)
    }
}
