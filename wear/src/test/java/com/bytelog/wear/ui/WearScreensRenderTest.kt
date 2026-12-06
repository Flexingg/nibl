package com.bytelog.wear.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.material3.AppScaffold
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearLogFoodResponse
import com.bytelog.wear.shared.WearMealOption
import com.bytelog.wear.shared.WearPendingApproval
import com.bytelog.wear.shared.WearTodaySummary
import com.bytelog.wear.shared.WearUnitOption
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every watch screen on a round 227dp display. Each test checks the key content is on
 * screen; with -Pbytelog.screenshots=/dir it also saves a circular PNG of the render.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-xhdpi")
class WearScreensRenderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val summary = WearTodaySummary(
        eaten = 1260, goal = 2100,
        protein = 92, proteinGoal = 150,
        carbs = 128, carbsGoal = 220,
        fat = 41, fatGoal = 70,
        waterOz = 40f, waterGoalOz = 64f, bottleOz = 16f
    )

    private val oats = WearFoodMatch(
        id = "oats", name = "Rolled oats", brand = "Quaker",
        servingSize = 40f, servingUnit = "g",
        baseCalories = 150f, baseProtein = 5f, baseCarbs = 27f, baseFat = 3f,
        defaultQuantity = 1f, defaultUnit = "cup",
        units = listOf(
            WearUnitOption(unit = "cup", ratioPerUnit = 2f),
            WearUnitOption(unit = "g", ratioPerUnit = 0.025f, isFine = true)
        )
    )

    private fun render(name: String, content: @Composable () -> Unit) {
        compose.setContent { NiblWearTheme { AppScaffold { content() } } }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        save(name)
    }

    /** Flings to the end of the list (where the edge button is fully expanded) and saves that too. */
    private fun saveScrolledToEnd(name: String) {
        repeat(4) { compose.onRoot().performTouchInput { swipeUp() } }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        save(name)
    }

    private fun save(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        // Clip to the round display like a real watch face
        val round = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(round).drawCircle(bmp.width / 2f, bmp.height / 2f, minOf(bmp.width, bmp.height) / 2f, paint)
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { round.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun home() {
        render("wear_home") {
            HomeScreen(summary, phoneConnected = true, waterJustLogged = false, {}, {}, {}, {})
        }
        compose.onNodeWithText("840").assertExists()
        compose.onNodeWithText("Today").assertExists()
        saveScrolledToEnd("wear_home_end")
        compose.onNodeWithText("Log food").assertExists()
    }

    @Test
    fun homeOverGoalAndOffline() {
        render("wear_home_over") {
            HomeScreen(summary.copy(eaten = 2350), phoneConnected = false, waterJustLogged = true, {}, {}, {}, {})
        }
        compose.onNodeWithText("kcal over").assertExists()
    }

    @Test
    fun searchResults() {
        render("wear_search") {
            SearchResultsScreen(
                state = FoodSearchUiState(
                    query = "oats",
                    matches = listOf(oats, oats.copy(id = "o2", name = "Steel cut oats", brand = null))
                ),
                onSelectFood = {}, onSearchAgain = {}
            )
        }
        compose.onNodeWithText("Rolled oats").assertExists()
    }

    @Test
    fun portionEditor() {
        render("wear_portion") {
            PortionEditorScreen(
                state = PortionEditorUiState(food = oats, quantity = 1f, unit = "cup", meal = WearMealOption("breakfast", "Breakfast")),
                onStepQuantity = {}, onQuickQuantity = {}, onPickUnit = {}, onPickMeal = {}, onLog = {}
            )
        }
        compose.onNodeWithText("Rolled oats").assertExists()
        saveScrolledToEnd("wear_portion_end")
        compose.onNodeWithText("Log 300").assertExists()
    }

    @Test
    fun mealPicker() {
        render("wear_meal_picker") {
            MealPickerScreen(meals = WearTodaySummary.defaultMeals(), selectedMealId = "lunch", onSelect = {})
        }
        compose.onNodeWithText("Meal").assertExists()
    }

    @Test
    fun logConfirmation() {
        render("wear_logged") {
            LogConfirmationScreen(
                state = PortionEditorUiState(
                    food = oats,
                    logResult = WearLogFoodResponse(
                        requestId = "r", success = true, entryId = "e1", foodName = "Rolled oats",
                        portionLabel = "1 cup", calories = 300, mealName = "Breakfast"
                    )
                ),
                onUndo = {}, onDone = {}
            )
        }
        compose.onNodeWithText("Logged").assertExists()
    }

    @Test
    fun askAssistantAnswer() {
        render("wear_assistant") {
            AskAssistantScreen(
                state = AskAssistantUiState(
                    prompt = "How much protein do I have left?",
                    answer = "You've had 92 g of protein today — 58 g to go. A Greek yogurt would get you most of the way.",
                    options = listOf("Log Greek yogurt", "Show high-protein snacks")
                ),
                pendingApproval = null,
                onVoiceReply = {}, onSelectOption = {}, onResolveApproval = { _, _ -> }, onDone = {}
            )
        }
        compose.onNodeWithText(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(com.bytelog.wear.R.string.assistant_name)).assertExists()
    }

    @Test
    fun askAssistantApproval() {
        render("wear_assistant_approval") {
            AskAssistantScreen(
                state = AskAssistantUiState(prompt = "Log my usual breakfast"),
                pendingApproval = WearPendingApproval(
                    requestId = "a1",
                    summary = "Log 2 foods to Breakfast?",
                    items = listOf("Rolled oats · 1 cup", "Blueberries · ½ cup")
                ),
                onVoiceReply = {}, onSelectOption = {}, onResolveApproval = { _, _ -> }, onDone = {}
            )
        }
        compose.onNodeWithText("Log 2 foods to Breakfast?").assertExists()
        saveScrolledToEnd("wear_assistant_approval_end")
    }
}
