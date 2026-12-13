package com.bytelog.app.quick

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.ByteLogApplication
import com.bytelog.app.ByteLogNavHost
import com.bytelog.app.widget.WidgetDestination
import com.bytelog.app.widget.WidgetLinks
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A launcher's `salt://search?q=…` opens Fast Search with the text typed in, not just the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class LauncherSearchNavTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun launcherSearchOpensFastSearchWithTheText() {
        val app = ApplicationProvider.getApplicationContext<ByteLogApplication>()
        val dest = mutableStateOf<String?>(WidgetLinks.encode(WidgetDestination.Search("Lunch", "greek yogurt")))
        compose.setContent {
            ByteLogNavHost(
                app = app, foodRepo = app.foodRepository, settingsRepo = app.settingsRepository,
                widgetDestination = dest.value, onWidgetDestinationConsumed = { dest.value = null }
            )
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasSetTextAction() and hasText("greek yogurt")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
