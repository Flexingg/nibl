package com.bytelog.app.health

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.WaterLogEntry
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
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Writing the diary to Health Connect: each food and drink once, updated in place, never what came from there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthConnectTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val now: Instant = Instant.parse("2026-11-01T20:00:00Z")
    private val day = "2026-11-01"

    private fun food(id: String, name: String, kcal: Float, meal: String = "Lunch", time: String? = null, source: String? = null, status: String = FoodEntry.SYNC_STATUS_SYNCED) =
        FoodEntry(id = id, foodName = name, mealTypeId = meal.lowercase(), mealName = meal, quantity = 1f, unit = "serving",
            calories = kcal, protein = 10f, carbs = 20f, fat = 5f, entryDate = day, entryTime = time, syncStatus = status, source = source)

    // ----- the plan -----

    @Test fun importedDeletedOrNotYetEatenFoodIsLeftOut() {
        val entries = listOf(
            food("a", "Oatmeal", 300f, "Breakfast"),
            food("c", "Steps snack", 120f, source = "Health Connect"),          // came from Health Connect
            food("d", "Deleted", 100f, status = FoodEntry.SYNC_STATUS_PENDING_DELETE),
            food("e", "Late dinner", 700f, "Dinner", time = "23:30:00"),         // not eaten yet
            food("f", "Apple", 95f, "Snacks")
        )
        val plan = HealthConnectPlan.foodToWrite(entries, zone, now)
        assertEquals(listOf("a", "f"), plan.map { it.entry.id })
        assertEquals("nibl-nutrition-f", plan.last().clientRecordId)   // the same every time, so it's updated in place
        assertEquals(Instant.parse("2026-11-01T15:00:00Z"), plan.last().start)   // snacks: 3 pm
        assertTrue(HealthConnectPlan.isOwn(plan.last().clientRecordId))
        assertFalse(HealthConnectPlan.isOwn("sparky-nutrition-a-1"))
        assertFalse(HealthConnectPlan.isOwn(null))
    }

    @Test fun drinksFollowTheSameRules() {
        val logs = listOf(
            WaterLogEntry(id = "41", entryDate = day, waterMl = 500f, loggedAt = "2026-11-01T09:00:00Z"),
            WaterLogEntry(id = "43", entryDate = day, waterMl = 330f, loggedAt = "2026-11-01T11:00:00Z", source = "Health Connect"),
            WaterLogEntry(id = "44", entryDate = day, waterMl = 591f, loggedAt = "2026-11-01T12:00:00Z", source = "manual")
        )
        assertEquals(listOf("41", "44"), HealthConnectPlan.waterToWrite(logs, zone, now).map { it.log.id })
    }

    // ----- the sync -----

    private class FakeStore : HealthStore {
        val ours = mutableMapOf<String, Pair<String, String>>()   // clientRecordId -> (uuid, name)
        var writes = 0
        override suspend fun readNutrition(from: Instant, to: Instant) = emptyList<ExistingRecord>()
        override suspend fun readHydration(from: Instant, to: Instant) = emptyList<ExistingRecord>()
        override suspend fun writeFood(records: List<FoodRecord>, version: Long, zone: ZoneId): List<String> {
            writes++
            return records.map { r -> "uuid-${r.entry.id}".also { ours[r.clientRecordId] = it to r.entry.foodName } }
        }
        override suspend fun writeWater(records: List<WaterRecord>, version: Long, zone: ZoneId) =
            records.map { r -> "uuid-w${r.log.id}".also { ours[r.clientRecordId] = it to "water" } }
        override suspend fun deleteFood(clientRecordIds: List<String>) { clientRecordIds.forEach { ours.remove(it) } }
        override suspend fun deleteWater(clientRecordIds: List<String>) { clientRecordIds.forEach { ours.remove(it) } }
        fun foodNames() = ours.filterKeys { it.startsWith("nibl-nutrition") }.values.map { it.second }.sorted()
    }

    private lateinit var db: ByteLogDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("health_connect", Context.MODE_PRIVATE).edit().clear().commit()
        HealthConnectEcho.init(context)
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    private fun sync(store: FakeStore) = HealthConnectSync(ApplicationProvider.getApplicationContext(), store, db.foodEntryDao(), db.waterLogDao(), { zone }, { now })

    @Test fun writesTheDayOnceUpdatesInPlaceAndTakesItAllBack() = runBlocking {
        db.foodEntryDao().insertEntries(listOf(food("a", "Oatmeal", 300f, "Breakfast"), food("b", "Turkey sandwich", 450f)))
        db.waterLogDao().insertLogs(listOf(WaterLogEntry(id = "41", entryDate = day, waterMl = 500f, loggedAt = "2026-11-01T09:00:00Z")))
        val store = FakeStore()
        val hc = sync(store)

        val s = hc.syncDays(listOf(day))
        assertEquals(listOf("Oatmeal", "Turkey sandwich"), store.foodNames())
        assertEquals(3, s.written)
        assertEquals(1, store.writes)
        // What the app wrote is known, so reading Health Connect never brings it back as new food
        assertTrue(HealthConnectEcho.wrote("uuid-a"))

        // Nothing changed: nothing rewritten (Health Connect limits writes)
        hc.syncDays(listOf(day))
        assertEquals(1, store.writes)

        // Edited: updated under the same id; deleted: its record goes
        val before = store.ours.keys.toSet()
        db.foodEntryDao().insertEntry(food("a", "Oatmeal", 350f, "Breakfast"))
        hc.syncDays(listOf(day))
        assertEquals(before, store.ours.keys.toSet())
        db.foodEntryDao().deleteEntryById("b")
        hc.syncDays(listOf(day))
        assertEquals(listOf("Oatmeal"), store.foodNames())

        // Turned off: everything the app wrote is taken back
        hc.removeAll()
        assertTrue(store.ours.isEmpty())
    }
}
