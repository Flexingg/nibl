package com.bytelog.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.bytelog.app.research.ChangeCard
import com.bytelog.app.ui.screens.ChangeCardView
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.theme.ByteSurfaceDark
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The assistant's approval cards show the food, its amount, where it goes and its macros. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class ChangeCardRenderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun cardsReadLikeTheDiary() {
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                Column(Modifier.fillMaxSize().background(ByteSurfaceDark).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChangeCardView(ChangeCard("Log", "Peanut Butter Ball", "Homemade · 1 ball", "Lunch · today", 95f, 3.2f, 9f, 5.5f))
                    ChangeCardView(ChangeCard("Log for Sam", "Family Chili", "1.5 bowls", "Dinner · today", 780f, 57f, 60f, 30f))
                    ChangeCardView(ChangeCard("New food", "Chipotle chicken bowl", "Chipotle · per 1 bowl", null, 655f, 44f, 63f, 22f))
                    ChangeCardView(ChangeCard("Remove from diary", "Greek Yogurt", "Fage · 170 g", "Breakfast · yesterday", 150f, 20f, 6f, 4f, destructive = true))
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Peanut Butter Ball").assertExists()
        compose.onNodeWithText("Lunch · today").assertExists()
        compose.onNodeWithText("95").assertExists()
        val dir = System.getProperty("bytelog.screenshots") ?: return
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "chat_approval_cards.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
