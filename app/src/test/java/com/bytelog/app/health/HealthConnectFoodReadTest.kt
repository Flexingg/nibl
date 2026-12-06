package com.bytelog.app.health

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset

/** Keeping the diary up to date with the meals other apps log in Health Connect. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthConnectFoodReadTest {
    private lateinit var db: ByteLogDatabase
    private var records = listOf<HealthFood>()
    private val seen = MemoryImportedRecords()
    private val now = Instant.parse("2026-11-07T20:00:00Z")

    private fun rec(id: String, name: String?, at: String, kcal: Double, meal: Int = 0, pkg: String = "com.myfitnesspal.android") =
        HealthFood(id, null, pkg, name, meal, Instant.parse(at), ZoneOffset.UTC, kcal, 10.0, 20.0, 5.0, 1.0)

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        HealthConnectEcho.init(context)
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    private fun reader() = HealthConnectFoodImport(
        { from, to -> records.filter { !it.start.isBefore(from) && it.start.isBefore(to) } },
        db.foodDao(), db.foodEntryDao(), "com.bytelog.app", { ZoneOffset.UTC }, { now },
        imported = seen, appName = { HealthConnectFoodImport.KNOWN_APPS[it] }
    )

    private fun day(date: String) = runBlocking { db.foodEntryDao().getEntriesForDateOnce(date) }

    @Test fun followsWhatOtherAppsLog() = runBlocking {
        records = listOf(
            rec("a", "Turkey sandwich", "2026-11-07T12:10:00Z", 450.0, meal = 2),
            rec("b", null, "2026-11-06T08:00:00Z", 380.0, meal = 1),                 // a meal total with no name
            rec("old", "Pizza", "2026-10-20T19:00:00Z", 800.0),                       // older than a week: left for the history import
        )
        val first = reader().syncRecent(days = 7)
        assertEquals(2, first.imported)
        assertEquals(setOf("MyFitnessPal"), first.apps)
        assertEquals("Lunch", day("2026-11-07").single().mealName)
        assertEquals("Breakfast · MyFitnessPal", day("2026-11-06").single().foodName)

        // Nothing new: nothing changes
        assertEquals(0, reader().syncRecent().imported)
        assertEquals(1, day("2026-11-07").size)

        // The other app edits one meal and deletes the other
        records = listOf(rec("a", "Turkey sandwich", "2026-11-07T12:10:00Z", 520.0, meal = 2))
        val second = reader().syncRecent()
        assertEquals(1, second.updated)
        assertEquals(1, second.removed)
        assertEquals(520f, day("2026-11-07").single().calories, 0.01f)
        assertEquals(0, day("2026-11-06").size)

        // Deleted here: it stays deleted
        db.foodEntryDao().deleteEntriesByIds(day("2026-11-07").map { it.id })
        assertEquals(0, reader().syncRecent().imported)
        assertEquals(0, day("2026-11-07").size)
        Unit
    }

    @Test fun leavesEntriesItDidNotBringInAndOnesEditedHere() = runBlocking {
        // An entry from another device (synced through the account), and one brought in here and then resized
        db.foodEntryDao().insertEntries(listOf(
            FoodEntry(id = "hc-x", foodName = "Soup", mealTypeId = "dinner", mealName = "Dinner", quantity = 1f, unit = "serving",
                calories = 200f, protein = 1f, carbs = 1f, fat = 1f, entryDate = "2026-11-07", source = "Health Connect", sourceId = "x"),
        ))
        records = listOf(rec("y", "Rice", "2026-11-07T18:00:00Z", 200.0))
        reader().syncRecent()
        val rice = day("2026-11-07").single { it.sourceId == "y" }
        db.foodEntryDao().updateEntry(rice.copy(quantity = 2f, calories = 400f))
        records = listOf(rec("y", "Rice", "2026-11-07T18:00:00Z", 250.0))
        val r = reader().syncRecent()
        assertEquals(0, r.updated)
        assertEquals(0, r.removed)
        assertEquals(setOf("x", "y"), day("2026-11-07").map { it.sourceId }.toSet())
        assertEquals(400f, day("2026-11-07").single { it.sourceId == "y" }.calories, 0.01f)
        Unit
    }
}
