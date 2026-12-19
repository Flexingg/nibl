package com.bytelog.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.bytelog.app.ui.components.SwipeableSnackbarHost
import com.bytelog.app.ui.theme.ByteLogTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SwipeableSnackbarHostTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun setup(): Pair<SnackbarHostState, CoroutineScope> {
        val host = SnackbarHostState()
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            ByteLogTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    SwipeableSnackbarHost(host, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        compose.waitForIdle()
        return host to scope
    }

    @Test fun swipeRightDismissesSnackbar() {
        val (host, scope) = setup()
        var result: SnackbarResult? = null
        scope.launch { result = host.showSnackbar("Saved", duration = SnackbarDuration.Indefinite) }
        compose.waitForIdle()

        compose.onNodeWithText("Saved").assertExists().performTouchInput { swipeRight(startX = centerX, endX = centerX + 700f) }
        compose.waitForIdle()

        assertEquals(SnackbarResult.Dismissed, result)
        compose.onNodeWithText("Saved").assertDoesNotExist()
    }

    @Test fun swipeLeftDismissesSnackbar() {
        val (host, scope) = setup()
        var result: SnackbarResult? = null
        scope.launch { result = host.showSnackbar("Copied", duration = SnackbarDuration.Indefinite) }
        compose.waitForIdle()

        compose.onNodeWithText("Copied").assertExists().performTouchInput { swipeLeft(startX = centerX, endX = centerX - 700f) }
        compose.waitForIdle()

        assertEquals(SnackbarResult.Dismissed, result)
        compose.onNodeWithText("Copied").assertDoesNotExist()
    }

    @Test fun actionButtonStillWorks() {
        val (host, scope) = setup()
        var result: SnackbarResult? = null
        scope.launch { result = host.showSnackbar("Deleted item", actionLabel = "Undo", duration = SnackbarDuration.Indefinite) }
        compose.waitForIdle()

        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()

        assertEquals(SnackbarResult.ActionPerformed, result)
    }

    @Test fun secondSnackbarAfterSwipeShowsFreshAndDismisses() {
        val (host, scope) = setup()
        var firstResult: SnackbarResult? = null
        var secondResult: SnackbarResult? = null
        scope.launch { firstResult = host.showSnackbar("First", duration = SnackbarDuration.Indefinite) }
        compose.waitForIdle()

        compose.onNodeWithText("First").performTouchInput { swipeRight(startX = centerX, endX = centerX + 700f) }
        compose.waitForIdle()
        assertEquals(SnackbarResult.Dismissed, firstResult)

        scope.launch { secondResult = host.showSnackbar("Second", duration = SnackbarDuration.Indefinite) }
        compose.waitForIdle()

        compose.onNodeWithText("Second").assertExists().performTouchInput { swipeLeft(startX = centerX, endX = centerX - 700f) }
        compose.waitForIdle()
        assertEquals(SnackbarResult.Dismissed, secondResult)
        compose.onNodeWithText("Second").assertDoesNotExist()
    }
}
