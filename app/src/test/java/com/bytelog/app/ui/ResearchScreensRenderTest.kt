package com.bytelog.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.ChatRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.data.repository.dataStore
import com.bytelog.app.research.ProviderId
import com.bytelog.app.research.SecretCipher
import com.bytelog.app.ui.components.ResearchAssistantCard
import com.bytelog.app.ui.screens.ChatScreen
import com.bytelog.app.ui.screens.ChatMessageBubble
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.viewmodel.ChatViewModel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/** Renders the web research settings and chat. Keep PNGs with -Pbytelog.screenshots=<dir>. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class ResearchScreensRenderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = "enc:$plain"
        override fun decrypt(token: String): String? = token.removePrefix("enc:")
    }

    private lateinit var server: MockWebServer
    private lateinit var db: ByteLogDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var chat: ChatRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val replies = ConcurrentLinkedQueue<String>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() = runBlocking {
        context.dataStore.edit { it.clear() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/v1/messages" -> MockResponse().setBody(replies.poll() ?: """{"content":[{"type":"text","text":"ok"}],"stop_reason":"end_turn"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context, PlainCipher())
        val base = server.url("").toString().trimEnd('/')
        val foods = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, settings, scope, db.prepBatchDao())
        val weight = WeightRepository(db.weightDao(), settings, scope)
        val tools = com.bytelog.app.research.LocalToolBackend(
            foods, db.foodDao(), db.foodEntryDao(), NoFoodSearch, com.bytelog.app.data.repository.WaterRepository(db.waterLogDao(), settings, scope),
            weight, db.weightDao(), settings
        )
        chat = ChatRepository(foods, scope, settings, toolBackend = tools, providerBaseUrl = base)
        Unit
    }

    @After fun tearDown() { server.shutdown(); db.close() }

    private fun shot(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(25)
        }
    }

    @Test fun settingsCards() {
        runBlocking { settings.saveResearchKey(ProviderId.GEMINI, "AIza-key"); settings.saveResearchProvider(ProviderId.DEEPSEEK) }
        compose.setContent {
            ByteLogTheme(darkTheme = true) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    ResearchAssistantCard(settings)
                }
            }
        }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Balaam's Donkey — Cloud"), true).fetchSemanticsNodes().isNotEmpty() }
        // The card starts tucked away
        compose.onNodeWithText("Balaam's Donkey — Cloud").performClick()
        // DeepSeek has no search of its own; with a Gemini key saved, searches go through Google
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("via your Gemini key", substring = true), true).fetchSemanticsNodes().isNotEmpty() }
        shot("08-settings-research")
    }

    @Test fun lightModeSettings() {
        var mode = com.bytelog.app.ui.theme.ThemeMode.SYSTEM
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    com.bytelog.app.ui.components.AppearanceCard(com.bytelog.app.ui.theme.ThemeMode.LIGHT, com.bytelog.app.ui.theme.ThemeColor.Default, onMode = { mode = it }, onThemeColor = {})
                }
            }
        }
        compose.onNodeWithText("Appearance").performClick()
        compose.onNodeWithText("Dark", substring = true).performClick()
        assertTrue(mode == com.bytelog.app.ui.theme.ThemeMode.DARK)
        shot("24-settings-light")
    }

    @Test fun aMealPlanInTheChatOpensByDayAndAdds() {
        val plan = com.bytelog.app.data.repository.MealPlan.parse("""Plan below.
            ```nibl-plan
            {"items":[{"day":1,"meal":"Breakfast","food":"Greek Yogurt","brand":"Fage","quantity":1,"unit":"cup","calories":190,"protein":18},
            {"day":1,"meal":"Lunch","food":"Chicken & rice bowl","quantity":1,"unit":"bowl","calories":620,"protein":48},
            {"day":1,"meal":"Dinner","food":"Salmon","quantity":150,"unit":"g","calories":310,"protein":34},
            {"day":1,"meal":"Snacks","food":"Apple","calories":95},
            {"day":2,"meal":"Breakfast","food":"Oats","quantity":1,"unit":"cup","calories":300,"protein":10},
            {"day":2,"meal":"Dinner","food":"Turkey chili","quantity":1.5,"unit":"cup","calories":540,"protein":42}]}
            ```""".trimIndent())!!
        var added by androidx.compose.runtime.mutableStateOf(false)
        var taps = 0
        var dark by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent {
            ByteLogTheme(darkTheme = dark, dynamicColor = false) {
                Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(16.dp)) {
                    ChatMessageBubble(
                        com.bytelog.app.data.remote.ChatMessageOutput(content = "Here's a 2-day plan around 2,600 kcal with plenty of protein.", mealPlan = plan, planAdded = added),
                        onCopy = {}, onEdit = {}, onAddPlan = { taps++; added = true }
                    )
                }
            }
        }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Add to Planned"), true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Tomorrow").performClick()
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Greek Yogurt", substring = true), true).fetchSemanticsNodes().isNotEmpty() }
        shot("26-chat-meal-plan")
        compose.onNodeWithText("Add to Planned").performClick()
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Added to Planned"), true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(taps == 1)
        shot("27-chat-meal-plan-added")
        dark = false
        shot("28-chat-meal-plan-light")
    }

    @Test fun planChangesInTheChat() {
        val lines = listOf(
            com.bytelog.app.data.repository.PlanChangeLine(com.bytelog.app.data.repository.PlanChangeLine.Kind.REMOVE, "Remove Salmon · Sun dinner"),
            com.bytelog.app.data.repository.PlanChangeLine(com.bytelog.app.data.repository.PlanChangeLine.Kind.ADD, "Add Chicken Breast · Sun dinner · 150 g, 248 kcal"),
            com.bytelog.app.data.repository.PlanChangeLine(com.bytelog.app.data.repository.PlanChangeLine.Kind.UPDATE, "Greek Yogurt · Mon breakfast: 1 serving → 2 servings")
        )
        val edit = com.bytelog.app.data.repository.PlanEditDraft(listOf(com.bytelog.app.data.repository.PlanChange.Remove("x")))
        var applied by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            ByteLogTheme(darkTheme = false, dynamicColor = false) {
                Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(16.dp)) {
                    ChatMessageBubble(
                        com.bytelog.app.data.remote.ChatMessageOutput(content = "Swapped Sunday's salmon for chicken breast (cheaper, more protein) and doubled Monday's yogurt.", planEdit = edit, planEditLines = lines, planEditApplied = applied),
                        onCopy = {}, onEdit = {}, onApplyEdit = { applied = true }, onUndoEdit = { applied = false }, onOpenPlanner = {}
                    )
                }
            }
        }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Apply changes"), true).fetchSemanticsNodes().isNotEmpty() }
        shot("29-chat-plan-changes")
        compose.onNodeWithText("Apply changes").performClick()
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Applied to your plan"), true).fetchSemanticsNodes().isNotEmpty() }
        shot("29b-chat-plan-changes-applied")
    }

    @Test fun lightModeChat() {
        compose.setContent { ByteLogTheme(darkTheme = false, dynamicColor = false) { ChatScreen(ChatViewModel(chat), onNavigateBack = {}) } }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Web search"), true).fetchSemanticsNodes().isNotEmpty() }
        shot("25-chat-light")
    }

    @Test fun chatWithWebSearchShowsSourcesAndApproval() {
        replies.add("""{"content":[
            {"type":"server_tool_use","id":"s1","name":"web_search","input":{"query":"chipotle chicken bowl nutrition"}},
            {"type":"web_search_tool_result","tool_use_id":"s1","content":[{"type":"web_search_result","url":"https://www.chipotle.com/nutrition","title":"Chipotle Nutrition Calculator"},{"type":"web_search_result","url":"https://fatsecret.com/chipotle-bowl","title":"Chipotle Chicken Bowl - FatSecret"}]},
            {"type":"text","text":"A Chipotle chicken burrito bowl (rice, black beans, fajita veggies, salsa) is about 655 kcal, 44 g protein, 63 g carbs and 22 g fat. Your usual lunch bowl is 540 kcal."}],"stop_reason":"end_turn"}""")
        runBlocking { settings.saveResearchKey(ProviderId.ANTHROPIC, "sk-ant-x") }
        compose.setContent { ByteLogTheme(darkTheme = true) { ChatScreen(ChatViewModel(chat), onNavigateBack = {}) } }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Web search"), true).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithText("Web search", useUnmergedTree = true).performClick()
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Web search on", substring = true), true).fetchSemanticsNodes().isNotEmpty() }

        runBlocking { chat.sendMessage("How many calories are in a Chipotle chicken bowl, and how does it compare to my usual lunch?", webResearch = true) }
        waitFor { chat.messages.value.any { it.viaWeb } }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("chipotle.com", substring = true), true).fetchSemanticsNodes().isNotEmpty() }
        shot("09-chat-web-answer")

        // A change the assistant wants to make asks first
        replies.add("""{"content":[{"type":"tool_use","id":"t1","name":"salt_manage_food","input":{"action":"create_food","name":"Chipotle chicken bowl","serving_size":1,"serving_unit":"bowl","calories":655,"protein":44,"carbs":63,"fat":22}}],"stop_reason":"tool_use"}""")
        replies.add("""{"content":[{"type":"text","text":"Done. Saved the Chipotle chicken bowl to your foods: 655 kcal, 44 g protein."}],"stop_reason":"end_turn"}""")
        val sending = scope.async { chat.sendMessage("Log it for lunch", webResearch = true) }
        waitFor { chat.pendingAction.value != null }
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("Allow this change?"), true).fetchSemanticsNodes().isNotEmpty() }
        shot("10-chat-approval")
        compose.onNodeWithText("Allow", useUnmergedTree = true).performClick()
        runBlocking { sending.await() }
        assertTrue(chat.messages.value.last().content.startsWith("Done. Saved"))
        shot("11-chat-handoff-logged")
    }
}
