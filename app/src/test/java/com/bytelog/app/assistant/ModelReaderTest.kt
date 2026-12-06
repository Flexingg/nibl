package com.bytelog.app.assistant

import com.bytelog.app.assistant.ondevice.ModelPrompt
import com.bytelog.app.assistant.ondevice.ModelReader
import com.bytelog.app.assistant.ondevice.OnDeviceModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelReaderTest {

    private class Fake(val reply: String) : OnDeviceModel {
        var prompts = mutableListOf<String>()
        override suspend fun generate(prompt: String): String { prompts += prompt; return reply }
    }

    @Test fun readsTheModelsForm() {
        val msg = "for breakfast I grabbed a couple of eggs and some sourdough toast"
        val p = ModelPrompt.read(
            """Sure! ```json
            {"log":true,"meal":"breakfast","day":"today","items":[{"food":"Eggs","quantity":2,"unit":null},{"food":"sourdough toast","quantity":"1","unit":"slice"}]}
            ```""", msg
        )!!
        assertEquals("Breakfast", p.meal)
        assertEquals(listOf(ParsedItem(2.0, null, "eggs"), ParsedItem(1.0, "slice", "sourdough toast")), p.items)
    }

    @Test fun dropsFoodsTheUserNeverNamed() {
        val p = ModelPrompt.read("""{"log":true,"items":[{"food":"eggs","quantity":2},{"food":"bacon","quantity":3}]}""", "grabbed a couple eggs")!!
        assertEquals(listOf("eggs"), p.items.map { it.food })
        assertNull(ModelPrompt.read("""{"log":true,"items":[{"food":"bacon"}]}""", "grabbed a couple eggs"))
        assertNull(ModelPrompt.read("""{"log":false}""", "how much protein"))
        assertNull(ModelPrompt.read("I can't help with that", "x"))
        assertEquals(-1, ModelPrompt.read("""{"log":true,"day":"yesterday","items":[{"food":"pizza"}]}""", "pizza at the party yesterday")!!.dayOffset)
    }

    @Test fun rulesFirstThenTheModel() = runBlocking {
        val model = Fake("""{"log":true,"meal":"Lunch","items":[{"food":"burrito bowl","quantity":1}]}""")
        val reader = ModelReader({ model })
        // The rules read this one; the model isn't asked
        assertEquals("eggs", reader.read("I had 2 eggs")!!.items.single().food)
        assertTrue(model.prompts.isEmpty())
        // Looser wording goes to the model
        val p = reader.read("grabbed a burrito bowl at lunch")!!
        assertEquals("Lunch", p.meal)
        assertEquals(1, model.prompts.size)
        assertTrue(model.prompts.single().endsWith("Message: grabbed a burrito bowl at lunch\nJSON:"))
        // Questions never reach the model
        assertNull(reader.read("what should I have for lunch"))
        assertNull(reader.read("is a burrito bowl healthy"))
        assertEquals(1, model.prompts.size)
        // No model chosen: rules only
        assertNull(ModelReader({ null }).read("grabbed a burrito bowl at lunch"))
    }

    @Test fun aSlowOrBrokenModelFallsBack() = runBlocking {
        val broken = object : OnDeviceModel { override suspend fun generate(prompt: String): String = error("no memory") }
        assertNull(ModelReader({ broken }).read("grabbed a burrito bowl"))
        val slow = object : OnDeviceModel { override suspend fun generate(prompt: String): String { kotlinx.coroutines.delay(5_000); return "{}" } }
        assertNull(ModelReader({ slow }, timeoutMs = 50).read("grabbed a burrito bowl"))
    }
}
