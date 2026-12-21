package com.bytelog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToIndexAction
import com.bytelog.app.ui.theme.ColorStyle
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.longClick
import androidx.compose.material.icons.filled.Add
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.HomeTile
import com.bytelog.app.data.repository.HomeTiles
import com.bytelog.app.data.repository.TileSize
import com.bytelog.app.data.repository.MealPrepRepository
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.RecipeRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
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

/** The home dashboard: tiles in their sizes, the folding top, and editing it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class HomeLayoutUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ByteLogDatabase
    private lateinit var repo: FoodRepository
    private lateinit var settings: SettingsRepository
    private lateinit var diaryVm: DiaryViewModel
    private lateinit var recipesVm: RecipesViewModel
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        val templates = MealTemplateRepository(db.mealTemplateDao(), scope, db.foodEntryDao(), repo)
        val recipes = RecipeRepository(db.recipeDetailsDao(), db.ingredientAliasDao(), db.foodDao(), repo, templates, NoAi, NoFoodSearch)
        recipesVm = RecipesViewModel(recipes, MealPrepRepository(db.prepBatchDao(), repo, scope), templates, repo)
        diaryVm = DiaryViewModel(repo, WaterRepository(db.waterLogDao(), settings, scope), settings,
            WeightRepository(db.weightDao(), settings, scope), templates, null)
    }

    @After
    fun tearDown() {
        runBlocking {
            settings.saveHomeTiles(HomeTiles.DEFAULT)
            settings.saveFabMenuLayout(com.bytelog.app.data.repository.FabMenuLayout.DEFAULT)
            settings.saveColorStyle(com.bytelog.app.ui.theme.ColorStyle.BALANCED)
        }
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

    private fun shot(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        compose.waitForIdle()
        val root = android.view.inspector.WindowInspector.getGlobalWindowViews().lastOrNull() ?: compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun top(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().first().boundsInRoot.top

    private fun face(tile: HomeTile) = com.bytelog.app.ui.dashboard.TileFace(
        tile.title, androidx.compose.material.icons.Icons.Default.Add, androidx.compose.ui.graphics.Color(0xFF8CCDFF),
        androidx.compose.ui.graphics.Color(0xFF004B70), value = if (tile.ordinal % 2 == 0) "${tile.ordinal * 10}" else null, detail = tile.description
    )

    private fun diary(onOpenReports: () -> Unit = {}) {
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenReports = onOpenReports, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> }, onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
            }
        }
    }

    @Test
    fun firstTouchOpensShortcutsAfterLoadingDiaryUnderSplash() {
        val target = mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)
        var showing by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ByteLogTheme(darkTheme = false) {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.bytelog.app.ui.splash.LocalSplashFab provides if (showing) target else null
                ) {
                    androidx.compose.foundation.layout.Box {
                        DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {},
                            onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> },
                            onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
                        if (showing) com.bytelog.app.ui.splash.AnimatedSplashScreen { showing = false }
                    }
                }
            }
        }
        // No waiting for the streak, sync or preferences before the first tap.
        compose.mainClock.advanceTimeBy(1584)
        compose.waitForIdle()
        assertTrue(showing)
        compose.onNodeWithContentDescription("Add food").performTouchInput { click() }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText("Picture").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue(!showing)
        compose.onNodeWithText("Picture").assertIsDisplayed()
        // A pressed + alone is not success. The shortcuts must be in the activity's
        // existing Compose root and ready to receive touches without a window handoff.
        repeat(3) {
            compose.onRoot().assertExists()
            compose.onNodeWithTag("quick-actions").assertIsDisplayed()
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithTag("quick-actions").assertDoesNotExist()
            val add = compose.onNodeWithContentDescription("Add food")
            add.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(80)
            add.performTouchInput { up() }
            compose.onNodeWithText("Picture").assertIsDisplayed()
        }
    }

    @Test
    fun materialDashboard() {
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        val today = java.time.LocalDate.now()
        runBlocking {
            db.foodEntryDao().insertEntries((0..8).map { i ->
                com.bytelog.app.data.local.model.FoodEntry(id = "meal-$i", foodName = "Lunch", mealTypeId = "lunch",
                    mealName = "Lunch", quantity = 1f, calories = when (i) { 0 -> 1460f; 2, 5 -> 1750f; else -> 2170f },
                    protein = 108f, carbs = 158f, fat = 44f, entryDate = today.minusDays(i.toLong()).toString(),
                    createdAt = System.currentTimeMillis() - 21600000L - i * 86400000L, syncStatus = "synced")
            })
            db.waterLogDao().insertLog(com.bytelog.app.data.local.model.WaterLogEntry(entryDate = today.toString(), waterMl = 1183f))
            db.weightDao().insertOrUpdateAll(listOf(181f, 180f, 180.5f, 179f, 178f, 179f, 177.5f).mapIndexed { i, w ->
                com.bytelog.app.data.local.model.WeightEntry(today.minusDays(6L - i).toString(), w)
            })
        }
        val dark = androidx.compose.runtime.mutableStateOf(false)
        var style by mutableStateOf(com.bytelog.app.ui.theme.ColorStyle.BALANCED)
        compose.setContent {
            ByteLogTheme(darkTheme = dark.value, colorStyle = style, seedColor = androidx.compose.ui.graphics.Color(0xFF126747)) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> }, onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
            }
        }
        waitFor { compose.onAllNodesWithText("9-day streak").fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.advanceTimeBy(1200)
        assertTrue(top("9-day streak") < top("PROTEIN"))
        shot("dashboard_light")
        compose.runOnIdle { style = com.bytelog.app.ui.theme.ColorStyle.MONOTONE }
        compose.mainClock.advanceTimeBy(600)
        shot("monotone")
        compose.runOnIdle { style = com.bytelog.app.ui.theme.ColorStyle.VIVID }
        compose.mainClock.advanceTimeBy(600)
        shot("vivid")
        compose.runOnIdle { style = com.bytelog.app.ui.theme.ColorStyle.BALANCED }
        compose.runOnIdle { dark.value = true }
        compose.mainClock.advanceTimeBy(1200)
        shot("dashboard_dark")
        if (System.getProperty("bytelog.screenshots") != null) {
            for (palette in listOf(ColorStyle.EXPRESSIVE, ColorStyle.FRUIT_SALAD, ColorStyle.TONAL_SPOT)) {
                compose.runOnIdle { style = palette }
                compose.mainClock.advanceTimeBy(600)
                shot("dashboard_${palette.name}")
            }
        }
    }

    @Test
    fun calendarBrowsesMonthsAndOpensTheSelectedDiary() {
        val today = java.time.LocalDate.now()
        val saturday = com.bytelog.app.data.analytics.lastWeekEnd(today)
        val date = saturday.minusDays(1)
        runBlocking {
            fun food(id: String, calories: Float, deleted: Boolean = false) =
                com.bytelog.app.data.local.model.FoodEntry(id = id, foodName = "Meal", mealTypeId = "lunch",
                    mealName = "Lunch", quantity = 1f, calories = calories, protein = 30f, carbs = 20f, fat = 10f,
                    entryDate = date.toString(), syncStatus = if (deleted) "pending_delete" else "synced")
            db.foodEntryDao().insertEntries(listOf(
                food("a", 1000f), food("b", 1200f), food("c", 500f, true),
                food("d", 1400f).copy(entryDate = saturday.toString()),
                food("e", 2000f).copy(entryDate = saturday.minusWeeks(1).toString())
            ))
        }
        diary()
        val calendar = "Open progress calendar and weekly rewind"
        waitFor { compose.onAllNodesWithContentDescription(calendar).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(calendar).performClick()
        compose.onNodeWithContentDescription("Previous month").performClick()
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.onNodeWithText("Weekly rewind").performClick()
        compose.onNodeWithText("-200 kcal/day").assertExists()
        compose.onNodeWithText("+15 g protein/day").assertExists()
        shot("rewind")
        compose.onNodeWithContentDescription("Previous week").performClick()
        compose.onNodeWithContentDescription("Previous week").performClick()
        compose.onNodeWithText("No food logged this week.").assertExists()
        compose.onNodeWithContentDescription("Next week").performClick()
        compose.onNodeWithContentDescription("Next week").performClick()
        compose.onNodeWithText("See in calendar").performScrollTo().performClick()
        if (date.month != saturday.month) compose.onNodeWithContentDescription("Previous month").performClick()
        compose.onNodeWithText(date.dayOfMonth.toString()).performClick()
        compose.onNodeWithText("2200 kcal · 60 g protein").assertExists()
        shot("calendar")
        compose.onNodeWithText("Open diary").performScrollTo().performClick()
        waitFor { diaryVm.selectedDate.value == date.toString() }
    }

    @Test
    fun shortcutGridUsesBothSavedOrders() {
        val layout = com.bytelog.app.data.repository.FabMenuLayout.DEFAULT.move(3, 0).move(7, 4)
        runBlocking { settings.saveFabMenuLayout(layout) }
        diary()
        waitFor { compose.onAllNodesWithText("0-day streak").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Add food").performClick()
        waitFor { compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() }
        fun bounds(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("quick-actions")))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("Donkey").left < bounds("Search").left)
        assertTrue(bounds("Search").top < bounds("Picture").top)
        assertTrue(bounds("Reports").top < bounds("Water").top)
        shot("reordered")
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
        compose.waitForIdle()
        compose.onNodeWithText("Salt’s built-in tomato accent.").assertExists()
        compose.onNodeWithContentDescription("Theme colour #1E88E5").performClick()
        compose.waitForIdle()
        assertEquals(com.bytelog.app.ui.theme.ThemeColor.Custom(0xFF1E88E5.toInt()), picked)
        compose.onNodeWithText("Pick any colour").assertExists()
        compose.onNodeWithText("#1E88E5", substring = true).assertExists()
        shot("theme_picker")
        compose.onNodeWithText("Built-in").performClick()
        assertEquals(com.bytelog.app.ui.theme.ThemeColor.Default, picked)
    }

    @Test
    fun materialStylesPreviewAndApply() {
        var style by mutableStateOf(ColorStyle.BALANCED)
        val source = com.bytelog.app.ui.theme.ThemeColor.Custom(0xFF6665BF.toInt())
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            ByteLogTheme(darkTheme = true, seedColor = androidx.compose.ui.graphics.Color(source.argb), colorStyle = style) {
                Surface {
                    com.bytelog.app.ui.components.MaterialStylePicker(style, source) { style = it }
                }
            }
        }
        compose.onNodeWithText("Material styles").performClick()
        compose.onNodeWithText("Tonal Spot").assertExists()
        shot("material_styles")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("CMF"))
        shot("material_styles_bottom")
        compose.onNodeWithText("Fruit Salad").performClick()
        compose.waitForIdle()
        assertEquals(ColorStyle.FRUIT_SALAD, style)
        compose.onNodeWithText("Fruit Salad").assertExists()
    }

    @Test
    fun settingsKeepsNavigationAndTonalGroups() {
        var returned = false
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            ByteLogTheme(darkTheme = false, seedColor = androidx.compose.ui.graphics.Color(0xFF126747)) {
                com.bytelog.app.ui.screens.SettingsScreen(settings, repo, onNavigateBack = { returned = true },
                    onOpenMyFoods = {}, onOpenFamily = {}, onOpenHealthConnectDetail = {}, onOpenReports = {},
                    onOpenProgressPhotos = {}, onOpenFasting = {}, onOpenCaffeine = {})
            }
        }
        compose.onNodeWithText("Settings").assertExists()
        shot("settings_light")
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNodeWithText("Monotone").performScrollTo().performClick()
        waitFor { runBlocking { settings.colorStyle.first() } == com.bytelog.app.ui.theme.ColorStyle.MONOTONE }
        assertTrue(compose.onAllNodesWithText("Theme colour").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Vivid").performClick()
        waitFor { runBlocking { settings.colorStyle.first() } == com.bytelog.app.ui.theme.ColorStyle.VIVID }
        waitFor { compose.onAllNodesWithText("Theme colour").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Theme colour").performScrollTo()
        shot("appearance")
        compose.onNodeWithText("Material styles").performScrollTo().performClick()
        compose.onNodeWithText("Expressive").performClick()
        waitFor { runBlocking { settings.colorStyle.first() } == ColorStyle.EXPRESSIVE }
        compose.waitForIdle()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNodeWithText("Add menu").performScrollTo().performClick()
        compose.onNodeWithText("Smaller shortcuts").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Move Picture up").performClick()
        compose.waitForIdle()
        waitFor { runBlocking { settings.fabMenuLayout.first() }.order.first().key == "photo" }
        compose.onNodeWithText("Large cards").assertExists()
        compose.onNodeWithContentDescription("Move Settings up").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Move Water up").performClick()
        compose.waitForIdle()
        waitFor { runBlocking { settings.fabMenuLayout.first() }.order[4].key == "water" }
        shot("order_settings")
        compose.onNodeWithContentDescription("Back").performClick()
        assertTrue(returned)
    }

    @Test
    fun keypadRetainsDecimalAndDeleteActions() {
        var amount by mutableStateOf("")
        compose.setContent {
            ByteLogTheme(darkTheme = false, seedColor = androidx.compose.ui.graphics.Color(0xFF126747)) {
                com.bytelog.app.ui.components.CustomNumpad(amount, { amount = it })
            }
        }
        listOf("3", ".", "5", "⌫", "2").forEach { compose.onNodeWithText(it).performClick() }
        compose.runOnIdle { assertEquals("3.2", amount) }
        shot("keypad")
    }

    @Test
    fun shortcutsDismissAndReopenWithTouch() {
        diary()
        val fab = compose.onNodeWithContentDescription("Add food")
        val menu = compose.onNodeWithTag("quick-actions")
        fab.performTouchInput { down(center); cancel() }
        menu.assertDoesNotExist()
        fab.performTouchInput { click() }
        menu.assertIsDisplayed()
        compose.onRoot().performTouchInput { click(topCenter + androidx.compose.ui.geometry.Offset(0f, 40f)) }
        menu.assertDoesNotExist()
        fab.performTouchInput { click() }
        menu.performTouchInput { swipeDown(startY = 10f, endY = centerY) }
        menu.assertDoesNotExist()
        fab.performTouchInput { click() }
        menu.assertIsDisplayed()
    }

    @Test
    fun shortcutsIncludeWeightAndOpenReports() {
        var opened = false
        diary { opened = true }
        waitFor { compose.onAllNodesWithText("0-day streak").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Add food").performClick()
        waitFor { compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() }
        listOf("Search", "Picture", "Scan", "Donkey").forEach {
            assertTrue(compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        shot("shortcut_sheet")
        compose.onNodeWithText("Weight").assertExists()
        compose.onNode(hasText("Reports") and hasAnyAncestor(hasTestTag("quick-actions"))).performTouchInput { click() }
        compose.onNodeWithTag("quick-actions").assertDoesNotExist()
        compose.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun weightFormOpensTrendWithoutSaving() {
        // Robolectric cannot idle a text field in a dialog window. Render its form directly.
        var opened = false
        var dismissed = false
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                com.bytelog.app.ui.components.WeightLogForm(177f, "lbs", "2026-01-02",
                    onDismiss = { dismissed = true }, onReports = { opened = true },
                    onSaveWeight = { _, _ -> error("Viewing a trend should not log weight") })
            }
        }
        compose.onNodeWithText("Trend").performClick()
        assertTrue(dismissed)
        compose.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun weightReportShowsMeasuredChangeAndLetsYouSwitchRanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val today = java.time.LocalDate.now()
        runBlocking {
            settings.saveWeightUnit("lbs")
            db.weightDao().insertOrUpdateAll(listOf(
                com.bytelog.app.data.local.model.WeightEntry(today.minusDays(10).toString(), 180f),
                com.bytelog.app.data.local.model.WeightEntry(today.minusDays(2).toString(), 178f),
                com.bytelog.app.data.local.model.WeightEntry(today.toString(), 177f)
            ))
        }
        val weights = WeightRepository(db.weightDao(), settings, scope)
        val repo = com.bytelog.app.data.reports.ReportsRepository(
            db.foodEntryDao(), db.waterLogDao(), db.weightDao(), settings,
            com.bytelog.app.health.HealthConnectExtendedSync(context, weights)
        )
        val vm = com.bytelog.app.ui.reports.ReportsViewModel(repo, com.bytelog.app.data.reports.ReportConfigStore(context))
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                com.bytelog.app.ui.reports.ReportsScreen(vm, onBack = {}, startOnWeight = true)
            }
        }
        waitFor { compose.onAllNodesWithText("Weight & TDEE").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("7D").performClick()
        waitFor { compose.onAllNodesWithText("-1.0").fetchSemanticsNodes().isNotEmpty() }
        shot("weight_week")
        compose.onNodeWithText("30D").performClick()
        waitFor { compose.onAllNodesWithText("-3.0").fetchSemanticsNodes().isNotEmpty() }
        shot("weight_month")
        compose.onNodeWithText("Overview").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasScrollToKeyAction()).performScrollToKey("WEIGHT_TDEE")
        waitFor { compose.onAllNodesWithText("3 weigh-ins · lbs").fetchSemanticsNodes().isNotEmpty() }
        shot("reports_overview")
    }

    private fun saveTiles(tiles: HomeTiles) = runBlocking { settings.saveHomeTiles(tiles); settings.homeTiles.first { it == tiles } }

    @Test
    fun theEditorMovesResizesRemovesAndAddsTiles() {
        var tiles by mutableStateOf(HomeTiles.DEFAULT)
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    com.bytelog.app.ui.dashboard.HomeTilesEditor(tiles, ::face, onChange = { tiles = it }, onDone = {})
                }
            }
        }
        compose.waitForIdle()
        shot("home_tiles_1_editor")

        // A tap changes the size: full, half, small
        compose.onNodeWithContentDescription("Water, Full width").performClick()
        compose.waitForIdle()
        assertEquals(TileSize.HALF, tiles.sizeOf(HomeTile.WATER))
        compose.onNodeWithContentDescription("Weight, Full width").performClick()
        compose.waitForIdle()
        assertEquals(TileSize.HALF, tiles.sizeOf(HomeTile.WEIGHT))
        compose.onNodeWithContentDescription("Weight, Half width").performClick()
        compose.waitForIdle()
        assertEquals(TileSize.SMALL, tiles.sizeOf(HomeTile.WEIGHT))

        // Hold and drag: weight goes in front of water
        val before = tiles.visible.indexOfFirst { it.tile == HomeTile.WEIGHT }
        compose.onNodeWithContentDescription("Weight, Small").performTouchInput {
            down(center)
            advanceEventTime(900)
            repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(-30f, -4f)) }
            up()
        }
        compose.waitForIdle()
        val after = tiles.visible.indexOfFirst { it.tile == HomeTile.WEIGHT }
        assertTrue("dragged earlier ($before -> $after)", after < before)
        assertEquals(HomeTile.values().size, tiles.order.size)

        // × takes a tile off; the tray puts it back at the end
        compose.onNodeWithContentDescription("Remove Calories").performClick()
        compose.waitForIdle()
        assertTrue(HomeTile.CALORIES in tiles.hidden)
        compose.onNode(androidx.compose.ui.test.hasScrollToKeyAction()).performScrollToKey("add_tray")
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("ADD TILES").fetchSemanticsNodes().isNotEmpty())
        shot("home_tiles_3_removed")
        compose.onNodeWithText("Calories").performClick()
        compose.waitForIdle()
        assertEquals(HomeTile.CALORIES, tiles.visible.last().tile)

        compose.onNodeWithText("Reset").performClick()
        compose.waitForIdle()
        assertEquals(HomeTiles.DEFAULT, tiles)
    }

    @Test
    fun theDiaryShowsTilesInTheirSizesAndTheTopOnesFold() {
        // Water and weight side by side at the top, the calorie card under them, the shortcuts as small tiles
        val custom = HomeTiles.DEFAULT
            .resize(HomeTile.WATER, TileSize.HALF).resize(HomeTile.WEIGHT, TileSize.HALF)
            .moveVisible(0, 2)
        assertEquals(listOf(HomeTile.WATER, HomeTile.WEIGHT, HomeTile.CALORIES), custom.visible.take(3).map { it.tile })
        saveTiles(custom)
        diary()
        waitFor { diaryVm.homeTiles.value == custom }
        waitFor { compose.onAllNodesWithText("PROTEIN").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("half tiles above the calorie card", top("WATER") < top("PROTEIN"))
        assertTrue("water and weight side by side", kotlin.math.abs(top("WATER") - top("WEIGHT")) < 4f)
        shot("home_tiles_4_diary_custom")
        // The shortcuts are small tiles in one row
        assertTrue(kotlin.math.abs(top("Reports") - top("Photos")) < 4f)

        compose.onNodeWithText("PROTEIN").performTouchInput { swipeUp(startY = centerY, endY = centerY - 700f, durationMillis = 500) }
        compose.waitForIdle()
        shot("home_tiles_5_diary_folded")
        assertTrue("the calorie card folded to a strip", compose.onAllNodesWithText("KCAL").fetchSemanticsNodes().isNotEmpty())

    }

    @Test
    fun smallTilesOnTopFoldIntoSmallStripsAndCardsCanBeHalfWidth() {
        var tiles = HomeTiles.DEFAULT
        listOf(HomeTile.HEALTH_CONNECT, HomeTile.PROGRESS_PHOTOS, HomeTile.REPORTS).forEach { tiles = tiles.moveTo(it, tiles.visible.first().tile) }
        tiles = tiles.resize(HomeTile.MEAL_PLAN, TileSize.HALF).resize(HomeTile.SHOPPING, TileSize.HALF)
            .resize(HomeTile.WATER, TileSize.SMALL).resize(HomeTile.WEIGHT, TileSize.SMALL)
            .moveTo(HomeTile.MEAL_PLAN, HomeTile.WATER).moveTo(HomeTile.SHOPPING, HomeTile.WATER)
        assertEquals(listOf(HomeTile.REPORTS, HomeTile.PROGRESS_PHOTOS, HomeTile.HEALTH_CONNECT), tiles.visible.take(3).map { it.tile })
        saveTiles(tiles)
        diary()
        waitFor { diaryVm.homeTiles.value == tiles }
        waitFor { compose.onAllNodesWithText("PROTEIN").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("small tiles in one row", kotlin.math.abs(top("Reports") - top("Photos")) < 4f)
        assertTrue("meal plan and shopping side by side", kotlin.math.abs(top("MEAL PLAN") - top("SHOPPING")) < 4f)
        shot("home_tiles_8_small_top")
        compose.onNodeWithText("PROTEIN").performTouchInput { swipeUp(startY = centerY, endY = centerY - 700f, durationMillis = 500) }
        compose.waitForIdle()
        shot("home_tiles_9_small_top_folded")
    }

    @Test
    fun tappingASmallTileOpensItOutAndShowLessPutsItBack() {
        saveTiles(HomeTiles.DEFAULT)
        diary()
        waitFor { compose.onAllNodesWithText("Reports").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Reports").performClick()
        waitFor { compose.onAllNodesWithText("Show less").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the full version shows more", compose.onAllNodesWithText("Days logged this week", substring = true).fetchSemanticsNodes().isNotEmpty())
        // The small tiles keep their row; the panel opens below it
        assertTrue("row unchanged", kotlin.math.abs(top("Reports") - top("Photos")) < 4f)
        assertTrue("panel under the row", top("Days logged this week") > top("Photos"))
        shot("home_tiles_10_small_opened")
        // Tapping the small tile again closes it
        compose.onNodeWithText("Reports").performClick()
        waitFor { compose.onAllNodesWithText("Show less").fetchSemanticsNodes().isEmpty() }
        assertEquals(TileSize.SMALL, diaryVm.homeTiles.value.sizeOf(HomeTile.REPORTS))
    }

    @Test
    fun aLongPressStartsEditingAndDoneKeepsTheChanges() {
        saveTiles(HomeTiles.DEFAULT)
        diary()
        waitFor { compose.onAllNodesWithText("BODYWEIGHT").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("BODYWEIGHT").performTouchInput { longClick() }
        waitFor { compose.onAllNodesWithText("Customize home layout").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Customize home layout").performClick()
        waitFor { compose.onAllNodesWithText("Edit home").fetchSemanticsNodes().isNotEmpty() }
        shot("home_tiles_6_edit_mode")
        compose.onNodeWithContentDescription("Weight, Full width").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Done").performClick()
        waitFor { diaryVm.homeTiles.value.sizeOf(HomeTile.WEIGHT) == TileSize.HALF }
        waitFor { compose.onAllNodesWithText("Edit home").fetchSemanticsNodes().isEmpty() }
        shot("home_tiles_7_after_edit")
    }

    @Test
    fun theHomeScreenHasASmallDateAndTheMenuHoldsSettingsInTheSavedOrder() {
        val menu = com.bytelog.app.data.repository.FabMenuLayout.parse(
            "import,photo,settings,family,scan,water,weight,reports,search,-ask"
        )
        runBlocking { settings.saveFabMenuLayout(menu); settings.fabMenuLayout.first { it == menu } }
        var opened = ""
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> opened = "search" }, onNavigateToBarcode = { _, _, _ -> },
                    onNavigateToChat = { opened = "chat" }, onNavigateToSettings = { opened = "settings" }, onOpenRecentMeals = {})
            }
        }
        waitFor { diaryVm.fabMenuLayout.value == menu }
        waitFor { compose.onAllNodesWithText("HYDRATION").fetchSemanticsNodes().isNotEmpty() }
        // No top bar buttons (old labels): sync, the assistant and settings moved out
        listOf("Sync with Sparky", "Sparky AI Coach", "Settings").forEach { d ->
            assertTrue("$d is gone from the top", compose.onAllNodesWithContentDescription(d).fetchSemanticsNodes().isEmpty())
        }
        assertTrue(compose.onAllNodesWithText("Today").fetchSemanticsNodes().isNotEmpty())
        waitFor { compose.onAllNodesWithText("day streak", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(top("Today") < top("day streak"))
        assertTrue(top("day streak") < top("PROTEIN"))
        shot("home_compact_top")

        compose.onNodeWithContentDescription("Add food").performClick()
        waitFor { compose.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() }
        fun bounds(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("quick-actions")))
            .fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("Search").left < bounds("Picture").left)
        assertEquals(bounds("Search").top, bounds("Picture").top, 1f)
        assertTrue(bounds("Picture").top < bounds("Scan").top)
        assertTrue(bounds("Scan").left < bounds("Donkey").left)
        assertEquals(bounds("Scan").top, bounds("Donkey").top, 1f)
        assertTrue(bounds("Donkey").bottom <= bounds("Import recipe").top)
        assertTrue(bounds("Import recipe").top < bounds("Settings").top)
        shot("home_fab_menu")
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        assertEquals("settings", opened)
    }

    @Test
    fun aSmallerSizeFitsMoreOnScreen() {
        var size by mutableStateOf(com.bytelog.app.ui.theme.UiSize.COMFORTABLE)
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                com.bytelog.app.ui.theme.UiScale(size) {
                    DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> }, onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
                }
            }
        }
        // Log history arrives asynchronously. Measure the same stack of cards at both densities.
        fun bodyweightTop(): Float {
            waitFor {
                compose.onAllNodesWithText("0-day streak").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText("BODYWEIGHT").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            return top("BODYWEIGHT")
        }
        val comfortable = bodyweightTop()
        shot("size_comfortable")
        compose.runOnIdle { size = com.bytelog.app.ui.theme.UiSize.COMPACT }
        val compact = bodyweightTop()
        shot("size_compact")
        assertTrue("compact moves the cards up ($comfortable -> $compact)", compact < comfortable * 0.95f)
    }

    @Test
    fun theHomeScreenScrollsWhereverYouTouchIt() {
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> }, onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
            }
        }
        waitFor { compose.onAllNodesWithText("HYDRATION").fetchSemanticsNodes().isNotEmpty() }

        // A drag up that starts on the water card folds the header and scrolls the list
        compose.onNodeWithText("HYDRATION").performTouchInput { swipeUp(startY = centerY, endY = centerY - 900f, durationMillis = 500) }
        compose.waitForIdle()
        shot("home_scroll_from_header")
        // The meal plan and shopping cards sit between the header and the chart, so keep going until it's well in view
        val screen = compose.onRoot().fetchSemanticsNode().size.height
        repeat(3) {
            if (compose.onAllNodesWithText("Weight vs Calories").fetchSemanticsNodes().isEmpty() || top("Weight vs Calories") > screen * 0.6f) {
                compose.onRoot().performTouchInput { swipeUp(startY = centerY + 300f, endY = centerY - 500f, durationMillis = 500) }
                compose.waitForIdle()
            }
        }
        waitFor { compose.onAllNodesWithText("Weight vs Calories").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the list came up under the folded header", top("Weight vs Calories") < screen * 0.6f)

        // A drag up or down that starts on the chart moves the page instead of being taken by the chart
        val before = top("Weight vs Calories")
        compose.onNodeWithText("Weight vs Calories").performTouchInput { swipeDown(startY = centerY + 300f, endY = centerY + 700f, durationMillis = 500) }
        compose.waitForIdle()
        assertTrue("the chart let the page scroll", top("Weight vs Calories") > before + 50f)
    }
}
