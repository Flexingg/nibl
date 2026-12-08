package com.bytelog.app.health

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset

/** Importing the food history in Health Connect into the diary and My Foods. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthConnectFoodImportTest {
    private val own = "com.bytelog.app"
    private lateinit var db: ByteLogDatabase

    private fun rec(id: String, name: String?, at: String, kcal: Double?, meal: Int = 0, pkg: String = "com.other.app", client: String? = null, protein: Double? = 10.0) =
        HealthFood(id, client, pkg, name, meal, Instant.parse(at), ZoneOffset.UTC, kcal, protein, 20.0, 5.0, 2.0)

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("health_connect", Context.MODE_PRIVATE).edit().clear().commit()
        HealthConnectEcho.init(context)
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    private fun importer(records: List<HealthFood>) = HealthConnectFoodImport(
        { _, _ -> records }, db.foodDao(), db.foodEntryDao(), own, { ZoneOffset.UTC }, { Instant.parse("2026-11-01T20:00:00Z") }
    )

    @Test fun foodFromOtherAppsBecomesDiaryEntriesAndFoods() = runBlocking {
        HealthConnectEcho.remember(listOf("hc-echo"))
        db.foodDao().insertFood(FoodItem("mine-oats", "Oatmeal", calories = 150f))
        db.foodEntryDao().insertEntry(
            FoodEntry(id = "e1", foodName = "Banana", mealTypeId = "snacks", mealName = "Snacks", quantity = 1f, unit = "serving",
                calories = 105f, protein = 1f, carbs = 27f, fat = 0f, entryDate = "2024-03-02", syncStatus = FoodEntry.SYNC_STATUS_SYNCED)
        )
        val records = listOf(
            rec("hc1", "Greek Yogurt", "2024-03-01T07:30:00Z", 150.0, meal = 1),
            rec("hc2", "Greek Yogurt", "2024-03-05T08:00:00Z", 160.0, meal = 1),           // the same food, later: its newest nutrition
            rec("hc3", "Oatmeal", "2024-03-02T12:30:00Z", 300.0),                        // a food already in the library
            rec("hc4", "Banana", "2024-03-02T15:00:00Z", 105.0),                         // already in the diary that day
            rec("hc5", null, "2024-03-03T19:00:00Z", 640.0),                             // no name: an entry, no food
            rec("hc6", "Mine", "2024-03-03T19:00:00Z", 100.0, client = "nibl-nutrition-x"), // written by this app
            rec("hc7", "Mine too", "2024-03-03T19:00:00Z", 100.0, pkg = own),
            rec("hc-echo", "Echo", "2024-03-03T19:00:00Z", 100.0),
            rec("hc8", null, "2024-03-03T19:00:00Z", null)                               // nothing to log
        )
        val r = importer(records).run()
        assertEquals(9, r.read)
        assertEquals(4, r.imported)
        assertEquals(1, r.foodsCreated)
        assertEquals(5, r.skipped)

        val yogurt = db.foodDao().getFoodsNamed("greek yogurt").single()
        assertEquals(160f, yogurt.calories)
        assertEquals("serving", yogurt.servingUnit)
        val mar1 = db.foodEntryDao().getEntriesForDateOnce("2024-03-01").single()
        assertEquals("Breakfast", mar1.mealName)
        assertEquals(yogurt.id, mar1.foodId)
        assertEquals("Health Connect", mar1.source)
        assertEquals("hc1", mar1.sourceId)
        assertEquals("07:30:00", mar1.entryTime)
        // Never written back to Health Connect
        assertTrue(HealthConnectPlan.foodToWrite(listOf(mar1), ZoneOffset.UTC, Instant.parse("2026-11-01T20:00:00Z")).isEmpty())

        // The library food is linked and left as it was; the meal comes from the time eaten
        val lunch = db.foodEntryDao().getEntriesForDateOnce("2024-03-02").first { it.foodName == "Oatmeal" }
        assertEquals("mine-oats", lunch.foodId)
        assertEquals("Lunch", lunch.mealName)
        assertEquals(150f, db.foodDao().getFoodById("mine-oats")!!.calories)
        assertEquals(1, db.foodEntryDao().getEntriesForDateOnce("2024-03-02").count { it.foodName == "Banana" })

        val unnamed = db.foodEntryDao().getEntriesForDateOnce("2024-03-03").single()
        assertEquals("Dinner · Health Connect", unnamed.foodName)
        assertNull(unnamed.foodId)

        // Running it again adds nothing
        val again = importer(records).run()
        assertEquals(0, again.imported)
        assertEquals(0, again.foodsCreated)
    }

    @Test fun waterFromOtherAppsAndSiblingSaltIsImportedAndNeverEchoed() = runBlocking {
        val waterRecords = listOf(
            HealthWater("w1", null, "com.sec.android.app.shealth", 500.0, Instant.parse("2024-03-01T08:00:00Z"), ZoneOffset.UTC),
            HealthWater("w2", "nibl-water-old", "com.cor925.salt", 350.0, Instant.parse("2024-03-01T14:00:00Z"), ZoneOffset.UTC),
            HealthWater("w3", "nibl-water-mine", own, 250.0, Instant.parse("2024-03-01T15:00:00Z"), ZoneOffset.UTC),
        )
        val imp = HealthConnectFoodImport(
            source = HealthFoodSource { _, _ -> emptyList() },
            foodDao = db.foodDao(),
            entryDao = db.foodEntryDao(),
            ownPackage = own,
            zone = { ZoneOffset.UTC },
            clock = { Instant.parse("2026-11-01T12:00:00Z") },
            appName = { HealthConnectFoodImport.KNOWN_APPS[it] },
            waterSource = HealthWaterSource { _, _ -> waterRecords },
            waterLogDao = db.waterLogDao(),
        )
        val res = imp.run()
        assertEquals(3, res.waterRead)
        assertEquals(2, res.waterImported)

        val logs = db.waterLogDao().getLogsForDateOnce("2024-03-01")
        assertEquals(2, logs.size)
        assertEquals(850f, logs.sumOf { it.waterMl.toDouble() }.toFloat(), 0.1f)
        assertTrue(logs.all { it.source == HealthConnectFoodImport.SOURCE })
        // Imported water is never written back to Health Connect
        assertTrue(HealthConnectPlan.waterToWrite(logs, ZoneOffset.UTC, Instant.parse("2026-11-01T20:00:00Z")).isEmpty())

        // Running again is idempotent
        val again = imp.run()
        assertEquals(0, again.waterImported)
    }
}
