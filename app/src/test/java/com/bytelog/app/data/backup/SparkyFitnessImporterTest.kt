package com.bytelog.app.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.data.local.db.ByteLogDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkyFitnessImporterTest {
    private lateinit var db: ByteLogDatabase

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, ByteLogDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close() }

    @Test fun importsSparkyRecipesAndFoodsAndSkipsDuplicates() = runBlocking {
        val raw = """
            {
              "foods": [
                {"id": "sf-1", "name": "Chicken Breast", "brand": "Kirkland", "serving_size": 100, "serving_unit": "g", "calories": 165, "protein": 31, "carbs": 0, "fat": 3.6}
              ],
              "recipes": [
                {
                  "id": "rec-001",
                  "name": "Crockpot Salsa Chicken",
                  "description": "Easy high-protein shred",
                  "servings": 4,
                  "prep_time": 10,
                  "cook_time": 240,
                  "instructions": "1. Add chicken and salsa to slow cooker.\n2. Cook on low for 4 hours and shred.",
                  "ingredients": [
                    {"name": "Chicken Breast", "brand": "Kirkland", "quantity": 6, "unit": "100g", "calories": 990, "protein": 186, "carbs": 0, "fat": 21.6},
                    {"name": "Chunky Salsa", "quantity": 2, "unit": "cup", "calories": 160, "protein": 4, "carbs": 36, "fat": 0}
                  ]
                }
              ]
            }
        """.trimIndent()

        val summary = SparkyFitnessImporter.importJson(raw, db)
        assertEquals(1, summary.recipesImported)
        assertEquals(2, summary.foodsImported) // Chicken Breast + auto-created Chunky Salsa
        assertEquals(0, summary.skippedDuplicates)

        val templates = db.mealTemplateDao().getAllTemplates().first()
        assertEquals(1, templates.size)
        val rec = templates.single()
        assertEquals("Crockpot Salsa Chicken", rec.name)
        assertEquals(4f, rec.totalServings, 0.01f)
        assertEquals(1150f, rec.calories, 0.5f)
        assertEquals(190f, rec.protein, 0.5f)

        val details = db.recipeDetailsDao().get(rec.id)
        assertNotNull(details)
        assertEquals(10, details!!.prepTimeMinutes)
        assertEquals(240, details.cookTimeMinutes)
        assertTrue(details.stepsJson.contains("slow cooker"))

        // Re-importing the same file skips duplicates
        val again = SparkyFitnessImporter.importJson(raw, db)
        assertEquals(0, again.recipesImported)
        assertEquals(0, again.foodsImported)
        assertEquals(2, again.skippedDuplicates)
    }

    @Test fun pullsFoodsAndMealsFromSparkyServerApi() = runBlocking {
        val server = okhttp3.mockwebserver.MockWebServer()
        server.start()
        try {
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setBody(
                    """{"foods":[{"id":"f1","name":"Egg Whites","serving_size":100,"serving_unit":"g","calories":52,"protein":11,"carbs":0.7,"fat":0.2}]}"""
                )
            )
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setBody(
                    """{"meals":[{"id":"m1","name":"Egg White Scramble","servings":2,"ingredients":[{"name":"Egg Whites","quantity":3,"unit":"100g","calories":156,"protein":33,"carbs":2.1,"fat":0.6}]}]}"""
                )
            )
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(404))

            val res = SparkyFitnessImporter.importFromServer(
                baseUrl = server.url("").toString().trimEnd('/'),
                apiKey = "sparky-secret-key-123",
                db = db,
            )
            assertEquals(1, res.recipesImported)
            assertEquals(1, res.foodsImported)

            val firstReq = server.takeRequest()
            assertEquals("sparky-secret-key-123", firstReq.getHeader("X-API-Key"))
            assertTrue(firstReq.path!!.startsWith("/api/foods/foods-paginated"))
        } finally {
            server.shutdown()
        }
    }
}
