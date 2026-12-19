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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    private lateinit var foodRepo: FoodRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val today = LocalDate.now().toString()
    private val opened = mutableListOf<String>()

    private val actions = HomeActions(
        search = { _, meal, _, q -> opened += "search:$meal:$q" }, barcode = { _, _, _ -> opened += "barcode" }, photo = { _, _, _ -> opened += "photo" },
        chat = { opened += "chat" }, settings = { opened += "settings" }, recentMeals = { opened += "recent" }, planner = { opened += "planner" },
        shopping = { opened += "shopping" }, kitchen = { opened += "kitchen" }, importRecipe = { opened += "import" }, openRecipe = { opened += "recipe" },
        receipt = { opened += "receipt" }, bestValue = { opened += "value" }, fasting = { opened += "fasting" }, caffeine = { opened += "caffeine" },
        reports = { opened += "reports" }, progressPhotos = { opened += "photos" }, healthConnect = { opened += "health" },
        editFood = { opened += "food" }, family = { opened += "family" },
        familyMember = { id, add -> opened += "member:$id:$add" }
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(context)
        foodRepo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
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

        // A short hold only peeks: let go before the lock and the vessels close again
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Calories", substring = true).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(com.bytelog.app.ui.skin.liquid.LOCK_MS / 2L)
        compose.onNodeWithContentDescription("Calories", substring = true).performTouchInput { up() }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("✓ Done").assertDoesNotExist()

        // Keep holding past the lock time: it locks open showing the foods inside
        compose.onNodeWithContentDescription("Calories", substring = true).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(com.bytelog.app.ui.skin.liquid.LOCK_MS + 150L)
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
        // Today follows the home tiles: the meals come after calories, water, weight and the report cards
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasContentDescription("Add to Breakfast"))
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

    /** A kitchen with lasagna on the Family Table and chili left in the fridge (cooked two days ago). */
    private fun kitchen(): com.bytelog.app.data.family.FamilyTableRepository = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("salt_family_table", Context.MODE_PRIVATE).edit().clear().commit()
        var clock = System.currentTimeMillis() - 2 * 24 * 3_600_000L
        val table = com.bytelog.app.data.family.FamilyTableRepository(context, null, foodRepo, null, clock = { clock })
        table.postRecipe(com.bytelog.app.data.local.model.MealTemplate("t-chili", "Turkey Chili", totalServings = 6f, calories = 2700f, protein = 240f, carbs = 180f, fat = 90f)).getOrThrow()
        clock = System.currentTimeMillis()
        table.postRecipe(com.bytelog.app.data.local.model.MealTemplate("t-lasagna", "Lasagna", totalServings = 8f, calories = 4800f, protein = 320f, carbs = 400f, fat = 200f)).getOrThrow()
        table
    }

    @Test
    fun liquidLogsFromTheTableAndFridgeInOneTap() {
        val table = kitchen()
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                SkinTheme(AppSkin.LIQUID, false, deviceColors = false) { LiquidHomeScreen(diaryVm, actions, null, recipesVm, table) {} }
            }
        }
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        compose.onNodeWithText("TABLE · 12H LEFT").assertExists()
        compose.onNodeWithText("FRIDGE · 9 DAYS LEFT").assertExists()
        shot("liquid_kitchen")
        compose.onNodeWithText("Turkey Chili").performClick()
        waitFor { entries().any { it.foodName == "Turkey Chili" && it.brandName == "Fridge · You" } }
        assertEquals(450f, entries().first { it.foodName == "Turkey Chili" }.calories, 0.5f)

        // Hold for more: say the chili is gone from the fridge
        compose.onNodeWithText("Turkey Chili").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Not in the fridge anymore").performClick()
        waitFor { table.inFridge().isEmpty() }
        settle()
        compose.onNodeWithText("Turkey Chili").assertDoesNotExist()
        compose.onNodeWithText("Lasagna").assertExists()
    }

    @Test
    fun expressiveLogsFromTheKitchenOnTodayAndKitchenTabs() {
        val table = kitchen()
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                SkinTheme(AppSkin.EXPRESSIVE, false, deviceColors = false) { ExpressiveHomeScreen(diaryVm, recipesVm, actions, null, table) {} }
            }
        }
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        // The kitchen comes first on Today, above the calories
        compose.onNodeWithText("From the kitchen").assertExists()
        settle()
        shot("expressive_kitchen_shelf")
        compose.onNodeWithText("Lasagna").performClick()
        waitFor { entries().any { it.foodName == "Lasagna" && it.brandName == "Family Table · You" } }

        compose.onNodeWithText("Kitchen").performClick(); settle()
        compose.onNodeWithText("On the table & in the fridge").assertExists()
        compose.onAllNodesWithText("Turkey Chili").onFirst().performClick()
        waitFor { entries().any { it.foodName == "Turkey Chili" } }
    }

    @Test
    fun customThemeColourRecoloursBothSkins() {
        val green = androidx.compose.ui.graphics.Color(0xFF43A047)
        var skin by androidx.compose.runtime.mutableStateOf(AppSkin.LIQUID)
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false, seedColor = green) {
                SkinTheme(skin, false, deviceColors = false, seedColor = green) {
                    if (skin == AppSkin.LIQUID) LiquidHomeScreen(diaryVm, actions, null) {} else ExpressiveHomeScreen(diaryVm, recipesVm, actions, null) {}
                }
            }
        }
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        shot("liquid_green")
        skin = AppSkin.EXPRESSIVE
        settle()
        shot("expressive_green")
        // The scheme really came from the seed: green primaries in both skins
        val scheme = com.bytelog.app.ui.theme.SeedScheme.scheme(green, false)
        assertTrue(scheme.primary.green > scheme.primary.red && scheme.primary.green > scheme.primary.blue)
        val liquid = com.bytelog.app.ui.skin.liquidPaletteFor(green, false)
        assertTrue(liquid.proDeep.green > liquid.proDeep.red)
    }

    @Test
    fun themeColourPickerSwitchesBetweenDeviceBuiltInAndCustom() {
        var picked by androidx.compose.runtime.mutableStateOf<com.bytelog.app.ui.theme.ThemeColor>(com.bytelog.app.ui.theme.ThemeColor.Default)
        compose.setContent {
            val seed = (picked as? com.bytelog.app.ui.theme.ThemeColor.Custom)?.let { androidx.compose.ui.graphics.Color(it.argb) }
            ByteLogTheme(darkTheme = false, dynamicColor = false, seedColor = seed) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(androidx.compose.material3.MaterialTheme.colorScheme.surface).padding(16.dp)) {
                    com.bytelog.app.ui.components.ThemeColorPicker(picked, { picked = it })
                }
            }
        }
        settle()
        compose.onNodeWithText("Each skin's own colours.").assertExists()
        compose.onNodeWithContentDescription("Theme colour #1E88E5").performClick()
        settle()
        assertEquals(com.bytelog.app.ui.theme.ThemeColor.Custom(0xFF1E88E5.toInt()), picked)
        compose.onNodeWithText("Pick any colour").assertExists()
        compose.onNodeWithText("#1E88E5", substring = true).assertExists()
        shot("theme_picker")
        compose.onNodeWithText("Built-in").performClick()
        assertEquals(com.bytelog.app.ui.theme.ThemeColor.Default, picked)
    }

    @Test
    fun expressiveDark() {
        expressive(dark = true)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        shot("expressive_dark")
    }

    @Test
    fun expressiveHasFamilyHoldToTalkAndFoldsAsYouScroll() {
        val today = LocalDate.now().toString()
        fun e(id: String, name: String, kcal: Float) = FoodEntry(id = id, foodName = name, mealTypeId = "lunch", mealName = "Lunch", quantity = 1f, unit = "bowl", calories = kcal, protein = 30f, carbs = 60f, fat = 20f, entryDate = today)
        val backend = com.bytelog.app.testing.FakeFamily(
            listOf(
                com.bytelog.app.data.remote.FamilyMember("sam", "Sam Rivera", "sam@x.com", mapOf("can_manage_diary" to true)),
                com.bytelog.app.data.remote.FamilyMember("kim", "Kim Lee", "kim@x.com", mapOf("can_view_reports" to true))
            ),
            mapOf("sam" to listOf(e("s1", "Burrito Bowl", 820f)), "kim" to listOf(e("k1", "Salad", 340f)))
        )
        val familyVm = com.bytelog.app.ui.viewmodel.FamilyViewModel(com.bytelog.app.data.family.FamilyRepository(backend, foodRepo))
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                SkinTheme(AppSkin.EXPRESSIVE, false, deviceColors = false) { ExpressiveHomeScreen(diaryVm, recipesVm, actions, null, null, familyVm) {} }
            }
        }
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f && familyVm.state.value.today.size == 2 }
        settle()

        // Family today: tap a person for their day, + to add food straight into it (only for people who allow it)
        shot("expressive_family_top")
        // Scroll down to the family card (Today follows the home tiles, so it sits below weight and the reports)
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
            .performScrollToNode(androidx.compose.ui.test.hasText("Family today"))
        settle()
        shot("expressive_family")
        compose.onNodeWithText("820").assertExists()
        compose.onNodeWithContentDescription("Add food for Sam Rivera").performClick()
        compose.onNodeWithContentDescription("Add food for Kim Lee").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Kim Lee's day").performClick()
        compose.onNodeWithText("Family today").performClick()
        assertTrue(opened.toString(), opened.containsAll(listOf("member:sam:true", "member:kim:false", "family")))
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f) }
        settle()

        // Scrolled down: the date folds into a pill and the toolbar tucks into the FAB
        compose.onNodeWithContentDescription("Back to top").assertExists()
        compose.onNodeWithContentDescription("Search foods").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hold to log by voice", substring = true).assertExists()
        shot("expressive_scrolled")
        compose.onNodeWithContentDescription("Back to top").performClick()
        settle()
        compose.onNodeWithContentDescription("Back to top").assertDoesNotExist()
        compose.onNodeWithContentDescription("Search foods").assertExists()

        // Tap the FAB for shortcuts and choose Search, then hold it to talk
        compose.onNodeWithContentDescription("Hold to log by voice", substring = true).performClick()
        settle()
        compose.onNodeWithText("Search").performClick()
        settle()
        assertTrue(opened.any { it.startsWith("search:") })
        compose.onNodeWithContentDescription("Hold to log by voice", substring = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        settle()
        compose.onNode(androidx.compose.ui.test.hasTestTag("voice-mic"), useUnmergedTree = true).assertExists()
    }

    @Test
    fun expressiveHasTheClassicMealFoodAndTileActions() {
        expressive(dark = false)
        waitFor { diaryVm.dailySummary.value.totalCalories > 1000f }
        settle()
        val list = compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()

        // Today follows the home tiles: weight and the reports are on it, and holding a tile brings up its actions
        list.performScrollToNode(hasText("Weight"))
        compose.onNodeWithText("Weight").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Log weight now").assertExists()
        compose.onNodeWithText("Open weight reports").assertExists()
        shot("expressive_tile_hold")
        compose.onNodeWithText("Customize home layout").performClick()
        settle()

        // ...which opens Arrange Today: hide a card and it's gone from the saved tiles
        compose.onNodeWithText("Arrange Today").assertExists()
        shot("expressive_arrange")
        compose.onNodeWithContentDescription("Hide Reports").performClick()
        waitFor { com.bytelog.app.data.repository.HomeTile.REPORTS in diaryVm.homeTiles.value.hidden }
        compose.onNodeWithText("Done").performClick()
        settle()
        compose.onNodeWithText("Hide Reports").assertDoesNotExist()

        // Hold a food: Classic's actions are in its menu
        list.performScrollToNode(hasText("Pasture Eggs"))
        compose.onAllNodesWithText("Pasture Eggs").onFirst().performTouchInput { longClick() }
        settle()
        listOf("Select", "Add a serving", "Duplicate", "Move to…", "Copy to…", "Edit food", "Remove").forEach { compose.onNodeWithText(it).assertExists() }
        shot("expressive_food_menu")
        compose.onNodeWithText("Select").performClick()
        settle()

        // Pick another; the toolbar turns into what to do with them
        compose.onAllNodesWithText("Overnight Oats").onFirst().performClick()
        settle()
        compose.onNodeWithContentDescription("2 selected").assertExists()
        compose.onNodeWithContentDescription("Search foods").assertDoesNotExist()
        shot("expressive_selecting")
        compose.onNodeWithContentDescription("Delete selected").performClick()
        waitFor { entries().map { it.foodName } == listOf("Chicken Breast") }
        settle()
        // The toolbar is back (tucked into the FAB while scrolled down)
        compose.onNodeWithContentDescription("Delete selected").assertDoesNotExist()
        compose.onNodeWithContentDescription("Hold to log by voice", substring = true).assertExists()

        // A meal's menu: copy, move, templates, save, clear
        list.performScrollToNode(hasContentDescription("Lunch options"))
        compose.onNodeWithContentDescription("Lunch options").performClick()
        settle()
        listOf("Copy yesterday's Lunch", "Templates", "Select foods", "Copy meal to…", "Move meal to…", "Save as template", "Clear meal")
            .forEach { compose.onNodeWithText(it).assertExists() }
        shot("expressive_meal_menu")
        compose.onNodeWithText("Clear meal").performClick()
        settle()
        compose.onNodeWithText("Clear Meal").performClick()
        waitFor { entries().isEmpty() }
    }

}
