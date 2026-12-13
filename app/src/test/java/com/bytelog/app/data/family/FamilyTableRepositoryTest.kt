package com.bytelog.app.data.family

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.testing.NoAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A dish's life in the kitchen: 12 hours on the Family Table, then 10 days in the fridge or until marked gone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyTableRepositoryTest {
    private lateinit var db: ByteLogDatabase
    private lateinit var foods: FoodRepository
    private lateinit var table: FamilyTableRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val start = 1_800_000_000_000L
    private var now = start
    private val hour = 3_600_000L
    private val day = 24 * hour

    private val lasagna = MealTemplate("t-lasagna", "Lasagna", totalServings = 8f, calories = 4800f, protein = 320f, carbs = 400f, fat = 200f)

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("salt_family_table", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        foods = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), scope, db.prepBatchDao())
        table = FamilyTableRepository(context, null, foods, null, clock = { now })
    }

    @After fun tearDown() { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel(); db.close() }

    @Test fun tableThenFridgeThenGone() = runBlocking {
        val dish = table.postRecipe(lasagna).getOrThrow()
        assertEquals(600f, dish.caloriesPerServing, 0.01f)
        assertEquals(listOf(dish.id), table.onTable().map { it.id })
        assertTrue(table.inFridge().isEmpty())
        assertEquals("12h left on the table", dish.whereLabel(now))

        // 12 hours later the leftovers are in the fridge, for 10 days
        now = start + 12 * hour + 1
        assertTrue(table.onTable().isEmpty())
        assertEquals(listOf(dish.id), table.inFridge().map { it.id })
        assertEquals("In the fridge · 10 days left", dish.whereLabel(now))

        now = start + 12 * hour + 9 * day + 1
        assertEquals("In the fridge · 1 day left", dish.whereLabel(now))
        assertTrue(dish.inFridge(now))

        // 10 days in the fridge, then they're gone (and not loaded again)
        now = start + 12 * hour + 10 * day + 1
        assertFalse(dish.isActive(now))
        table.refresh()
        assertTrue(table.dishes.value.isEmpty())
    }

    @Test fun markedGoneLeavesTheFridgeAndUndoBringsItBack() = runBlocking {
        val dish = table.postRecipe(lasagna).getOrThrow()
        now = start + 2 * day
        assertEquals(1, table.inFridge().size)

        table.removeDish(dish)
        assertTrue(table.inFridge().isEmpty())
        // Gone stays gone after a refresh (someone else's dish can't be deleted, only hidden)
        table.refresh()
        assertTrue(table.dishes.value.isEmpty())

        table.restoreDish(dish)
        assertEquals(listOf(dish.id), table.inFridge().map { it.id })
    }

    @Test fun loggingFromTheFridgeAddsAServingToTheChosenMeal() = runBlocking {
        val dish = table.postRecipe(lasagna).getOrThrow()
        val today = java.time.LocalDate.now().toString()
        val onTable = table.logFromTable(dish, 1f, "Lunch", today, mealTypeId = "lunch")
        assertEquals("Family Table · You", onTable.brandName)

        now = start + 3 * day
        val fromFridge = table.logFromTable(dish, 1.5f, "Dinner", today, mealTypeId = "dinner")
        assertEquals("Fridge · You", fromFridge.brandName)
        assertEquals("dinner", fromFridge.mealTypeId)
        assertEquals(900f, fromFridge.calories, 0.01f)
        assertEquals(60f, fromFridge.protein, 0.01f)

        val logged = db.foodEntryDao().getEntriesForDate(today).first()
        assertEquals(2, logged.size)
        // Logging doesn't empty the fridge: it stays until it's marked gone or its 10 days are up
        assertEquals(1, table.inFridge().size)
    }

    @Test fun oldSavedDishesGetTheirFridgeDays() {
        // Dishes saved before the fridge existed have no fridgeUntilMs: it follows from when they left the table
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(FamilyTableDish.serializer(), """{"id":"x","name":"Chili","postedAtMs":$start,"expiresAtMs":${start + 12 * hour}}""")
        assertEquals(start + 12 * hour + 10 * day, old.fridgeUntilMs)
        assertTrue(old.inFridge(start + 13 * hour))
    }

    private fun logged(name: String, kcal: Float, p: Float, c: Float, f: Float) = com.bytelog.app.data.local.model.FoodEntry(
        id = "e-$name", foodId = "f-$name", foodName = name, mealTypeId = "dinner", mealName = "Dinner",
        quantity = 1.5f, unit = "cup", calories = kcal, protein = p, carbs = c, fat = f, entryDate = "2027-01-15"
    )

    @Test fun aLoggedFoodGoesOnTheTableAsAServingOfWhatYouHad() = runBlocking {
        val chili = logged("Chili", 450f, 30f, 40f, 15f)
        val dish = table.postEntries(listOf(chili)).getOrThrow()
        assertEquals("Chili", dish.name)
        assertEquals(450f, dish.caloriesPerServing, 0.01f)
        assertEquals(30f, dish.proteinPerServing, 0.01f)
        assertEquals(null, dish.recipeId)  // not a recipe: the kitchen mustn't try to open it as one
        assertEquals(listOf(dish.id), table.onTable().map { it.id })

        // Someone logs a plate of it from the table
        val plate = table.logFromTable(dish, 1f, "Dinner", "2027-01-15", mealTypeId = "dinner")
        assertEquals(450f, plate.calories, 0.01f)
        assertEquals("Chili", plate.foodName)

        // Undo takes it off again
        table.removeDish(dish)
        assertTrue(table.onTable().isEmpty())
    }

    @Test fun severalLoggedFoodsGoOnAsOnePlate() = runBlocking {
        val dish = table.postEntries(listOf(
            logged("Chili", 450f, 30f, 40f, 15f), logged("Cornbread", 200f, 4f, 30f, 7f), logged("Salad", 50f, 2f, 8f, 1f)
        )).getOrThrow()
        assertEquals("Chili, Cornbread & Salad", dish.name)
        assertEquals(700f, dish.caloriesPerServing, 0.01f)
        assertEquals(36f, dish.proteinPerServing, 0.01f)
        assertEquals(1, table.onTable().size)
    }

    @Test fun plateNames() {
        assertEquals("Family Meal", FamilyTableRepository.plateName(emptyList()))
        assertEquals("Chili", FamilyTableRepository.plateName(listOf(" Chili ", "Chili")))
        assertEquals("Chili & Rice", FamilyTableRepository.plateName(listOf("Chili", "Rice")))
        assertEquals("A, B, C +2 more", FamilyTableRepository.plateName(listOf("A", "B", "C", "D", "E")))
    }

    @Test fun nothingSelectedPutsNothingOnTheTable() = runBlocking {
        assertTrue(table.postEntries(emptyList()).isFailure)
        assertTrue(table.onTable().isEmpty())
    }
}
