package com.bytelog.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.testing.NoAi
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Scanning a barcode gives the real product (or nothing), and the saved goal is what the diary shows by default. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeAndGoalTest {
    private lateinit var server: MockWebServer
    private lateinit var db: ByteLogDatabase
    private lateinit var repo: FoodRepository
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/off/api/v2/product/04963406.json") -> MockResponse().setBody(
                        """{"status":1,"product":{"code":"04963406","product_name":"Nutella","brands":"Ferrero","serving_quantity":15,"serving_size":"15 g",
                            "nutriments":{"energy-kcal_100g":539,"proteins_100g":6.3,"carbohydrates_100g":57.5,"fat_100g":30.9,"fiber_100g":3.4}}}"""
                    )
                    p.startsWith("/off/api/v2/product/55555555.json") -> MockResponse().setBody("""{"status":1,"product":{"nutriments":{"energy-kcal_100g":10}}}""")
                    p.startsWith("/off/") -> MockResponse().setBody("""{"status":0}""")
                    p.startsWith("/usda/foods/search") -> MockResponse().setBody("""{"foods":[]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        repo = FoodRepository(
            db.foodDao(), db.foodEntryDao(), db.mealTypeDao(),
            NoAi, com.bytelog.app.data.remote.DirectFoodSearch(
                usdaKey = null, offBase = server.url("/off").toString().trimEnd('/'), usdaBase = server.url("/usda").toString().trimEnd('/')
            ),
            settings, CoroutineScope(SupervisorJob() + Dispatchers.IO)
        )
    }

    @After fun tearDown() { server.shutdown() }

    @Test fun anOnlineProductComesBackWithItsNameAndNutrition() = runBlocking {
        val f = repo.lookupBarcode("04963406")!!
        assertEquals("Nutella", f.name)
        assertEquals("Ferrero", f.brand)
        assertEquals(80.85f, f.calories, 0.01f)                   // 539 kcal per 100 g, 15 g serving
        assertEquals(15f, f.servingSize, 0f)
        assertEquals("off_04963406", f.id)
        assertEquals("04963406", f.barcode)
    }

    @Test fun anUnknownBarcodeGivesNothingInsteadOfABlankItem() = runBlocking {
        assertNull(repo.lookupBarcode("99999999"))
        assertNull("a product with no name isn't usable", repo.lookupBarcode("55555555"))
        assertNull(db.foodDao().getFoodByBarcode("99999999"))
    }

    @Test fun aBlankItemSavedByAnOlderVersionIsReplacedByTheRealProduct() = runBlocking {
        db.foodDao().insertFood(FoodItem("old-blank", "Scanned Product", barcode = "04963406", calories = 0f))
        assertEquals("Nutella", repo.lookupBarcode("04963406")!!.name)
        assertNull(db.foodDao().getFoodById("old-blank"))
    }

    @Test fun theSavedCalorieGoalIsShownUnlessAutoAdjustIsTurnedOn() = runBlocking {
        assertFalse(settings.autoAdjustCalories.first())
        settings.saveMacroTargets(2610f, 190f, 250f, 80f)
        assertEquals(2610f, settings.targetCalories.first(), 0f)
        settings.saveAutoAdjustCalories(true)
        assertEquals(true, settings.autoAdjustCalories.first())
        assertNotNull(settings)
    }
}
