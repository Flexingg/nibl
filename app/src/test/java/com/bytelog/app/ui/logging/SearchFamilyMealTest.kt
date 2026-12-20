package com.bytelog.app.ui.logging

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.family.FamilyRepository
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.testing.FakeFamily
import com.bytelog.app.testing.NoAi
import com.bytelog.app.ui.screens.FastSearchScreen
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.viewmodel.FastSearchViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SearchFamilyMealTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.now().toString()
    private lateinit var db: ByteLogDatabase
    private lateinit var repo: FoodRepository
    private lateinit var family: FamilyRepository
    private lateinit var vm: FastSearchViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("bytelog_search", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        runBlocking { db.mealTypeDao().insertMealTypes(MealType.DEFAULT_MEAL_TYPES) }
        repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), CoroutineScope(SupervisorJob() + Dispatchers.IO))
        val kathy = FamilyMember("kathy", "Kathy Randall", null, mapOf("can_view_reports" to true, "is_family" to true))
        val noAccess = FamilyMember("other", "No Access", null, emptyMap())
        val backend = FakeFamily(
            people = listOf(kathy, noAccess),
            diaries = mapOf(
                "kathy" to listOf(
                    FoodEntry("k1", foodName = "Garlic Chicken", mealTypeId = "dinner", mealName = "Dinner", quantity = 200f, unit = "g", calories = 350f, protein = 45f, carbs = 5f, fat = 14f, entryDate = today),
                    FoodEntry("k2", foodName = "Mashed Potatoes", mealTypeId = "dinner", mealName = "Dinner", quantity = 1f, unit = "cup", calories = 220f, protein = 4f, carbs = 35f, fat = 8f, entryDate = today),
                    FoodEntry("k3", foodName = "Oatmeal", mealTypeId = "breakfast", mealName = "Breakfast", quantity = 1f, unit = "bowl", calories = 300f, protein = 10f, carbs = 50f, fat = 6f, entryDate = today),
                )
            )
        )
        family = FamilyRepository(backend, repo)
        vm = FastSearchViewModel(repo, familyRepository = family).apply { initContext("dinner", "Dinner", today) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(20)
        }
    }

    @Test
    fun directTrayIsBoundToOneAccountAndOneRecipient() {
        val member = FamilyMember("a", "Alex", null, mapOf("can_manage_diary" to true))
        val backend = FakeFamily(listOf(member))
        val account = kotlinx.coroutines.flow.MutableStateFlow<com.bytelog.app.cloud.Account?>(com.bytelog.app.cloud.Account("me", null, null, null))
        val tray = FastSearchViewModel(repo, familyRepository = FamilyRepository(backend, repo), account = account, recipient = member)
        val yesterday = LocalDate.now().minusDays(1).toString()
        tray.initContext("lunch", "Lunch", yesterday)
        val food = com.bytelog.app.data.local.model.FoodItem(id = "egg", name = "Egg", calories = 72f)
        tray.logNow(food) { error("No local swipe writes") }
        assertEquals(1, tray.stagedEntries.value.size)
        account.value = null
        tray.commitStagedTray { error("Signed out") }
        waitFor { tray.sendError.value != null }
        assertTrue(backend.sent.isEmpty())
        assertEquals(1, tray.stagedEntries.value.size)
        account.value = com.bytelog.app.cloud.Account("me", null, null, null)
        tray.dismissSendError()
        backend.refuseFor = member.userId
        tray.commitStagedTray { error("Revoked access") }
        waitFor { tray.sendError.value != null }
        assertTrue(backend.sent.isEmpty())
        backend.refuseFor = null
        tray.dismissSendError()
        tray.commitStagedTray {}
        waitFor { tray.sentDate == yesterday }
        assertEquals("a", backend.sent.single().first)
        assertEquals("Lunch", backend.sent.single().second.mealName)
        assertEquals(yesterday, backend.sent.single().second.entryDate)
        assertTrue(tray.stagedEntries.value.isEmpty())
        assertTrue(runBlocking { db.foodEntryDao().getEntriesForDateOnce(yesterday).isEmpty() })
    }

    @Test
    fun familyTabShowsSameDayAndMealUpdatesOnMealSwitchAndSearchesFamilyItems() {
        compose.setContent { ByteLogTheme(darkTheme = true) { FastSearchScreen(vm, onNavigateBack = {}, onNavigateToBarcode = {}) } }
        waitFor { vm.familyMealGroups.value.isNotEmpty() }
        compose.waitForIdle()

        // Dinner shows Family (2)
        compose.onNodeWithText("Family (2)").assertExists().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Kathy Randall").assertExists()
        compose.onNodeWithText("Garlic Chicken").assertExists()
        compose.onNodeWithText("Mashed Potatoes").assertExists()
        compose.onNodeWithText("Oatmeal").assertDoesNotExist()

        // Add all stages both Dinner items into the tray
        compose.onNodeWithText("Add all").performClick()
        compose.waitForIdle()
        assertEquals(2, vm.stagedEntries.value.size)
        assertTrue(vm.stagedEntries.value.all { it.mealName == "Dinner" })

        // Switching meal chip to Breakfast updates to Family (1) and shows Oatmeal (without Dinner's row)
        compose.onNodeWithText("Breakfast").performClick()
        waitFor { vm.familyMealGroups.value.singleOrNull()?.entries?.singleOrNull()?.foodName == "Oatmeal" }
        compose.waitForIdle()
        compose.onNodeWithText("Family (1)").assertExists()
        compose.onNodeWithText("Oatmeal").assertExists()
        compose.onNodeWithText("200 g · P 45 C 5 F 14").assertDoesNotExist()

        // Searching "garlic" on Dinner surfaces Garlic Chicken under FAMILY'S DINNER and stages it on tap
        compose.onNodeWithText("Dinner").performClick()
        waitFor { vm.familyMealGroups.value.singleOrNull()?.entries?.size == 2 }
        compose.runOnUiThread { vm.setSearchQuery("garlic") }
        compose.waitForIdle()
        compose.onNodeWithText("FAMILY'S DINNER").assertExists()
        compose.onNodeWithText("Kathy Randall · 200 g").performClick()
        compose.waitForIdle()
        assertEquals(3, vm.stagedEntries.value.size)
        assertEquals("", vm.searchQuery.value)
    }
}
