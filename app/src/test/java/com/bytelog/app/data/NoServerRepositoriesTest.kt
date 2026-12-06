package com.bytelog.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.WaterLogEntry
import com.bytelog.app.data.local.model.WeightEntry
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyNutrients
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Google Play build has no server (Remotes.none): every change is final once it is in Room, foods and meals are
 * made on the phone, and nothing is left waiting to sync.
 */
// Same sandbox settings as the other Robolectric tests (one native sandbox per JVM).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class NoServerRepositoriesTest {
    private val date = "2026-11-02"
    private lateinit var db: ByteLogDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var settings: SettingsRepository
    private lateinit var foods: FoodRepository
    private val remotes = Remotes.none()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        settings = SettingsRepository(context)
        foods = FoodRepository(
            db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), remotes.diary, remotes.search, remotes.settings,
            settings, scope, db.prepBatchDao()
        )
    }

    @After
    fun tearDown() {
        // Background commits must finish before the database closes, or they fail in the next test
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        db.close()
    }

    private suspend fun waitFor(what: String, check: suspend () -> Boolean) {
        withTimeout(5_000) { while (!check()) delay(20) }
        assertTrue(what, check())
    }

    private fun entry(name: String, kcal: Float, meal: String = "Breakfast", day: String = date) = FoodEntry(
        id = java.util.UUID.randomUUID().toString(), foodName = name, mealTypeId = meal.lowercase(), mealName = meal,
        quantity = 1f, unit = "serving", calories = kcal, protein = 1f, carbs = 2f, fat = 3f, entryDate = day
    )

    @Test
    fun loggedEditedAndDeletedEntriesAreDoneOnThePhone() = runBlocking {
        assertTrue(foods.isLocalOnly)
        val oats = entry("Oats", 150f)
        foods.commitMultiAdd(listOf(oats, entry("Coffee", 5f)))
        waitFor("nothing is left pending") { foods.countPendingSync() == 0 }
        val stored = db.foodEntryDao().getEntryById(oats.id)!!
        assertEquals(FoodEntry.SYNC_STATUS_SYNCED, stored.syncStatus)

        foods.updateEntry(stored.copy(quantity = 2f, calories = 300f))
        waitFor("the edit is final") { foods.countPendingSync() == 0 }
        assertEquals(300f, db.foodEntryDao().getEntryById(oats.id)!!.calories)

        foods.deleteEntry(db.foodEntryDao().getEntryById(oats.id)!!)
        waitFor("the deleted entry is gone") { db.foodEntryDao().getEntryById(oats.id) == null }
        assertEquals(listOf("Coffee"), db.foodEntryDao().getEntriesForDateOnce(date).map { it.foodName })

        // A day "sync" works without a server and keeps the phone's diary
        assertTrue(foods.syncDateWithServer(date).isSuccess)
        assertEquals(1, db.foodEntryDao().getEntriesForDateOnce(date).size)
    }

    @Test
    fun foodsAreMadeAndEditedOnThePhone() = runBlocking {
        val made = foods.createCustomFood(name = "Granola", calories = 200f, protein = 5f, carbs = 30f, fat = 7f).getOrThrow()
        assertNotNull(db.foodDao().getFoodById(made.id))
        assertEquals(listOf("Granola"), foods.myFoods().getOrThrow().map { it.name })

        val editable = foods.loadFoodForEditing(made.id).getOrThrow()
        assertTrue("your own food is edited in place", editable.owned)
        val saved = foods.saveFoodEdit(editable, "Granola, honey", null, null, SparkyNutrients(calories = 220f), updatePastEntries = false).getOrThrow()
        assertEquals(made.id, saved.id)
        assertEquals(220f, db.foodDao().getFoodById(made.id)!!.calories)

        // A product kept from search becomes the user's copy, and its entries follow it
        val product = made.copy(id = "off_123", name = "Bar", calories = 100f)
        db.foodDao().insertFood(product)
        db.foodEntryDao().insertEntry(entry("Bar", 100f).copy(foodId = "off_123", syncStatus = FoodEntry.SYNC_STATUS_SYNCED))
        val copy = foods.saveFoodEdit(foods.loadFoodForEditing("off_123").getOrThrow(), "Bar", null, null, SparkyNutrients(calories = 90f), true).getOrThrow()
        assertTrue(copy.id != "off_123")
        assertNull(db.foodDao().getFoodById("off_123"))
        assertEquals(copy.id, db.foodEntryDao().getEntriesForDateOnce(date).single().foodId)
        assertEquals(90f, db.foodEntryDao().getEntriesForDateOnce(date).single().calories)

        assertTrue(foods.deleteFood(made.id, hideOnly = false).isSuccess)
        assertNull(db.foodDao().getFoodById(made.id))
    }

    @Test
    fun copyingYesterdayHappensOnThePhone() = runBlocking {
        val yesterday = java.time.LocalDate.parse(date).minusDays(1).toString()
        foods.commitMultiAdd(listOf(entry("Eggs", 150f, day = yesterday), entry("Soup", 300f, meal = "Lunch", day = yesterday)))
        waitFor("yesterday is logged") { foods.countPendingSync() == 0 }
        assertTrue(foods.copyMealFromYesterday("Breakfast", date).getOrThrow())
        waitFor("breakfast is copied") { db.foodEntryDao().getEntriesForDateOnce(date).map { it.foodName } == listOf("Eggs") }
        assertTrue(foods.copyAllFromYesterday(date).getOrThrow())
        waitFor("the whole day is copied") { db.foodEntryDao().getEntriesForDateOnce(date).size == 3 }
    }

    @Test
    fun waterAndWeightNeedNoServer() = runBlocking {
        val water = WaterRepository(db.waterLogDao(), remotes.water, settings, scope)
        water.quickAddWaterOz(date, 20f)
        waitFor("the drink is logged and final") {
            db.waterLogDao().getLogsForDate(date).first().singleOrNull()?.syncStatus == WaterLogEntry.SYNC_STATUS_SYNCED
        }
        assertEquals(20f, water.syncWaterForDate(date).getOrThrow(), 0.01f)
        water.undoLastDrink(date)
        waitFor("the drink is removed") { db.waterLogDao().getLogsForDate(date).first().isEmpty() }

        val weight = WeightRepository(db.weightDao(), remotes.weight, settings, scope)
        weight.logWeight(date, 180f, "lbs")
        waitFor("the weigh-in is final") { db.weightDao().getAllWeightsList().singleOrNull()?.syncStatus == WeightEntry.SYNC_STATUS_SYNCED }
        assertEquals(0, weight.countPending())
        assertTrue(weight.syncWeightHistory().isSuccess)
    }

    @Test
    fun mealsAreMadeFromAndLoggedToTheDiaryOnThePhone() = runBlocking {
        val templates = MealTemplateRepository(db.mealTemplateDao(), remotes.meals, scope, object : MealTemplateRepository.LocalMealDiary {
            override suspend fun mealEntries(date: String, mealName: String) =
                db.foodEntryDao().getEntriesForDateOnce(date).filter { it.mealName == mealName }
            override suspend fun logFoods(foods: List<TemplateIngredient>, scale: Float, date: String, mealTypeId: String?, mealName: String) =
                this@NoServerRepositoriesTest.foods.commitMultiAdd(foods.map {
                    entry(it.foodName, it.calories * scale, meal = mealName, day = date).copy(quantity = it.quantity * scale)
                })
        })
        foods.commitMultiAdd(listOf(entry("Toast", 100f), entry("Jam", 50f)))
        waitFor("breakfast is logged") { foods.countPendingSync() == 0 }
        val id = templates.createTemplateFromDiary(date, "breakfast", "Breakfast").getOrThrow()
        val t = templates.templates.first().single { it.id == id }
        assertEquals(150f, t.calories)
        assertEquals(150f, com.bytelog.app.recipes.TemplateNutrition.totals(t.foodsJson)!!.calories, 0.01f)

        val tomorrow = java.time.LocalDate.parse(date).plusDays(1).toString()
        assertTrue(templates.logTemplateToDiary(id, "Lunch", "lunch", tomorrow, quantity = 2f).getOrThrow())
        waitFor("both foods, doubled") { db.foodEntryDao().getEntriesForDateOnce(tomorrow).sumOf { it.calories.toDouble() } == 300.0 }

        assertTrue(templates.deleteTemplate(id).getOrThrow())
        assertTrue(templates.templates.first().none { it.id == id })
    }
}
