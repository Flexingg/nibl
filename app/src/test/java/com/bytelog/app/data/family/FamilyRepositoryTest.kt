package com.bytelog.app.data.family

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.testing.FakeFamily
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Family access against a fake backend: who is listed, reading their day, splitting and copying a meal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyRepositoryTest {
    private val sam = "00000000-0000-4000-8000-0000000000a1"   // can manage diary
    private val kim = "00000000-0000-4000-8000-0000000000b2"   // view only
    private val foodId = "00000000-0000-4000-8000-0000000000f1"

    private lateinit var db: ByteLogDatabase
    private lateinit var food: FoodRepository
    private lateinit var family: FamilyRepository
    private lateinit var backend: FakeFamily

    private fun e(id: String, name: String, meal: String, qty: Float, unit: String, kcal: Float, p: Float, c: Float, f: Float) = FoodEntry(
        id = id, foodName = name, mealTypeId = meal.lowercase(), mealName = meal, quantity = qty, unit = unit,
        calories = kcal, protein = p, carbs = c, fat = f, entryDate = "2026-10-10"
    )

    @Before
    fun setUp() {
        backend = FakeFamily(
            listOf(
                FamilyMember(sam, "Sam Rivera", "sam@example.com", mapOf("can_manage_diary" to true, "can_view_reports" to true)),
                FamilyMember(kim, "", "kim@example.com", mapOf("can_view_reports" to true), accessEnds = "2027-01-01")
            ),
            mapOf(sam to listOf(e("e1", "Oatmeal", "Breakfast", 1f, "bowl", 300f, 10f, 50f, 6f), e("e2", "Chicken", "Lunch", 150f, "g", 250f, 46f, 0f, 5f)))
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        food = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), CoroutineScope(SupervisorJob() + Dispatchers.IO))
        family = FamilyRepository(backend, food)
        runBlocking { db.foodDao().insertFood(FoodItem(foodId, "Lasagna", servingSize = 300f, calories = 600f)) }
    }

    @After fun tearDown() { db.close() }

    private fun dinner(id: String, qty: Float, kcal: Float) = FoodEntry(
        id = id, foodId = foodId, foodName = "Lasagna", mealTypeId = "dinner-me", mealName = "Dinner", quantity = qty, unit = "g",
        calories = kcal, protein = kcal / 20, carbs = kcal / 10, fat = kcal / 25, entryDate = "2026-10-10", syncStatus = FoodEntry.SYNC_STATUS_SYNCED
    )
    private val kims get() = runBlocking { family.members().getOrThrow().first { it.userId == kim } }
    private val sams get() = runBlocking { family.members().getOrThrow().first { it.userId == sam } }
    private fun posts(forUser: String) = backend.sent.filter { it.first == forUser }.map { it.second }

    @Test fun membersComeWithWhatTheyAllowed() = runBlocking {
        val ms = family.members().getOrThrow()
        assertEquals(2, ms.size)
        assertEquals("Sam Rivera", ms[0].displayName); assertEquals("S", ms[0].initial)
        assertTrue(ms[0].canWriteDiary); assertTrue(ms[0].canViewDiary)
        assertEquals("kim", ms[1].displayName)                       // no name: the start of the email
        assertFalse(ms[1].canWriteDiary); assertTrue(ms[1].canViewDiary)
        assertEquals("2027-01-01", ms[1].accessEnds)
    }

    @Test fun aMembersDayIsReadFromTheirDiaryWithTheirGoals() = runBlocking {
        val day = family.memberDay(sams, "2026-10-10").getOrThrow()
        assertEquals(2, day.entries.size)
        assertEquals(550f, day.calories, 0.01f)
        assertEquals(2400f, day.goals!!.calories, 0f)
    }

    @Test fun splittingSendsEachPersonTheirPercentAndShrinksYours() = runBlocking {
        val mine = dinner("m1", 300f, 600f)
        db.foodEntryDao().insertEntry(mine)
        val out = family.shareMeal(listOf(mine), listOf(Share(null, 60), Share(sams, 40)), ShareMode.SPLIT)

        assertEquals(1, out.size); assertTrue(out[0].ok); assertEquals(1, out[0].sent)
        val sent = posts(sam).single()
        assertEquals(foodId, sent.foodId)
        assertEquals(120f, sent.quantity, 0.01f)                      // 40% of 300 g
        assertEquals(240f, sent.calories, 0.01f)                      // 40% of 600
        assertEquals("Dinner", sent.mealName)
        assertEquals("2026-10-10", sent.entryDate)
        val left = db.foodEntryDao().getEntriesForDateOnce("2026-10-10").single()
        assertEquals(180f, left.quantity, 0.01f)                      // yours: 60%
        assertEquals(360f, left.calories, 0.01f)
    }

    @Test fun whatCantBeSentStaysWithYou() = runBlocking {
        backend.refuseFor = sam
        val mine = dinner("m1", 300f, 600f)
        db.foodEntryDao().insertEntry(mine)
        val out = family.shareMeal(listOf(mine), listOf(Share(null, 50), Share(sams, 50)), ShareMode.SPLIT)
        assertFalse(out.single().ok)
        assertTrue(out.single().error!!.contains("no diary access"))
        val left = db.foodEntryDao().getEntriesForDateOnce("2026-10-10").single()
        assertEquals("nothing was taken from you", 300f, left.quantity, 0.01f)
        assertEquals(600f, left.calories, 0.01f)
    }

    @Test fun copyingGivesEveryoneTheWholeMealAndLeavesYoursAlone() = runBlocking {
        val mine = dinner("m1", 300f, 600f)
        db.foodEntryDao().insertEntry(mine)
        val out = family.shareMeal(listOf(mine), listOf(Share(sams, 100)), ShareMode.COPY)
        assertTrue(out.single().ok)
        assertEquals(300f, posts(sam).single().quantity, 0.01f)
        delay(300)
        assertEquals(300f, db.foodEntryDao().getEntriesForDateOnce("2026-10-10").single().quantity, 0.01f)
    }

    @Test fun aMealCopiedFromAMemberBecomesNewEntriesInYourDiary() = runBlocking {
        val day = family.memberDay(sams, "2026-10-10").getOrThrow()
        family.copyToMe(day.entries.filter { it.mealName == "Lunch" }, "2026-10-11", "lunch", "Lunch")
        val mine = db.foodEntryDao().getEntriesForDateOnce("2026-10-11").single()
        assertEquals("Chicken", mine.foodName)
        assertEquals("lunch", mine.mealTypeId)
        assertNull(mine.foodId)
        assertTrue("new id, not Sam's", mine.id != "e2")
        assertEquals(250f, mine.calories, 0.01f)
    }

    @Test fun copyEntriesToMemberSendsScaledEntriesToTargetDateAndMealAndLeavesMineAlone() = runBlocking {
        val mine = dinner("m1", 200f, 400f).copy(entryTime = "18:30")
        db.foodEntryDao().insertEntry(mine)
        val out = family.copyEntriesToMember(sams, listOf(mine), "2026-10-12", "lunch-sam", "lunch", scale = 1.5f)
        assertTrue(out.ok)
        assertEquals(1, out.sent)
        val sent = posts(sam).single()
        assertTrue("new id, not mine", sent.id != mine.id)
        assertEquals("2026-10-12", sent.entryDate)
        assertEquals("lunch-sam", sent.mealTypeId)
        assertEquals("Lunch", sent.mealName)
        assertNull(sent.entryTime)
        assertEquals(300f, sent.quantity, 0.01f)
        assertEquals(600f, sent.calories, 0.01f)
        // My own entry is untouched
        val left = db.foodEntryDao().getEntriesForDateOnce("2026-10-10").single()
        assertEquals(200f, left.quantity, 0.01f)
        assertEquals(400f, left.calories, 0.01f)
        assertTrue(db.foodEntryDao().getEntriesForDateOnce("2026-10-12").isEmpty())
    }

    @Test fun copyEntriesToMemberReportsRefusalAndEmptyList() = runBlocking {
        val emptyOut = family.copyEntriesToMember(sams, emptyList(), "2026-10-12", "dinner", "Dinner")
        assertFalse(emptyOut.ok)
        assertEquals(0, emptyOut.sent)

        backend.refuseFor = sam
        val mine = dinner("m1", 200f, 400f)
        val refused = family.copyEntriesToMember(sams, listOf(mine), "2026-10-12", "dinner", "Dinner")
        assertFalse(refused.ok)
        assertEquals(0, refused.sent)
        assertTrue(refused.error!!.contains("no diary access"))
    }
}
