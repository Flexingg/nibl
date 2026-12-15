package com.bytelog.app.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.caffeine.LocalCaffeine
import com.bytelog.app.data.local.db.ByteLogDatabase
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
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
/** Logging caffeine, then opening the home screen and the caffeine page; and the crash report screen. */
class CaffeineLoggingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /**
     * Runs [block] in a time zone where it's [hour] o'clock now, so the diary looks the same whenever the tests run.
     * The diary reads the clock itself (which meals fold, which cards show); in America/Chicago these tests failed
     * every evening.
     */
    private fun <T> atLocalHour(hour: Int = 13, block: () -> T): T {
        val zone = java.util.TimeZone.getDefault()
        val utcHour = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).hour
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(java.time.ZoneOffset.ofHours(hour - utcHour)))
        try { return block() } finally { java.util.TimeZone.setDefault(zone) }
    }

    @Test fun homeOpensWithCaffeineLogged() = atLocalHour { runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsRepository(context)
        val repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        val remote = LocalCaffeine(db.foodEntryDao(), db.userPrefDao())
        val caffeine = com.bytelog.app.data.caffeine.CaffeineRepository(context, remote)
        settings.saveHomeTiles(com.bytelog.app.data.repository.HomeTiles.DEFAULT)
        caffeine.logCaffeine("Drip Coffee", 95f, "08:15", LocalDate.now().toString()).getOrThrow()
        caffeine.logCaffeine("Pre-Workout", 400f, java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), LocalDate.now().toString(), "breakfast").getOrThrow()
        val templates = MealTemplateRepository(db.mealTemplateDao(), scope, db.foodEntryDao(), repo)
        val recipes = RecipeRepository(db.recipeDetailsDao(), db.ingredientAliasDao(), db.foodDao(), repo, templates, NoAi, NoFoodSearch)
        val recipesVm = RecipesViewModel(recipes, MealPrepRepository(db.prepBatchDao(), repo, scope), templates, repo)
        val diaryVm = DiaryViewModel(repo, WaterRepository(db.waterLogDao(), settings, scope), settings,
            WeightRepository(db.weightDao(), settings, scope), templates, null)
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> },
                    onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {}, caffeineRepository = caffeine)
            }
        }
        val end = System.currentTimeMillis() + 20_000
        while (compose.onAllNodesWithText("Snacks", substring = true).fetchSemanticsNodes().isEmpty()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); check(System.currentTimeMillis() < end) { "Snacks never shown" }; Thread.sleep(25)
        }
        compose.waitForIdle()
        // Snacks auto-folds 3h after its 15:00 defaultHour; expand it if folded
        if (compose.onAllNodesWithText("Drip Coffee", substring = true).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodesWithText("Snacks", substring = true)[0].performClick()
            while (compose.onAllNodesWithText("Drip Coffee", substring = true).fetchSemanticsNodes().isEmpty()) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper(); check(System.currentTimeMillis() < end) { "Drip Coffee never shown" }; Thread.sleep(25)
            }
        }
        compose.waitForIdle()
        repeat(40) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25) }
        compose.waitForIdle()
        val status = caffeine.status.value!!
        org.junit.Assert.assertEquals(2, status.doses.size)
        org.junit.Assert.assertTrue(status.activeMgNow.isFinite() && status.activeMgNow > 0f)
    } }

    @Test fun caffeineScreenLogsAPreset() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        val caffeine = com.bytelog.app.data.caffeine.CaffeineRepository(context, LocalCaffeine(db.foodEntryDao(), db.userPrefDao()))
        val vm = com.bytelog.app.ui.caffeine.CaffeineViewModel(caffeine)
        compose.setContent { ByteLogTheme(darkTheme = true) { com.bytelog.app.ui.caffeine.CaffeineScreen(vm, onBack = {}) } }
        compose.waitForIdle()
        compose.onAllNodesWithText("Espresso", substring = true).get(0).let { it.performScrollTo(); it.performClick() }
        repeat(80) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25) }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(63f, db.foodEntryDao().getEntriesForDateOnce(LocalDate.now().toString()).single().caffeineMg)
    }

    /** The crash on the phone: a caffeine entry named Snacks but carrying Breakfast's meal id, next to a breakfast. */
    @Test fun anEntryWhoseMealIdAndNameDisagreeDoesNotRepeatAMeal() = atLocalHour { runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsRepository(context)
        val repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        val today = LocalDate.now().toString()
        fun entry(id: String, name: String, mealId: String, meal: String, kcal: Float) = com.bytelog.app.data.local.model.FoodEntry(
            id = id, foodName = name, mealTypeId = mealId, mealName = meal, quantity = 1f, unit = "serving",
            calories = kcal, protein = 0f, carbs = 0f, fat = 0f, entryDate = today, syncStatus = com.bytelog.app.data.local.model.FoodEntry.SYNC_STATUS_SYNCED
        )
        db.foodEntryDao().insertEntry(entry("e1", "Oatmeal", "breakfast", "Breakfast", 300f))
        db.foodEntryDao().insertEntry(entry("e2", "Drip Coffee", "breakfast", "Snacks", 0f).copy(caffeineMg = 95f))
        val templates = MealTemplateRepository(db.mealTemplateDao(), scope, db.foodEntryDao(), repo)
        val recipes = RecipeRepository(db.recipeDetailsDao(), db.ingredientAliasDao(), db.foodDao(), repo, templates, NoAi, NoFoodSearch)
        val recipesVm = RecipesViewModel(recipes, MealPrepRepository(db.prepBatchDao(), repo, scope), templates, repo)
        val diaryVm = DiaryViewModel(repo, WaterRepository(db.waterLogDao(), settings, scope), settings,
            WeightRepository(db.weightDao(), settings, scope), templates, null)
        settings.saveHomeTiles(com.bytelog.app.data.repository.HomeTiles.DEFAULT)
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                DiaryScreen(diaryVm, recipesVm, onOpenRecipe = {}, onImportRecipe = {}, onNavigateToSearch = { _, _, _ -> }, onNavigateToBarcode = { _, _, _ -> },
                    onNavigateToChat = {}, onNavigateToSettings = {}, onOpenRecentMeals = {})
            }
        }
        val end = System.currentTimeMillis() + 20_000
        while (compose.onAllNodesWithText("Snacks", substring = true).fetchSemanticsNodes().isEmpty()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); check(System.currentTimeMillis() < end) { "Snacks never shown" }; Thread.sleep(25)
        }
        compose.waitForIdle()

        // A quick log now stores the meal's own name with its id
        LocalCaffeine(db.foodEntryDao(), db.userPrefDao(), db.mealTypeDao()).logCaffeineQuickEntry(today, "07:30", "Espresso", 63f, "breakfast").getOrThrow()
        val espresso = db.foodEntryDao().getEntriesForDateOnce(today).single { it.foodName == "Espresso" }
        org.junit.Assert.assertEquals("breakfast" to "Breakfast", espresso.mealTypeId to espresso.mealName)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    } }

    @Test fun statusNeverHoldsNaN() {
        val s = com.bytelog.app.data.caffeine.CaffeineMath.buildLocalStatus(
            "2026-12-06", listOf(com.bytelog.app.data.caffeine.CaffeineDose("2026-12-06T08:00:00", Float.NaN, "Bad"),
                com.bytelog.app.data.caffeine.CaffeineDose("2026-12-06T09:00:00", 95f, "Coffee")),
            halfLifeHours = Float.NaN, targetBedtime = "22:30", nowEpochMs = java.time.Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()
        )
        org.junit.Assert.assertEquals(1, s.doses.size)
        listOf(s.activeMgNow, s.atBedtimeMg, s.totalTodayMg, s.halfLifeHours, s.bedtimeHeadroomMg).forEach { org.junit.Assert.assertTrue(it.isFinite()) }
    }

    @Test fun crashReportShowsAndContinues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = com.bytelog.app.util.CrashLog.report(Thread.currentThread(), IllegalStateException("boom"))
        var continued = false
        compose.setContent { ByteLogTheme(darkTheme = true) { com.bytelog.app.ui.screens.CrashReportScreen(report) { continued = true } } }
        org.junit.Assert.assertTrue(compose.onAllNodesWithText("IllegalStateException: boom", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("Continue", substring = true)).performClick(); compose.waitForIdle()
        org.junit.Assert.assertTrue(continued)
        java.io.File(context.filesDir, "last_crash.txt").writeText(report)
        org.junit.Assert.assertEquals(report, com.bytelog.app.util.CrashLog.pending(context))
        com.bytelog.app.util.CrashLog.clear(context)
        org.junit.Assert.assertNull(com.bytelog.app.util.CrashLog.pending(context))
    }
}
