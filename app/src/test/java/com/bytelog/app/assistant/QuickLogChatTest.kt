package com.bytelog.app.assistant

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.ChatRepository
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.data.repository.dataStore
import com.bytelog.app.research.ProviderId
import com.bytelog.app.research.SecretCipher
import com.bytelog.app.testing.NoAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.ConcurrentLinkedQueue

/** Plain logging requests are done on the phone; the rest goes to the AI with what the phone found. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickLogChatTest {
    private class PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = "enc:$plain"
        override fun decrypt(token: String): String? = token.removePrefix("enc:")
    }

    private lateinit var server: MockWebServer
    private lateinit var db: ByteLogDatabase
    private lateinit var settings: SettingsRepository
    private val family = com.bytelog.app.testing.FakeFamily(listOf(
        com.bytelog.app.data.remote.FamilyMember("a", "Alex", null, mapOf("can_manage_diary" to true), relation = "wife"),
        com.bytelog.app.data.remote.FamilyMember("b", "Sam", null, emptyMap(), relation = "dad"),
    ))
    private lateinit var chat: ChatRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = ConcurrentLinkedQueue<String>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val day = LocalDate.of(2026, 5, 6)

    @Before fun setUp() = runBlocking {
        context.dataStore.edit { it.clear() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request.body.readUtf8()
                return MockResponse().setBody("""{"content":[{"type":"text","text":"Looked it up."}],"stop_reason":"end_turn"}""")
            }
        }
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context, PlainCipher())
        val foods = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        db.foodDao().insertFoods(listOf(
            FoodItem(id = "egg", name = "Egg, whole", servingSize = 50f, servingUnit = "g", calories = 72f, protein = 6f, useCount = 5),
            FoodItem(id = "toast", name = "Sourdough toast", servingSize = 1f, servingUnit = "slice", calories = 90f, useCount = 2),
        ))
        val tools = com.bytelog.app.research.LocalToolBackend(
            foods, db.foodDao(), db.foodEntryDao(), NoFoodSearch, WaterRepository(db.waterLogDao(), settings, scope),
            WeightRepository(db.weightDao(), settings, scope), db.weightDao(), settings, today = { day }
        )
        chat = ChatRepository(
            foods, scope, settings, toolBackend = tools, providerBaseUrl = server.url("").toString().trimEnd('/'),
            today = { day }, clock = { LocalTime.of(8, 15) },
            family = com.bytelog.app.data.family.FamilyRepository(family, foods), accountId = { "me" },
            quickLog = QuickLogRouter(candidates = { words ->
                db.foodDao().searchFoodsByToken(words[0], words.getOrElse(1) { words[0] }, words.getOrElse(2) { words[0] }).first()
            })
        )
        Unit
    }

    @After fun tearDown() { server.shutdown(); db.close() }

    private fun entries() = runBlocking { db.foodEntryDao().getEntriesForDate(day.toString()).first() }

    @Test fun relationshipRoutesTheWholeMealWithoutWritingToSelf() = runBlocking {
        settings.saveAskBeforeWriting(false)
        chat.sendMessage("Log 2 eggs and 2 slices of toast for my wife for dinner yesterday")
        assertEquals(2, family.sent.size)
        assertTrue(family.sent.all { (id, entry) -> id == "a" && entry.mealName == "Dinner" && entry.entryDate == day.minusDays(1).toString() })
        assertTrue(chat.messages.value.last().content.contains("Alex"))
        assertTrue(entries().isEmpty())
        assertTrue(db.foodEntryDao().getEntriesForDateOnce(day.minusDays(1).toString()).isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test fun understandsSubjectAndPossessiveRelationships() = runBlocking {
        settings.saveAskBeforeWriting(false)
        chat.sendMessage("My wife had two eggs for lunch")
        chat.sendMessage("Add two eggs to my wife's dinner")
        assertEquals(listOf("Lunch", "Dinner"), family.sent.map { it.second.mealName })
        assertTrue(entries().isEmpty())
    }

    @Test fun unknownAndReadOnlyRecipientsNeverFallBackToSelf() = runBlocking {
        settings.saveAskBeforeWriting(false)
        chat.sendMessage("Log two eggs for my dad")
        chat.sendMessage("Log two eggs for my niece")
        assertTrue(family.sent.isEmpty())
        assertTrue(entries().isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test fun logsSavedFoodsWithoutTheAi() = runBlocking {
        settings.saveAskBeforeWriting(false)
        chat.sendMessage("I had 2 eggs and 2 slices of toast")
        val logged = entries()
        assertEquals(setOf("Egg, whole", "Sourdough toast"), logged.map { it.foodName }.toSet())
        assertEquals(144f, logged.first { it.foodId == "egg" }.calories, 0.01f)
        assertEquals(180f, logged.first { it.foodId == "toast" }.calories, 0.01f)
        assertTrue(logged.all { it.mealName == "Breakfast" })
        assertTrue(chat.messages.value.last().content.startsWith("✅ Logged to Breakfast"))
        assertTrue("no AI call", requests.isEmpty())
        assertEquals(false, chat.isLoading.value)
    }

    @Test fun asksFirstWhenTheUserWantsThat() = runBlocking {
        val send = scope.launch { chat.sendMessage("log 3 eggs") }
        val action = withTimeout(5_000) { chat.pendingAction.first { it != null } }!!
        assertTrue(action.summary, action.summary.contains("Breakfast"))
        assertEquals(0, entries().size)
        chat.resolvePendingAction(true)
        send.join()
        assertEquals(1, entries().size)
        assertEquals(150f, entries().first().quantity, 0.01f)
        Unit
    }

    @Test fun sendsWhatItCantFindToTheAi() = runBlocking {
        chat.sendMessage("log 2 eggs and a salmon fillet")
        assertTrue("no key: says what's missing", chat.messages.value.last().content.contains("salmon fillet"))
        assertTrue(requests.isEmpty())

        settings.saveResearchKey(ProviderId.ANTHROPIC, "sk-test")
        settings.saveResearchProvider(ProviderId.ANTHROPIC)
        chat.sendMessage("log 2 eggs and a salmon fillet")
        assertEquals(1, requests.size)
        val body = requests.first()
        assertTrue(body, body.contains("log 2 eggs and a salmon fillet") && !body.contains("Found on the phone"))
        assertEquals("nothing logged on the phone", 0, entries().size)
        // Questions skip the phone entirely
        chat.sendMessage("how much protein is in an egg?")
        assertTrue(requests.last().contains("how much protein") && !requests.last().contains("Found on the phone"))
        Unit
    }
}
