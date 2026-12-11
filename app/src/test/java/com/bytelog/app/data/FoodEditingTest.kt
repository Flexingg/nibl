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
import androidx.compose.ui.test.performSemanticsAction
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
        // On by default: the edit reaches every time the food was logged
        compose.onNodeWithText("Update the 1 logged entry").performScrollTo()
        assertTrue(vm.state.value.updatePastEntries)
        compose.waitForIdle()
        shot("food_editor")
        compose.onNodeWithText("Save").performClick()
        waitFor { compose.waitForIdle(); finished != null }
        assertEquals(165f, runBlocking { db.foodDao().getFoodById("oats") }!!.calories)
        assertEquals(330f, runBlocking { db.foodEntryDao().getEntriesForFood("oats") }.single().calories, 0.01f)
    }

    @Test fun editorExplainsCopyForSharedFood() {
        val vm = FoodEditorViewModel(repo, bread)
        compose.setContent { ByteLogTheme(darkTheme = false) { FoodEditorScreen(vm, {}, {}) } }
        waitFor { !vm.state.value.loading }
        assertEquals(2, compose.onAllNodesWithText("Save as my food").fetchSemanticsNodes().size) // title and button
        shot("food_editor_copy")
    }

    /** Older the higher its number: c1 is the latest, so the food is rebuilt from it. */
    private fun entry(id: String, foodId: String?, name: String, brand: String? = null, qty: Float = 1f, unit: String = "bowl", kcal: Float = 450f) = FoodEntry(
        id = id, foodId = foodId, foodName = name, brandName = brand, mealTypeId = "dinner", mealName = "Dinner",
        quantity = qty, unit = unit, calories = kcal, protein = 30f, carbs = 40f, fat = 15f,
        entryDate = "2026-12-0${id.last()}", syncStatus = FoodEntry.SYNC_STATUS_SYNCED,
        createdAt = 1_800_000_000_000L - id.last().digitToInt() * 60_000L
    )

    /** Logged from the fridge, by family or the assistant: the entry's food was never in this library. */
    @Test fun aFoodOnlyInTheDiaryOpensAndSavingFixesEveryEntryOfIt() = runBlocking {
        db.foodEntryDao().insertEntries(
            listOf(
                entry("c1", "gone-chili", "Turkey Chili"), entry("c2", "gone-chili", "Turkey Chili", qty = 2f, kcal = 900f),
                entry("c3", null, "turkey chili"),                       // logged without a food at all
                entry("c4", null, "Turkey Chili", brand = "Can Co")       // another product with the same name
            )
        )
        val f = repo.loadFoodForEditing("gone-chili").getOrThrow()
        assertFalse(f.owned)
        assertEquals("Turkey Chili", f.name)
        assertEquals(450f, f.food!!.nutrients.calories)
        assertEquals(1f, f.food!!.nutrients.servingSize)
        assertEquals("bowl", f.food!!.nutrients.servingUnit)
        assertEquals(3, f.logged)

        val saved = repo.saveFoodEdit(f, "Turkey Chili", null, null, f.food!!.nutrients.copy(calories = 500f), updatePastEntries = true).getOrThrow()
        assertTrue(f.owned.not() && db.foodDao().getFoodById(saved.id) != null)
        val mine = db.foodEntryDao().getEntriesForFood(saved.id).associateBy { it.id }
        assertEquals(setOf("c1", "c2", "c3"), mine.keys)
        assertEquals(500f, mine.getValue("c1").calories, 0.01f)
        assertEquals(1000f, mine.getValue("c2").calories, 0.01f)
        assertEquals("Turkey Chili", mine.getValue("c3").foodName)
        val other = db.foodEntryDao().getEntriesNamed("Turkey Chili").single { it.id == "c4" }
        assertNull("a different brand is a different food", other.foodId)
        assertEquals(450f, other.calories)
    }

    @Test fun anEntryLoggedWithoutAFoodOpensByItsOwnId() = runBlocking {
        db.foodEntryDao().insertEntry(entry("s1", null, "Side Salad", kcal = 120f))
        val f = repo.loadFoodForEditing("s1").getOrThrow()
        assertEquals("Side Salad", f.name)
        assertEquals(1, f.logged)
    }

    /** The same food logged under an old id (a copy since replaced) opens as the library food and joins it. */
    @Test fun anOldIdOfALibraryFoodOpensThatFood() = runBlocking {
        db.foodEntryDao().insertEntry(entry("o1", "oats-old-copy", "Rolled Oats", brand = "Acme", qty = 40f, unit = "g", kcal = 140f))
        val f = repo.loadFoodForEditing("oats-old-copy").getOrThrow()
        assertTrue(f.owned)
        assertEquals("oats", f.local!!.id)
        assertEquals(2, f.logged)
        repo.saveFoodEdit(f, "Rolled Oats", "Acme", null, f.food!!.nutrients.copy(calories = 160f), updatePastEntries = true).getOrThrow()
        val entries = db.foodEntryDao().getEntriesForFood("oats").associateBy { it.id }
        assertEquals(setOf("e1", "o1"), entries.keys)
        assertEquals(160f, entries.getValue("o1").calories, 0.01f)
    }

    @Test fun nothingAnywhereSaysSo() = runBlocking {
        assertTrue(repo.loadFoodForEditing("nope").exceptionOrNull()!!.message!!.contains("isn't in your library"))
    }

    /** Other servings, more barcodes, notes, label details and a photo all stay with the food. */
    @Test fun everythingAboutAFoodIsSavedAndComesBack() = runBlocking {
        val f = repo.loadFoodForEditing("oats").getOrThrow()
        val photo = java.io.File.createTempFile("oats", ".jpg").apply { writeText("jpeg") }
        val form = FoodForm.from(f.food!!).copy(
            sugars = "1", sodium = "5",
            servings = listOf(com.bytelog.app.ui.viewmodel.ServingRow("cup", "80", "0.5")),
            extraBarcodes = listOf("0099887766554"), notes = "Steel-cut, from the co-op", imagePath = photo.absolutePath
        )
        assertNull(form.problem)
        assertEquals(300f, form.caloriesPer(form.servings.single())!!, 0.01f)   // 80 g at 150 kcal / 40 g
        repo.saveFoodEdit(f, form.name, form.brand, "", form.nutrients(), updatePastEntries = false, details = form.details()).getOrThrow()

        val stored = db.foodDao().getFoodById("oats")!!
        assertEquals(1f, stored.sugars)
        assertEquals(5f, stored.sodium)
        assertEquals(600f, stored.caloriesFor(2f, "cup"), 0.01f)   // household measure is used when logging
        assertEquals("oats", db.foodDao().getFoodByBarcode("0099887766554")!!.id)
        assertEquals(photo.absolutePath, stored.imagePath)

        val again = FoodForm.from(repo.loadFoodForEditing("oats").getOrThrow().food!!)
        assertEquals(listOf(com.bytelog.app.ui.viewmodel.ServingRow("cup", "80", "0.5")), again.servings)
        assertEquals(listOf("0099887766554"), again.extraBarcodes)
        assertEquals("Steel-cut, from the co-op", again.notes)
        assertEquals("1", again.sugars)

        // Removing the photo deletes its file
        val f2 = repo.loadFoodForEditing("oats").getOrThrow()
        repo.saveFoodEdit(f2, "Rolled Oats", "Acme", null, f2.food!!.nutrients, false, details = again.copy(imagePath = null).details()).getOrThrow()
        assertFalse(photo.exists())
    }

    @Test fun servingRowsAreChecked() {
        val ok = FoodForm(name = "Bread", servingSize = "100", servingUnit = "g", calories = "250")
        assertEquals("Each extra serving needs a name and an amount", ok.copy(servings = listOf(com.bytelog.app.ui.viewmodel.ServingRow("slice", ""))).problem)
        assertEquals("Two servings have the same name", ok.copy(servings = listOf(com.bytelog.app.ui.viewmodel.ServingRow("G", "5"))).problem)
        val slice = ok.copy(servings = listOf(com.bytelog.app.ui.viewmodel.ServingRow("slice", "30", "2")))
        assertNull(slice.problem)
        val h = slice.details().households.single()
        assertEquals(0.3f, h.perUnit, 0.0001f)
        assertEquals(2f, h.quantity)
    }

    @Test fun editorAddsAServingSize() {
        val vm = FoodEditorViewModel(repo, "oats")
        var finished: FoodItem? = null
        compose.setContent { ByteLogTheme(darkTheme = false) { FoodEditorScreen(vm, {}, { finished = it }) } }
        waitFor { !vm.state.value.loading }
        compose.onNodeWithText("+ cup").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Amount in one cup").performTextReplacement("80")
        compose.waitForIdle()
        compose.onNodeWithText("300 kcal each").assertExists()
        compose.onNodeWithContentDescription("Scan a barcode").assertExists()
        compose.onNodeWithContentDescription("Take a photo").assertExists()
        shot("food_editor_servings")
        compose.onNodeWithText("Save").performClick()
        waitFor { compose.waitForIdle(); finished != null }
        assertEquals(2f, runBlocking { db.foodDao().getFoodById("oats") }!!.servingRatio(1f, "cup"), 0.001f)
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
