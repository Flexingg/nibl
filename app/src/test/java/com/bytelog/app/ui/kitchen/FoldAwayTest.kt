package com.bytelog.app.ui.kitchen

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The kitchen strip above the diary folds away while scrolling down and opens again at the top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FoldAwayTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun foldsWithTheHeader() {
        val fraction = mutableFloatStateOf(0f)
        compose.setContent {
            Column {
                Box(Modifier.testTag("strip").foldAway { fraction.floatValue }) { Box(Modifier.fillMaxWidth().height(120.dp)) }
                Box(Modifier.testTag("below").fillMaxWidth().height(40.dp))
            }
        }
        fun top() = compose.onNodeWithTag("below").getBoundsInRoot().top.value
        assertEquals(120f, top(), 0.5f)
        fraction.floatValue = 0.5f
        compose.waitForIdle()
        assertEquals(60f, top(), 0.5f)
        fraction.floatValue = 1f
        compose.waitForIdle()
        assertEquals("scrolled down: no room taken", 0f, top(), 0.5f)
        fraction.floatValue = 0f
        compose.waitForIdle()
        assertEquals("back at the top", 120f, top(), 0.5f)
    }
}
