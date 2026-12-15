package com.bytelog.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.MealPrepRepository
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.RecipeRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.testing.NoAi
import com.bytelog.app.ui.screens.DiaryScreen
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** The Classic diary's Timeline view: the day's food in the order it was eaten, switched to from "By meal". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class DiaryTimelineUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ByteLogDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var diaryVm: DiaryViewModel
    private lateinit var recipesVm: RecipesViewModel
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        settings.saveDiaryTimeline(false)
        val repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        val templates = MealTemplateRepository(db.mealTemplateDao(), scope, db.foodEntryDao(), repo)
        val recipes = RecipeRepository(db.recipeDetailsDao(), db.ingredientAliasDao(), db.foodDao(), repo, templates, NoAi, NoFoodSearch)
        recipesVm = RecipesViewModel(recipes, MealPrepRepository(db.prepBatchDao(), repo, scope), templates, repo)
        diaryVm = DiaryViewModel(repo, WaterRepository(db.waterLogDao(), settings, scope), settings,
            WeightRepository(db.weightDao(), settings, scope), templates, null)
    }

    @After
    fun tearDown() {
        // The choice is kept app-wide; put it back so other diary tests see meals
        runBlocking { settings.saveDiaryTimeline(false) }
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private fun waitFor(timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(25)
        }
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun scrollTo(key: String) {
        val lists = compose.onAllNodes(hasScrollToKeyAction())
        (0 until lists.fetchSemanticsNodes().size).firstOrNull { i -> runCatching { lists[i].performScrollToKey(key) }.isSuccess }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun timelineListsTheDayInTheOrderItWasEaten() {
        val today = LocalDate.now().toString()
        fun food(id: String, name: String, meal: String, time: String?, kcal: Float, created: Long) = FoodEntry(
            id = id, foodName = name, mealTypeId = meal.lowercase(), mealName = meal, quantity = 1f, unit = "serving",
            calories = kcal, protein = 10f, carbs = 10f, fat = 5f, entryDate = today, entryTime = time,
            syncStatus = FoodEntry.SYNC_STATUS_SYNCED, createdAt = created
        )
        runBlocking {
            db.foodEntryDao().insertEntries(
                listOf(
                    food("lunch", "Turkey Sandwich", "Lunch", "12:40:00", 520f, 3),
                    food("eggs", "Scrambled Eggs", "Breakfast", "08:15:00", 210f, 1),
                    food("coffee", "Latte", "Breakfast", "08:15:20", 120f, 2),
                    food("dinner", "Leftover Chili", "Dinner", null, 640f, 4),
                )
            )
        }
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> }, onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
            }
        }
        waitFor { diaryVm.entriesForDate.value.size == 4 }
        scrollTo("meals_view")
        waitFor { shown("Timeline") }
        compose.onAllNodesWithText("Timeline").onFirst().performClick()
        waitFor { runBlocking { settings.diaryTimeline.first() } }
        // The meal cards show the same times, so wait for what only the timeline shows before checking the rest
        waitFor { scrollTo("timeline"); shown("4 h 25 min later") }

        // A moment at 8:15 with both breakfast foods, the gap to lunch, and the dinner copied without a time at the end
        val use24h = android.text.format.DateFormat.is24HourFormat(compose.activity)
        assertTrue(shown(if (use24h) "08:15" else "8:15 AM"))
        assertTrue(shown(if (use24h) "12:40" else "12:40 PM"))
        assertTrue(shown("No time set"))
        assertTrue(shown("Breakfast • "))
        assertTrue(shown("330 kcal"))   // the 8:15 moment's two foods together
        shot("diary_timeline")

        // Back to the meal cards, and the choice is kept
        scrollTo("meals_view")
        compose.onAllNodesWithText("By meal").onFirst().performClick()
        waitFor { !runBlocking { settings.diaryTimeline.first() } }
        assertEquals(false, runBlocking { settings.diaryTimeline.first() })
    }
}
