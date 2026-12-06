package com.bytelog.app.cloud.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.WaterLogEntry
import com.bytelog.app.data.local.model.WeightEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * The Firestore mirror with a fake store: triggers record what the app changes, the engine pushes it in the cloud's
 * shape and applies the cloud's changes without echoing them back; last write wins per document.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SyncEngineTest {
    private val uid = "u1"
    private lateinit var db: ByteLogDatabase
    private lateinit var store: DocStore
    private lateinit var remote: FakeRemoteStore
    private lateinit var engine: SyncEngine

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        SyncSchema.createTriggers(db.openHelper.writableDatabase)
        store = DocStore(db)
        remote = FakeRemoteStore()
        engine = SyncEngine(store, remote)
    }

    @After
    fun tearDown() = db.close()

    private fun entry(id: String, name: String, kcal: Float, status: String = FoodEntry.SYNC_STATUS_SYNCED) = FoodEntry(
        id = id, foodName = name, mealTypeId = "breakfast", mealName = "Breakfast", quantity = 1f, unit = "serving",
        calories = kcal, protein = 1f, carbs = 2f, fat = 3f, entryDate = "2026-11-02", syncStatus = status
    )

    private fun food(id: String, name: String) = FoodItem(id = id, name = name, calories = 100f, isFavorite = true)

    private val later get() = System.currentTimeMillis() + 60_000

    @Test
    fun localChangesArePushedInTheCloudShape() = runBlocking {
        db.foodDao().insertFood(food("f1", "Oats"))
        db.foodEntryDao().insertEntry(entry("e1", "Oats", 150f).copy(foodId = "f1"))
        db.weightDao().insertOrUpdate(WeightEntry(entryDate = "2026-11-02", weight = 80f, unit = "kg"))
        assertEquals(3, engine.pendingCount())

        engine.sync(uid)

        assertEquals(0, engine.pendingCount())
        val e = remote.doc("entries", "e1")!!
        assertEquals("Oats", e.fields["foodName"])
        assertEquals("f1", e.fields["foodId"])
        assertFalse("local-only columns stay on the phone", e.fields.containsKey("syncStatus"))
        assertFalse("the id is the document id", e.fields.containsKey("id"))
        assertFalse(e.deleted)
        assertNotNull(e.created)
        assertEquals(true, remote.doc("foods", "f1")!!.fields["isFavorite"])
        assertNotNull("weight is keyed by day", remote.doc("weight", "2026-11-02"))
    }

    @Test
    fun cloudChangesAreAppliedWithoutEchoingBack() = runBlocking {
        engine.sync(uid) // first sync done, nothing anywhere
        remote.put("entries", "e9", mapOf("foodName" to "Soup", "mealTypeId" to "lunch", "mealName" to "Lunch", "quantity" to 1L,
            "unit" to "bowl", "calories" to 250.0, "protein" to 10L, "carbs" to 30L, "fat" to 8L, "entryDate" to "2026-11-02", "createdAt" to 5L), later)
        remote.put("water", "w1", mapOf("entryDate" to "2026-11-02", "waterMl" to 500.0, "loggedAt" to "2026-11-02T08:00:00Z"), later)
        val writesBefore = remote.writes

        engine.sync(uid)

        val soup = db.foodEntryDao().getEntryById("e9")!!
        assertEquals(250f, soup.calories)
        assertEquals("an entry from the cloud is final", FoodEntry.SYNC_STATUS_SYNCED, soup.syncStatus)
        val water = db.waterLogDao().getLatestLogForDate("2026-11-02")!!
        assertEquals(500f, water.waterMl)
        assertEquals(WaterLogEntry.SYNC_STATUS_SYNCED, water.syncStatus)
        assertEquals("applied changes are not recorded", 0, engine.pendingCount())
        assertEquals(writesBefore, remote.writes)
    }

    @Test
    fun deletesTravelAsTombstonesBothWays() = runBlocking {
        db.foodEntryDao().insertEntry(entry("e1", "Oats", 150f))
        db.foodEntryDao().insertEntry(entry("e2", "Tea", 2f))
        engine.sync(uid)

        db.foodEntryDao().deleteEntryById("e1")
        engine.push()
        assertTrue(remote.doc("entries", "e1")!!.deleted)

        remote.put("entries", "e2", emptyMap(), later, deleted = true)
        engine.sync(uid)
        assertNull(db.foodEntryDao().getEntryById("e2"))
        assertEquals(0, engine.pendingCount())
    }

    @Test
    fun lastWriteWinsPerDocument() = runBlocking {
        db.foodEntryDao().insertEntry(entry("e1", "Oats", 150f))
        db.foodEntryDao().insertEntry(entry("e2", "Tea", 2f))
        engine.sync(uid)

        // e1: edited here after the cloud's (older) change -> the phone wins and overwrites the cloud
        remote.put("entries", "e1", remote.doc("entries", "e1")!!.fields + ("calories" to 999.0), System.currentTimeMillis() - 60_000)
        db.foodEntryDao().updateEntry(db.foodEntryDao().getEntryById("e1")!!.copy(calories = 160f))
        // e2: edited here, then later on another device -> the cloud wins
        db.foodEntryDao().updateEntry(db.foodEntryDao().getEntryById("e2")!!.copy(calories = 3f))
        remote.put("entries", "e2", remote.doc("entries", "e2")!!.fields + ("calories" to 5.0), later)

        engine.sync(uid)

        assertEquals(160f, db.foodEntryDao().getEntryById("e1")!!.calories)
        assertEquals(160.0, (remote.doc("entries", "e1")!!.fields["calories"] as Number).toDouble(), 0.01)
        assertEquals(5f, db.foodEntryDao().getEntryById("e2")!!.calories)
        assertEquals(0, engine.pendingCount())
    }

    @Test
    fun firstSignInMergesAndNeverWipes() = runBlocking {
        // On the phone before signing in
        db.foodDao().insertFood(food("local", "Phone food"))
        // In the account from another device
        remote.put("foods", "cloud", mapOf("name" to "Cloud food", "servingSize" to 100L, "servingUnit" to "g", "calories" to 50L,
            "protein" to 1L, "carbs" to 1L, "fat" to 1L, "isFavorite" to false, "useCount" to 0L, "lastUsedAt" to 0L), System.currentTimeMillis() - 1000)

        engine.sync(uid)

        assertNotNull(db.foodDao().getFoodById("cloud"))
        assertNotNull(db.foodDao().getFoodById("local"))
        assertNotNull(remote.doc("foods", "local"))
        assertTrue(engine.isInitialDone(uid))
    }

    @Test
    fun signOutForgetsBookkeepingButKeepsData() = runBlocking {
        db.foodDao().insertFood(food("f1", "Oats"))
        engine.sync(uid)
        engine.reset()
        assertNotNull(db.foodDao().getFoodById("f1"))
        assertFalse(engine.isInitialDone(uid))
        assertNull(store.meta(SyncEngine.META_UID))

        // Another account signing in merges the phone's data into it
        engine.sync("u2")
        assertNotNull(remote.doc("foods", "f1"))
    }

    @Test
    fun aFailedPushStaysPending() = runBlocking {
        engine.sync(uid)
        db.foodDao().insertFood(food("f1", "Oats"))
        remote.offline = true
        assertTrue(runCatching { engine.push() }.isFailure)
        assertEquals(1, engine.pendingCount())
        remote.offline = false
        engine.push()
        assertEquals(0, engine.pendingCount())
        assertEquals("Oats", remote.doc("foods", "f1")!!.fields["name"])
    }
}
