package com.bytelog.app.data.family

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.testing.FakeFamily
import com.bytelog.app.testing.NoAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/** Family members share their whole library, and the user can log food straight into a family member's diary. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyLibraryTest {
    private val sam = "00000000-0000-4000-8000-0000000000a1"   // family
    private val kim = "00000000-0000-4000-8000-0000000000b2"   // a friend who shares nothing
    private val ana = "00000000-0000-4000-8000-0000000000c3"   // a friend who shares only foods

    private lateinit var db: ByteLogDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var food: FoodRepository
    private lateinit var family: FamilyRepository
    private lateinit var backend: FakeFamily
    private var now = 1_000_000L

    private val samMember = FamilyMember(sam, "Sam", null, mapOf("is_family" to true, "can_manage_diary" to true, "can_view_reports" to true))
    private val kimMember = FamilyMember(kim, "Kim", null, mapOf("can_view_reports" to true))
    private val anaMember = FamilyMember(ana, "Ana", null, mapOf("can_use_foods" to true))

    @Before
    fun setUp() {
        backend = FakeFamily(
            listOf(samMember, kimMember, anaMember),
            libraries = mapOf(
                sam to listOf(
                    FoodItem("sam-chili", "Sam's Chili", servingSize = 1f, servingUnit = "bowl", calories = 520f, protein = 38f, useCount = 40, isFavorite = true),
                    // Already in the user's library under another id: not brought in twice
                    FoodItem("sam-oats", "Rolled oats", servingSize = 40f, calories = 150f),
                    // Same id as the user's own food: the user's copy is kept
                    FoodItem("mine-bagel", "Bagel (Sam's edit)", servingSize = 1f, servingUnit = "bagel", calories = 999f),
                ),
                kim to listOf(FoodItem("kim-secret", "Kim's private food", calories = 1f)),
                ana to listOf(FoodItem("ana-wrap", "Ana's Wrap", servingSize = 1f, servingUnit = "wrap", calories = 410f)),
            ),
            recipes = mapOf(
                sam to listOf(
                    MealTemplate("sam-lasagna", "Family Lasagna", totalServings = 8f, calories = 4800f),
                    MealTemplate("sam-dup", "Overnight oats", calories = 300f),
                ),
            ),
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        food = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), scope)
        family = FamilyRepository(backend, food, db.mealTemplateDao(), clock = { now })
        runBlocking {
            db.foodDao().insertFood(FoodItem("mine-oats", "Rolled Oats", servingSize = 40f, calories = 150f, useCount = 9))
            db.foodDao().insertFood(FoodItem("mine-bagel", "Bagel", servingSize = 1f, servingUnit = "bagel", calories = 250f))
            db.mealTemplateDao().insertTemplate(MealTemplate("mine-oats-tpl", "Overnight Oats", calories = 320f))
        }
    }

    @After fun tearDown() { scope.cancel(); db.close() }

    @Test fun familyAndFoodSharersBringTheirLibraryInWithoutDuplicates() = runBlocking {
        val came = family.syncFamilyLibraries()
        // Sam: chili + lasagna (oats, bagel and overnight oats are already the user's); Ana: her wrap; Kim shares nothing
        assertEquals(4, came)
        val chili = db.foodDao().getFoodById("sam-chili")!!
        assertEquals("Sam's Chili", chili.name)
        assertFalse("their favourites aren't the user's", chili.isFavorite)
        assertEquals(0, chili.useCount)
        assertTrue(db.foodDao().getFoodById("ana-wrap") != null)
        assertNull("Kim doesn't share foods", db.foodDao().getFoodById("kim-secret"))
        assertNull("one Rolled Oats in the library", db.foodDao().getFoodById("sam-oats"))
        assertEquals("the user's own food is kept as it is", "Bagel", db.foodDao().getFoodById("mine-bagel")!!.name)
        val recipes = db.mealTemplateDao().getAllTemplates().first().map { it.name }.sorted()
        assertEquals(listOf("Family Lasagna", "Overnight Oats"), recipes)
    }

    @Test fun librariesSyncAtMostEveryHalfHourUnlessForced() = runBlocking {
        family.syncFamilyLibraries()
        val reads = backend.libraryReads.get()
        assertEquals(0, family.syncFamilyLibraries())
        assertEquals("no second read inside the window", reads, backend.libraryReads.get())
        now += FamilyRepository.LIBRARY_SYNC_MS + 1
        family.syncFamilyLibraries()
        assertTrue(backend.libraryReads.get() > reads)
        val before = backend.libraryReads.get()
        family.syncFamilyLibraries(force = true)
        assertTrue(backend.libraryReads.get() > before)
    }

    @Test fun familyMeansEverything() {
        assertTrue(samMember.isFamily)
        assertTrue(samMember.canUseFoods)
        assertTrue(anaMember.canUseFoods)
        assertFalse(kimMember.canUseFoods)
    }

    @Test fun logsAFoodStraightIntoTheirDiary() = runBlocking {
        val chili = FoodItem("sam-chili", "Sam's Chili", servingSize = 1f, servingUnit = "bowl", calories = 520f, protein = 38f, carbs = 40f, fat = 20f)
        val out = family.logForMember(samMember, chili, 1.5f, "2026-12-09", "dinner", "Dinner")
        assertTrue(out.ok)
        val (to, entry) = backend.sent.single()
        assertEquals(sam, to)
        assertEquals("Sam's Chili", entry.foodName)
        assertEquals(780f, entry.calories, 0.01f)
        assertEquals(57f, entry.protein, 0.01f)
        assertEquals(1.5f, entry.quantity, 0.01f)
        assertEquals("bowl", entry.unit)
        assertEquals("Dinner", entry.mealName)
        assertEquals("2026-12-09", entry.entryDate)
        assertTrue("nothing lands in the user's own diary", db.foodEntryDao().getEntriesForDateOnce("2026-12-09").isEmpty())
    }

    @Test fun saysWhenTheyCantBeLoggedFor() = runBlocking {
        backend.refuseFor = sam
        val out = family.logForMember(samMember, FoodItem("x", "Toast", calories = 80f), 1f, "2026-12-09", "breakfast", "Breakfast")
        assertFalse(out.ok)
        assertTrue(backend.sent.isEmpty())
    }
}
