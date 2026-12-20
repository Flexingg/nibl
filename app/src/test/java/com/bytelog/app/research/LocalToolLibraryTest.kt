package com.bytelog.app.research

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.family.FamilyRepository
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.FoodSearchRemote
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.testing.FakeFamily
import com.bytelog.app.testing.NoAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/** The assistant reaches the user's whole library and logs what's there instead of recreating it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalToolLibraryTest {
    private val day = LocalDate.of(2026, 12, 9)
    private val sam = "00000000-0000-4000-8000-0000000000a1"
    private lateinit var db: ByteLogDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var tools: LocalToolBackend
    private lateinit var backend: FakeFamily
    private val onlineSearches = AtomicInteger()

    private val online = object : FoodSearchRemote {
        override suspend fun searchServerFoods(query: String): Result<List<FoodItem>> {
            onlineSearches.incrementAndGet()
            return Result.success(listOf(FoodItem("usda_1", "Burrito bowl, restaurant", calories = 900f)))
        }
        override suspend fun searchOpenFoodFacts(query: String, page: Int) = Result.success(emptyList<FoodItem>())
        override suspend fun getFoodByBarcode(barcode: String) = Result.success<FoodItem?>(null)
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsRepository(context)
        val foods = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, online, settings, scope)
        backend = FakeFamily(listOf(FamilyMember(sam, "Sam Rivera", null, mapOf("is_family" to true, "can_manage_diary" to true), relation = "husband")))
        tools = LocalToolBackend(
            foods, db.foodDao(), db.foodEntryDao(), online, WaterRepository(db.waterLogDao(), settings, scope),
            WeightRepository(db.weightDao(), settings, scope), db.weightDao(), settings, today = { day },
            mealTemplateDao = db.mealTemplateDao(),
            family = FamilyRepository(backend, foods),
        )
        runBlocking {
            db.foodDao().insertFoods(listOf(
                FoodItem("bowl", "Burrito Bowl", servingSize = 1f, servingUnit = "bowl", calories = 650f, protein = 40f, useCount = 12),
                FoodItem("eggs", "Eggs, scrambled", servingSize = 100f, calories = 150f, protein = 10f),
                // A product kept from search is part of the library too
                FoodItem("off_123", "Fairlife Core Power", brand = "Fairlife", servingSize = 414f, servingUnit = "ml", calories = 230f, protein = 42f),
            ) + (1..30).map { FoodItem("f$it", "Pantry item $it", calories = it.toFloat()) })
            db.mealTemplateDao().insertTemplate(MealTemplate("tpl", "Chicken burrito bowl meal prep", totalServings = 4f, calories = 2400f))
        }
    }

    @After fun tearDown() { scope.cancel(); db.close() }

    private fun args(vararg kv: Pair<String, Any>) = JsonObject(kv.associate { (k, v) ->
        k to when (v) { is JsonElement -> v; is Number -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> JsonPrimitive(v.toString()) }
    })
    private fun call(name: String, vararg kv: Pair<String, Any>) = runBlocking { tools.call(name, args(*kv)).getOrThrow() }

    @Test fun searchFindsSavedFoodsByOtherWordsAndSkipsTheWeb() {
        val out = call("salt_search_foods", "query" to "chicken burrito bowls").text
        assertTrue(out, out.contains("ALREADY IN THE USER'S LIBRARY"))
        assertTrue(out, out.contains("id=bowl"))
        assertTrue(out, out.contains("recipe_id=tpl"))
        assertFalse("no web results when the library has it", out.contains("Open Food Facts"))
        assertEquals(0, onlineSearches.get())
        assertTrue(call("salt_search_foods", "query" to "scrambled egg").text.contains("exact name match"))
        assertTrue("kept products are searched", call("salt_search_foods", "query" to "core power").text.contains("id=off_123"))
    }

    @Test fun webIsSearchedOnlyWhenTheLibraryHasNothing() {
        val out = call("salt_search_foods", "query" to "pho").text
        assertTrue(out, out.contains("Nothing in the user's library"))
        assertEquals(1, onlineSearches.get())
    }

    @Test fun createFoodRefusesWhatIsAlreadySaved() = runBlocking {
        val before = db.foodDao().getCount()
        val out = call("salt_manage_food", "action" to "create_food", "name" to "scrambled eggs", "calories" to 140).text
        assertTrue(out, out.startsWith("Not created"))
        assertTrue(out, out.contains("id=eggs"))
        assertEquals(before, db.foodDao().getCount())
        call("salt_manage_food", "action" to "create_food", "name" to "scrambled eggs", "calories" to 140, "force" to true)
        assertEquals(before + 1, db.foodDao().getCount())
    }

    @Test fun logsASavedFoodByName() = runBlocking {
        val out = call("salt_manage_food", "action" to "log_food", "food_name" to "burrito bowl", "quantity" to 2, "meal" to "lunch").text
        assertTrue(out, out.contains("Burrito Bowl"))
        val e = db.foodEntryDao().getEntriesForDateOnce(day.toString()).single()
        assertEquals("bowl", e.foodId)
        assertEquals(1300f, e.calories, 0.01f)
    }

    private fun items(vararg foods: JsonObject) = JsonArray(foods.toList())

    @Test fun logsAWholeMealInOneCall() = runBlocking {
        val out = call("salt_manage_food", "action" to "log_meal", "meal" to "lunch", "date" to day.toString(), "items" to items(
            args("food_id" to "bowl", "quantity" to 2),
            args("food_name" to "scrambled eggs", "quantity" to 1.5),
            args("food_id" to "bowl", "quantity" to 1),
        )).text
        assertTrue(out, out.startsWith("Logged 3 foods to Lunch on $day: 2175 kcal"))
        assertEquals(3, Regex("entry_id=").findAll(out).count())
        val logged = db.foodEntryDao().getEntriesForDateOnce(day.toString())
        assertEquals(listOf("bowl", "bowl", "eggs"), logged.mapNotNull { it.foodId }.sorted())
        assertTrue(logged.all { it.mealName == "Lunch" })
        assertEquals(2175f, logged.sumOf { it.calories.toDouble() }.toFloat(), 0.01f)
        assertEquals(150f, logged.single { it.foodId == "eggs" }.quantity, 0.01f)
        // Each food counts once per time it was eaten
        assertEquals(14, db.foodDao().getFoodById("bowl")!!.useCount)
        assertFalse("a meal asks first", ToolCatalog.isRead("salt_manage_food", args("action" to "log_meal")))
    }

    @Test fun aMealWithAFoodThatIsntFoundLogsNothing() = runBlocking {
        val r = tools.call("salt_manage_food", args("action" to "log_meal", "meal" to "dinner", "items" to items(
            args("food_id" to "bowl", "quantity" to 1),
            args("food_name" to "unicorn steak", "quantity" to 1),
        ))).getOrThrow()
        assertTrue(r.isError)
        assertTrue(r.text, r.text.startsWith("Nothing was logged. Item 2 (unicorn steak)"))
        assertTrue(db.foodEntryDao().getEntriesForDateOnce(day.toString()).isEmpty())
        assertTrue(tools.call("salt_manage_food", args("action" to "log_meal")).getOrThrow().isError)
    }

    @Test fun browsesTheWholeLibraryPageByPage() {
        val first = call("salt_browse_library", "limit" to 10).text
        assertTrue(first, first.contains("1–10 of 33"))
        assertTrue(first, first.contains("next page: offset 10"))
        assertTrue("most used first", first.lines()[1].contains("Burrito Bowl"))
        val last = call("salt_browse_library", "offset" to 30, "limit" to 10).text
        assertTrue(last, last.contains("31–33 of 33"))
        assertTrue(call("salt_browse_library", "kind" to "recipes").text.contains("recipe_id=tpl"))
        assertTrue(ToolCatalog.isRead("salt_browse_library", args()))
    }

    @Test fun providerToolsRespectTheRecipientAndRejectSelfWrites() = runBlocking {
        val member = backend.members().getOrThrow().single()
        val scope = FamilyTools(tools, member) { true }
        val food = args("action" to "log_food", "food_name" to "Burrito Bowl")
        assertTrue(scope.call("salt_manage_food", food).getOrThrow().isError)
        val request = args("action" to "log_for_member", "member" to "my husband", "food_name" to "Burrito Bowl")
        assertEquals("Log for Sam Rivera", tools.describeChange("salt_manage_family", request)!!.verb)
        assertTrue(!scope.call("salt_manage_family", request).getOrThrow().isError)
        assertEquals(sam, backend.sent.single().first)
        assertTrue(db.foodEntryDao().getEntriesForDateOnce(day.toString()).isEmpty())
    }

    @Test fun logsForAFamilyMember() {
        assertTrue(call("salt_manage_family", "action" to "list_members").text.contains("can log food for them"))
        val out = call("salt_manage_family", "action" to "log_for_member", "member" to "sam", "food_name" to "Burrito Bowl", "meal" to "dinner").text
        assertTrue(out, out.contains("Sam Rivera's Dinner"))
        val (to, entry) = backend.sent.single()
        assertEquals(sam, to)
        assertEquals(650f, entry.calories, 0.01f)
        assertFalse("logging for them asks first", ToolCatalog.isRead("salt_manage_family", args("action" to "log_for_member")))
    }

    @Test fun matchingIgnoresOrderPluralsAndFiller() {
        assertTrue(LibraryMatch.sameName("Eggs, scrambled", "scrambled egg"))
        assertFalse(LibraryMatch.sameName("Scrambled eggs", "Scrambled eggs with cheese"))
        val hits = LibraryMatch.rank("greek yogurt", listOf("Yogurt, Greek, plain", "Greek salad", "Ice cream"), { it })
        assertEquals("Yogurt, Greek, plain", hits.first().item)
        assertFalse(hits.any { it.item == "Ice cream" })
    }

    @Test fun approvalCardsShowTheFoodNotItsId() = runBlocking {
        val log = tools.describeChange("salt_manage_food", args("action" to "log_food", "food_id" to "bowl", "quantity" to 2, "meal" to "lunch", "date" to day.toString()))!!
        assertEquals("Log", log.verb)
        assertEquals("Burrito Bowl", log.title)
        assertEquals("2 bowls", log.detail)
        assertEquals("Lunch · today", log.where)
        assertEquals(1300f, log.calories!!, 0.01f)
        assertEquals(80f, log.protein!!, 0.01f)
        assertTrue(log.line(), log.line().startsWith("Log: Burrito Bowl"))

        val kept = tools.describeChange("salt_manage_food", args("action" to "log_food", "food_id" to "off_123"))!!
        assertEquals("Fairlife · 1 serving (414 ml)", kept.detail)

        val forSam = tools.describeChange("salt_manage_family", args("action" to "log_for_member", "member" to "sam", "food_name" to "scrambled eggs", "quantity" to 1.5))!!
        assertEquals("Log for Sam", forSam.verb)
        assertEquals("Eggs, scrambled", forSam.title)
        assertEquals(225f, forSam.calories!!, 0.01f)

        val made = tools.describeChange("salt_manage_food", args("action" to "create_food", "name" to "Peanut butter ball", "serving_size" to 1, "serving_unit" to "ball", "calories" to 95, "protein" to 3))!!
        assertEquals("New food", made.verb)
        assertEquals("per 1 ball", made.detail)

        val gone = tools.describeChange("salt_manage_food", args("action" to "delete_food", "food_id" to "eggs"))!!
        assertTrue(gone.destructive)
        assertEquals(null, tools.describeChange("salt_manage_food", args("action" to "log_food", "food_id" to "nope")))
    }

    @Test fun aWholeMealShowsACardForEachFood() = runBlocking {
        val cards = tools.describeChanges("salt_manage_food", args("action" to "log_meal", "meal" to "breakfast", "date" to day.toString(), "items" to items(
            args("food_id" to "eggs", "quantity" to 2),
            args("food_name" to "burrito bowl", "quantity" to 1),
        )))!!
        assertEquals(listOf("Eggs, scrambled", "Burrito Bowl"), cards.map { it.title })
        assertTrue(cards.all { it.verb == "Log" && it.where == "Breakfast · today" })
        assertEquals(300f, cards[0].calories!!, 0.01f)
        // One food that can't be shown: no cards, so the plain approval is used
        assertEquals(null, tools.describeChanges("salt_manage_food", args("action" to "log_meal", "items" to items(
            args("food_id" to "eggs"), args("food_id" to "nope"),
        ))))
        // Other changes still show their one card
        assertEquals(1, tools.describeChanges("salt_manage_food", args("action" to "log_food", "food_id" to "bowl"))!!.size)
    }
}
