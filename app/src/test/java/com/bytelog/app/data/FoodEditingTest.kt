package com.bytelog.app.data

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.remote.FoodNutrients
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.ui.foods.FoodEditorScreen
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.viewmodel.FoodEditorViewModel
import com.bytelog.app.ui.viewmodel.FoodForm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Editing foods: the user's own foods change in place, a product kept from search is saved as the user's copy. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class FoodEditingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val bread = "off_0123456789012"
    private lateinit var db: ByteLogDatabase
    private lateinit var repo: FoodRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        repo = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), CoroutineScope(SupervisorJob() + Dispatchers.IO))
        runBlocking {
            db.foodDao().insertFoods(
                listOf(
                    FoodItem("oats", "Rolled Oats", "Acme", servingSize = 40f, servingUnit = "g", calories = 150f, protein = 5f, carbs = 27f, fat = 3f, fiber = 4f, isFavorite = true),
                    FoodItem(bread, "Whole Wheat Bread", "Acme", barcode = "0123456789012", servingSize = 40f, servingUnit = "g", calories = 110f, protein = 5f, carbs = 27f, fat = 3f)
                )
            )
            db.foodEntryDao().insertEntry(
                FoodEntry(
                    id = "e1", foodId = "oats", foodName = "Rolled Oats", mealTypeId = "breakfast", mealName = "Breakfast",
                    quantity = 80f, unit = "g", calories = 300f, protein = 10f, carbs = 54f, fat = 6f,
                    entryDate = "2026-10-07", syncStatus = FoodEntry.SYNC_STATUS_SYNCED
                )
            )
        }
    }

    @After fun tearDown() { db.close() }

    @Test fun ownFoodIsUpdatedInPlace() = runBlocking {
        val f = repo.loadFoodForEditing("oats").getOrThrow()
        assertTrue(f.owned)
        assertEquals(4f, f.food!!.nutrients.fiber)

        val n = f.food!!.nutrients.copy(calories = 160f, protein = 6f)
        val saved = repo.saveFoodEdit(f, "Rolled Oats (dry)", "Acme", null, n, updatePastEntries = false).getOrThrow()

        val local = db.foodDao().getFoodById("oats")!!
        assertEquals("Rolled Oats (dry)", local.name)
        assertEquals(160f, local.calories)
        assertEquals(4f, local.fiber)
        assertTrue("keeps phone-only details", local.isFavorite)
        assertEquals(saved, local)
        assertEquals("past entries untouched", 300f, db.foodEntryDao().getEntriesForFood("oats").single().calories)
    }

    @Test fun pastEntriesAreRewrittenWhenAsked() = runBlocking {
        val f = repo.loadFoodForEditing("oats").getOrThrow()
        repo.saveFoodEdit(f, "Rolled Oats", "Acme", null, f.food!!.nutrients.copy(calories = 160f), updatePastEntries = true).getOrThrow()
        val e = db.foodEntryDao().getEntriesForFood("oats").single()
        assertEquals(80f, e.quantity)
        assertEquals(320f, e.calories, 0.01f)   // 80 g at 160 kcal / 40 g
    }

    @Test fun aSearchProductIsSavedAsTheUsersOwnCopy() = runBlocking {
        val f = repo.loadFoodForEditing(bread).getOrThrow()
        assertFalse(f.owned)
        val saved = repo.saveFoodEdit(f, "Whole Wheat Bread", "Acme", "0123456789012", f.food!!.nutrients.copy(calories = 100f), false).getOrThrow()

        assertTrue(saved.id != bread)
        assertEquals("0123456789012", saved.barcode)
        assertEquals(100f, db.foodDao().getFoodById(saved.id)!!.calories)
        assertNull("kept product replaced by the copy", db.foodDao().getFoodById(bread))
    }

    @Test fun deletingRemovesTheFoodFromThePhone() = runBlocking {
        repo.deleteFood("oats", hideOnly = true).getOrThrow()
        assertNull(db.foodDao().getFoodById("oats"))
    }

    @Test fun formChecksAndMacroWarning() {
        val ok = FoodForm(name = "Oats", servingSize = "40", servingUnit = "g", calories = "150", protein = "5", carbs = "27", fat = "3")
        assertNull(ok.problem)
        assertFalse(ok.macrosDisagree)
        assertEquals("Give the food a name", ok.copy(name = " ").problem)
        assertEquals("Serving size must be more than 0", ok.copy(servingSize = "0").problem)
        assertTrue(ok.copy(calories = "500").macrosDisagree)
        assertEquals(FoodNutrients(40f, "g", 150f, 5f, 27f, 3f), ok.nutrients())
    }

    @Test fun editorScreenSaves() {
        val vm = FoodEditorViewModel(repo, "oats")
        var finished: FoodItem? = null
        compose.setContent { ByteLogTheme(darkTheme = true) { FoodEditorScreen(vm, {}, { finished = it }) } }
        waitFor { compose.onAllNodesWithText("Rolled Oats").fetchSemanticsNodes().isNotEmpty() && !vm.state.value.loading }
        compose.onNodeWithContentDescription("Calories").performTextReplacement("165")
        compose.onNodeWithContentDescription("Update past diary entries").performScrollTo().performClick()
        waitFor { vm.state.value.updatePastEntries }
        compose.waitForIdle()
        shot("food_editor")
        compose.onNodeWithText("Save").performClick()
        waitFor { compose.waitForIdle(); finished != null }
        assertEquals(165f, runBlocking { db.foodDao().getFoodById("oats") }!!.calories)
    }

    @Test fun editorExplainsCopyForSharedFood() {
        val vm = FoodEditorViewModel(repo, bread)
        compose.setContent { ByteLogTheme(darkTheme = false) { FoodEditorScreen(vm, {}, {}) } }
        waitFor { !vm.state.value.loading }
        assertEquals(2, compose.onAllNodesWithText("Save as my food").fetchSemanticsNodes().size) // title and button
        shot("food_editor_copy")
    }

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
}
