package com.bytelog.app.ui.skin

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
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
import com.bytelog.app.ui.skin.expressive.ExpressiveHomeScreen
import com.bytelog.app.ui.skin.liquid.LiquidHomeScreen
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

/**
 * Renders the Expressive and Liquid skins over real repositories (in-memory database, no network), drives their
 * gestures and checks they change the same diary the Classic skin does. -Pbytelog.screenshots=<dir> keeps PNGs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SkinScreensRenderTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ByteLogDatabase
    private lateinit var diaryVm: DiaryViewModel
    private lateinit var recipesVm: RecipesViewModel
    private lateinit var water: WaterRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val today = LocalDate.now().toString()
    private val opened = mutableListOf<String>()

    private val actions = HomeActions(
        search = { _, meal, _, q -> opened += "search:$meal:$q" }, barcode = { _, _, _ -> opened += "barcode" }, photo = { _, _, _ -> opened += "photo" },
        chat = { opened += "chat" }, settings = { opened += "settings" }, recentMeals = { opened += "recent" }, planner = { opened += "planner" },
        shopping = { opened += "shopping" }, kitchen = { opened += "kitchen" }, importRecipe = { opened += "import" }, openRecipe = { opened += "recipe" },
        receipt = { opened += "receipt" }, bestValue = { opened += "value" }, fasting = { opened += "fasting" }, caffeine = { opened += "caffeine" },
        reports = { opened += "reports" }, progressPhotos = { opened += "photos" }, healthConnect = { opened += "health" },
        editFood = { opened += "food" }, family = { opened += "family" }
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(context)
        val foodRepo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        val templates = MealTemplateRepository(db.mealTemplateDao(), scope, db.foodEntryDao(), foodRepo)
        val recipes = RecipeRepository(db.recipeDetailsDao(), db.ingredientAliasDao(), db.foodDao(), foodRepo, templates, NoAi, NoFoodSearch)
        recipesVm = RecipesViewModel(recipes, MealPrepRepository(db.prepBatchDao(), foodRepo, scope), templates, foodRepo)
        water = WaterRepository(db.waterLogDao(), settings, scope)
        diaryVm = DiaryViewModel(foodRepo, water, settings, WeightRepository(db.weightDao(), settings, scope), templates, null)
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        water.setDefaultContainer(20f, "Bottle")

        val foods = listOf(
            FoodItem("f-oats", "Overnight Oats", servingSize = 1f, servingUnit = "bowl", calories = 380f, protein = 14f, carbs = 54f, fat = 9f),
            FoodItem("f-eggs", "Pasture Eggs", servingSize = 5f, servingUnit = "egg", calories = 350f, protein = 30f, carbs = 2f, fat = 25f),
            FoodItem("f-chicken", "Chicken Breast", servingSize = 200f, servingUnit = "g", calories = 330f, protein = 62f, carbs = 0f, fat = 7f),
            FoodItem("f-whey", "Whey Isolate Shake", servingSize = 1f, servingUnit = "scoop", calories = 120f, protein = 25f, carbs = 3f, fat = 1f),
            FoodItem("f-yogurt", "Greek Yogurt + Berries", servingSize = 1f, servingUnit = "cup", calories = 180f, protein = 22f, carbs = 18f, fat = 2f)
        )
        db.foodDao().insertFoods(foods)
        fun entry(f: FoodItem, meal: String, mealId: String, minutesAgo: Long) = FoodEntry(
            id = "e-${f.id}", foodId = f.id, foodName = f.name, mealTypeId = mealId, mealName = meal, quantity = f.servingSize, unit = f.servingUnit,
            calories = f.calories, protein = f.protein, carbs = f.carbs, fat = f.fat, entryDate = today,
            createdAt = System.currentTimeMillis() - minutesAgo * 60_000
        )
        foodRepo.commitMultiAdd(listOf(entry(foods[0], "Breakfast", "breakfast", 300), entry(foods[1], "Breakfast", "breakfast", 200), entry(foods[2], "Lunch", "lunch", 60)))
        repeat(3) { water.quickAddWaterOz(today, 20f, null, "Bottle") }
        waitFor { db.waterLogDao().getTotalWaterForDate(today).first() > 1700f }
    }

    @After
    fun tearDown() { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }

    private fun waitFor(timeoutMs: Long = 15_000, condition: suspend () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!runBlocking { condition() }) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(25)
        }
    }

    private fun settle() {
        repeat(8) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(250); Thread.sleep(30) }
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

    private fun entries() = runBlocking { db.foodEntryDao().getEntriesForDate(today).first() }

    private fun liquid(dark: Boolean) = compose.setContent {
        ByteLogTheme(darkTheme = dark, dynamicColor = false) { SkinTheme(AppSkin.LIQUID, dark, deviceColors = false) { LiquidHomeScreen(diaryVm, actions, null) {} } }
    }

    private fun expressive(dark: Boolean) = compose.setContent {
        ByteLogTheme(darkTheme = dark, dynamicColor = false) { SkinTheme(AppSkin.EXPRESSIVE, dark, deviceColors = false) { ExpressiveHomeScreen(diaryVm, recipesVm, actions, null) {} } }
    }

    @Test
    fun liquidShowsTotalsAndLocksOpenToRemoveFood() {
        liquid(dark = false)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        compose.onNodeWithText("1,060").assertExists()
        compose.onNodeWithText("106g").assertExists()
        compose.onNodeWithText("60").assertExists() // 3 x 20 oz
        shot("liquid_light")

        // Hold the calories vessel past two seconds: it locks open showing the foods inside
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Calories", substring = true).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(2100)
        compose.onNodeWithContentDescription("Calories", substring = true).performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        settle()
        compose.onNodeWithText("✓ Done").assertExists()
        compose.onAllNodesWithText("Chicken Breast").onFirst().assertExists()
        shot("liquid_locked")

        // Tap a food for its nutrition facts
        compose.onAllNodesWithText("Chicken Breast").onFirst().performClick()
        settle()
        compose.onNodeWithText("NUTRITION FACTS").assertExists()
        shot("liquid_detail")
        compose.onNodeWithText("Remove").performClick()
        waitFor { entries().none { it.foodName == "Chicken Breast" } }
        assertEquals(2, entries().size)

        // Swipe another away
        settle()
        compose.onAllNodesWithText("Pasture Eggs").onFirst().performTouchInput { swipeLeft() }
        waitFor { entries().none { it.foodName == "Pasture Eggs" } }
        assertEquals(listOf("Overnight Oats"), entries().map { it.foodName })
    }

    @Test
    fun liquidSearchPillLogsInOneTapAndTankSwipesBottles() {
        liquid(dark = true)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        shot("liquid_dark")
        compose.onNodeWithText("Add food to", substring = true).performClick()
        settle()
        val field = compose.onNode(androidx.compose.ui.test.hasSetTextAction())
        field.performTextInput("whey")
        settle()
        shot("liquid_search")
        compose.onNodeWithText("Whey Isolate", substring = true).performClick()
        waitFor { entries().any { it.foodName == "Whey Isolate Shake" } }
        compose.onNodeWithText("Search everywhere ›").performClick()
        assertTrue(opened.any { it.startsWith("search:") && it.endsWith(":whey") })

        // Swipe the tank right two bottles
        compose.onNodeWithContentDescription("Water", substring = true).performTouchInput { swipeRight(startX = left + 20f, endX = left + 20f + 100.dp.toPx()) }
        waitFor { db.waterLogDao().getTotalWaterForDate(today).first() > 2900f }

        // The drawer reaches everything else
        compose.onNodeWithText("Plan · Kitchen · Body · Settings").performClick()
        settle()
        shot("liquid_drawer")
        compose.onNodeWithText("Fasting").performScrollTo().performClick()
        assertTrue("fasting" in opened)
    }

    @Test
    fun expressiveTabsReachEveryFeature() {
        expressive(dark = false)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        compose.onNodeWithText("Breakfast").assertExists()
        shot("expressive_today")
        compose.onNodeWithContentDescription("Add to Breakfast").performClick()
        assertTrue(opened.any { it.startsWith("search:") })

        compose.onNodeWithText("Plan").performClick(); settle(); shot("expressive_plan")
        compose.onNodeWithText("Shopping").performClick()
        compose.onNodeWithText("Kitchen").performClick(); settle(); shot("expressive_kitchen")
        compose.onNodeWithText("You").performClick(); settle(); shot("expressive_you")
        compose.onNodeWithText("Reports").performClick()
        assertTrue("shopping" in opened && "reports" in opened)
    }

    @Test
    fun expressiveDark() {
        expressive(dark = true)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        shot("expressive_dark")
    }
}
