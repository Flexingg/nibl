package com.bytelog.app.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.ByteLogApplication
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.quick.LogFoodItem
import com.bytelog.app.quick.QuickCommand
import com.bytelog.app.quick.QuickTasks
import com.bytelog.app.testing.NoAi
import com.bytelog.app.ui.viewmodel.FastSearchViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** A whole meal typed in search or sent from a launcher, read on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypedMealTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: ByteLogDatabase
    private val egg = FoodItem(id = "egg", name = "Egg, whole", servingSize = 50f, servingUnit = "g", calories = 72f, useCount = 4)
    private val toast = FoodItem(id = "toast", name = "Sourdough toast", servingSize = 1f, servingUnit = "slice", calories = 90f, useCount = 2)

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        db.foodDao().insertFoods(listOf(egg, toast))
    }

    @After fun tearDown() = db.close()

    @Test fun searchOffersTheWholeMeal() = runBlocking {
        val repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), scope, db.prepBatchDao())
        val vm = FastSearchViewModel(repo).apply { initContext("lunch", "Lunch", LocalDate.now().toString()) }
        val watch = scope.launch { vm.typedMeal.collect {} }
        vm.setSearchQuery("2 eggs and 2 slices of toast")
        waitFor { vm.typedMeal.value != null }
        val plan = vm.typedMeal.value!!
        assertEquals(listOf("egg", "toast"), plan.matches.map { it.food.id })
        vm.stageTyped(plan)
        val staged = vm.stagedEntries.value
        assertEquals(2, staged.size)
        assertEquals(100f, staged[0].quantity, 0.01f); assertEquals("g", staged[0].unit)
        assertEquals(144f, staged[0].calories, 0.1f)
        assertEquals(2f, staged[1].quantity, 0.01f); assertEquals("slices", staged[1].unit)
        assertEquals(180f, staged[1].calories, 0.1f)
        assertEquals("", vm.searchQuery.value)

        // A single word stays a plain search
        vm.setSearchQuery("2 eggs")
        waitFor { vm.typedMeal.value?.matches?.size == 1 }
        vm.setSearchQuery("eggs")
        waitFor { vm.typedMeal.value == null }
        watch.cancel()
    }

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS)
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(25)
        }
    }

    @Test fun launcherLogsAllAndUndoes() = runBlocking {
        val app = context as ByteLogApplication
        app.database.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES)
        app.database.foodDao().insertFoods(listOf(egg, toast))
        val date = LocalDate.now().toString()
        QuickTasks.run(app, QuickCommand.LogFoods(listOf(LogFoodItem("egg", 2.0, 100f, "g"), LogFoodItem("toast", 1.0, 1f, "slice")), "Breakfast", date))
        val logged = app.database.foodEntryDao().getEntriesForDateOnce(date)
        assertEquals(setOf("egg", "toast"), logged.map { it.foodId }.toSet())
        assertEquals(234f, logged.sumOf { it.calories.toDouble() }.toFloat(), 0.1f)
        assertEquals(setOf("breakfast"), logged.map { it.mealTypeId }.toSet())

        QuickTasks.run(app, QuickCommand.UndoEntries(logged.map { it.id }))
        assertEquals(0, app.database.foodEntryDao().getEntriesForDateOnce(date).count { it.syncStatus != com.bytelog.app.data.local.model.FoodEntry.SYNC_STATUS_PENDING_DELETE })
        Unit
    }
}
