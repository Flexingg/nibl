package com.bytelog.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.family.FamilyRepository
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareMode
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.ui.family.FamilyScreen
import com.bytelog.app.ui.family.MemberDiaryScreen
import com.bytelog.app.ui.family.ShareMealContent
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.viewmodel.FamilyViewModel
import com.bytelog.app.ui.viewmodel.MemberViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class FamilyScreensRenderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val sam = "00000000-0000-4000-8000-0000000000a1"
    private val kim = "00000000-0000-4000-8000-0000000000b2"
    private val today = LocalDate.now().toString()
    private lateinit var db: ByteLogDatabase
    private lateinit var family: FamilyRepository
    private lateinit var food: FoodRepository
    private lateinit var backend: com.bytelog.app.testing.FakeFamily

    @Before
    fun setUp() {
        fun e(id: String, name: String, meal: String, qty: Float, unit: String, kcal: Float, p: Float, c: Float, f: Float) = com.bytelog.app.data.local.model.FoodEntry(
            id = id, foodName = name, mealTypeId = meal.lowercase(), mealName = meal, quantity = qty, unit = unit,
            calories = kcal, protein = p, carbs = c, fat = f, entryDate = today
        )
        backend = com.bytelog.app.testing.FakeFamily(
            listOf(
                com.bytelog.app.data.remote.FamilyMember(sam, "Sam Rivera", "sam@x.com", mapOf("can_manage_diary" to true), badge = com.bytelog.app.data.family.FamilyBadge("🦊", 2), relation = "wife"),
                com.bytelog.app.data.remote.FamilyMember(kim, "Kim Lee", "kim@x.com", mapOf("can_view_reports" to true))
            ),
            mapOf(
                sam to listOf(e("historic", "Oatmeal", "Breakfast", 1f, "cup", 200f, 4f, 25f, 3f)
                    .copy(entryDate = java.time.LocalDate.parse(today).minusDays(1).toString()), e("e1", "Greek Yogurt", "Breakfast", 170f, "g", 100f, 17f, 6f, 1f), e("e2", "Chicken Burrito Bowl", "Lunch", 1f, "bowl", 820f, 52f, 88f, 28f)),
                kim to listOf(e("k1", "Salad", "Lunch", 1f, "bowl", 340f, 12f, 30f, 18f))
            )
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        food = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), CoroutineScope(SupervisorJob() + Dispatchers.IO))
        family = FamilyRepository(backend, food)
    }

    @After fun tearDown() { db.close() }

    private fun waitFor(timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(25)
        }
    }

    private fun shot(name: String) {
        val dir = System.getProperty("bytelog.screenshots") ?: return
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun switchKeepsTheTrayAndExcludesViewOnlyMembers() {
        val vm = FamilyViewModel(family)
        val account = kotlinx.coroutines.flow.MutableStateFlow<com.bytelog.app.cloud.Account?>(com.bytelog.app.cloud.Account("me", null, null, null))
        kotlinx.coroutines.runBlocking {
            db.mealTypeDao().insertMealTypes(com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES)
        }
        val tray = com.bytelog.app.ui.viewmodel.FastSearchViewModel(food, familyRepository = family, account = account)
        tray.initContext("lunch", "Lunch", today)
        tray.stageFood(com.bytelog.app.data.local.model.FoodItem(id = "abc", name = "Sourdough toast", calories = 94f))
        tray.closeStagedEditor()
        compose.runOnUiThread { compose.activity.actionBar?.hide() }
        compose.setContent {
            ByteLogTheme(darkTheme = false) {
                com.bytelog.app.ui.family.LoggingSession(tray, vm) {
                    com.bytelog.app.ui.screens.FastSearchScreen(tray, {}, {})
                }
            }
        }
        waitFor { vm.state.value.today.size == 2 }
        compose.onNodeWithText("Logging for me").performClick()
        compose.onNodeWithText("Kim Lee").assertDoesNotExist()
        compose.onNodeWithText("Sam Rivera").performClick()
        compose.onNodeWithText("Logging for Sam Rivera").assertExists()
        assertEquals(sam, tray.targetMember.value?.userId)
        assertEquals(1, tray.stagedEntries.value.size)
        shot("family_switch")
        compose.onNodeWithText("Logging for Sam Rivera").performClick()
        compose.onNodeWithText("My diary").performClick()
        assertEquals(null, tray.targetMember.value)
        assertEquals(1, tray.stagedEntries.value.size)
    }

    @Test fun historicDayUsesOnlyFoodsFromThatDate() {
        val yesterday = java.time.LocalDate.parse(today).minusDays(1).toString()
        val vm = FamilyViewModel(family)
        waitFor { vm.state.value.today.size == 2 }
        val members = vm.state.value.members
        val days = kotlinx.coroutines.runBlocking { vm.days(members, yesterday) }
        assertEquals(listOf("Oatmeal"), days.getValue(sam).foods)
        assertEquals(200f, days.getValue(sam).calories)
        val detail = MemberViewModel(family, food, sam, yesterday)
        waitFor { detail.state.value.day != null }
        assertEquals("Oatmeal", detail.state.value.day!!.entries.single().foodName)
        compose.setContent {
            ByteLogTheme(darkTheme = false) {
                com.bytelog.app.ui.family.FamilyStrip(members, days, {}, {}, date = yesterday)
            }
        }
        compose.onNodeWithText("Oatmeal").assertExists()
        shot("family_history")
        compose.onNodeWithText("Greek Yogurt", substring = true).assertDoesNotExist()
    }

    @Test fun picksAnAvatarAndColorForMyOwnAccount() {
        val account = kotlinx.coroutines.flow.MutableStateFlow<com.bytelog.app.cloud.Account?>(com.bytelog.app.cloud.Account("me", null, null, null))
        val vm = FamilyViewModel(family, account)
        waitFor { vm.state.value.owner == "me" && vm.state.value.today.size == 2 }
        compose.setContent {
            ByteLogTheme(darkTheme = false) {
                com.bytelog.app.ui.family.BadgeEditor("me", null, vm)
            }
        }
        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithText("🐻").performClick()
        compose.onNodeWithContentDescription("Blue").performClick()
        compose.onNodeWithText("Save").performClick()
        waitFor { vm.state.value.badge != null }
        assertEquals(com.bytelog.app.data.family.FamilyBadge("🐻", 1), kotlinx.coroutines.runBlocking { family.badge("me") })
        assertEquals(null, kotlinx.coroutines.runBlocking { family.badge(sam) })
    }

    @Test fun familyListShowsEachPersonsDay() {
        val vm = FamilyViewModel(family)
        compose.setContent { ByteLogTheme(darkTheme = true) { FamilyScreen(vm, {}, {}) } }
        waitFor { vm.state.value.today.size == 2 }
        compose.waitForIdle()
        compose.onAllNodesWithText("Sam Rivera").fetchSemanticsNodes().let { assertEquals(1, it.size) }
        compose.onNodeWithText("You can log meals for them").assertExists()
        compose.onNodeWithText("View only").assertExists()
        shot("family_list")
    }

    @Test fun aMembersDayShowsTheirMealsAndCopiesOneToYou() {
        val vm = MemberViewModel(family, food, sam)
        compose.setContent { ByteLogTheme(darkTheme = false) { MemberDiaryScreen(vm, {}) } }
        waitFor { vm.state.value.day != null && vm.state.value.week.isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText("Chicken Burrito Bowl").assertExists()
        shot("family_member_day")
        compose.onNodeWithContentDescription("Copy Lunch to my diary").performClick()
        waitFor { runCatching { kotlinx.coroutines.runBlocking { db.foodEntryDao().getEntriesForDateOnce(today) } }.getOrNull()?.size == 1 }
        val copied = kotlinx.coroutines.runBlocking { db.foodEntryDao().getEntriesForDateOnce(today) }.single()
        assertEquals("Chicken Burrito Bowl", copied.foodName)
    }

    @Test fun addsFoodFromMyLibraryStraightIntoTheirDiary() {
        kotlinx.coroutines.runBlocking {
            db.foodDao().insertFood(com.bytelog.app.data.local.model.FoodItem("chili", "Family Chili", servingSize = 1f, servingUnit = "bowl", calories = 520f, protein = 38f, useCount = 5))
            db.foodDao().insertFood(com.bytelog.app.data.local.model.FoodItem("toast", "Sourdough Toast", servingSize = 1f, servingUnit = "slice", calories = 90f))
        }
        val vm = MemberViewModel(family, food, sam)
        compose.setContent { ByteLogTheme(darkTheme = true) { MemberDiaryScreen(vm, {}) } }
        waitFor { vm.state.value.day != null }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Add food for Sam Rivera").performClick()
        compose.waitForIdle()
        waitFor { vm.picker.value.results.size == 2 }
        compose.onNodeWithTag("member-food-search").performTextInput("chili")
        waitFor { vm.picker.value.results.map { it.id } == listOf("chili") }
        compose.waitForIdle()
        shot("family_add_for_member_search")
        compose.onNodeWithText("Family Chili").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More servings").performClick()
        compose.waitForIdle()
        shot("family_add_for_member_amount")
        compose.onNodeWithText("Add to Sam Rivera's", substring = true).performClick()
        waitFor { backend.sent.isNotEmpty() }
        val (to, entry) = backend.sent.single()
        assertEquals(sam, to)
        assertEquals("Family Chili", entry.foodName)
        assertEquals(780f, entry.calories, 0.01f)
    }

    @Test fun theShareSheetSplitsByPercentWithMyShareShrinking() {
        val members = listOf(
            FamilyMember(sam, "Sam Rivera", "sam@x.com", mapOf("can_manage_diary" to true)),
            FamilyMember(kim, "Kim Lee", "kim@x.com", mapOf("can_view_reports" to true))
        )
        val entries = listOf(
            FoodEntry("1", foodName = "Lasagna", mealTypeId = "dinner", mealName = "Dinner", quantity = 300f, unit = "g", calories = 600f, protein = 30f, carbs = 55f, fat = 25f, entryDate = today)
        )
        var result: Pair<List<Share>, ShareMode>? = null
        compose.setContent { ByteLogTheme(darkTheme = true) { 
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer)) {
                ShareMealContent("Dinner", entries, members) { s, m -> result = s to m }
            }
        } }
        compose.waitForIdle()
        shot("share_sheet_empty")
        compose.onNodeWithText("Sam Rivera").performClick()          // include Sam: 50/50
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More for Sam Rivera").performClick()   // Sam 55, me 45
        compose.waitForIdle()
        shot("share_sheet_split")
        compose.onNodeWithText("Split with 1 person").performClick()
        val (shares, mode) = result!!
        assertEquals(ShareMode.SPLIT, mode)
        assertEquals(listOf(45, 55), shares.map { it.percent })
        assertEquals(listOf<String?>(null, sam), shares.map { it.member?.userId })
        assertNotNull(shares)
    }
}
