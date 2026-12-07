package com.bytelog.app.assistant.ondevice

import com.bytelog.app.assistant.FoodMatcher
import com.bytelog.app.assistant.LogParser
import com.bytelog.app.assistant.ParsedItem
import com.bytelog.app.assistant.ParsedLog
import com.bytelog.app.assistant.RequestReader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A language model that runs on the phone. Nothing it reads leaves the phone. */
interface OnDeviceModel {
    /** The model's answer to [prompt]. */
    suspend fun generate(prompt: String): String
    /** Frees the model's memory; the next [generate] loads it again. */
    fun close() {}
}

/** Gemini Nano on phones that have it built in (Google Play build only). */
interface NanoSupport : OnDeviceModel {
    enum class Status { UNSUPPORTED, DOWNLOADABLE, DOWNLOADING, AVAILABLE }

    suspend fun status(): Status

    /** Fetches the model through the phone's system service. Emits a fraction done (or null when unknown). */
    fun download(): Flow<Float?>
}

/**
 * Asks a small model to fill in one form: does the message ask to log food, and which foods, how much, for which
 * meal. The model never supplies nutrition: the app finds each food among saved foods itself.
 */
object ModelPrompt {

    fun build(message: String): String = """
You read messages sent to a food diary app and reply with JSON only, no other text.
If the message says the user ate or drank something, or asks to log or add food, reply:
{"log":true,"meal":"Breakfast" or "Lunch" or "Dinner" or "Snacks" or null,"day":"today" or "yesterday","items":[{"food":"food name as the user wrote it","quantity":number or null,"unit":"unit or null"}]}
For anything else (a question, a change to an entry, a plan, a greeting) reply: {"log":false}

Message: for breakfast I grabbed a couple of eggs and some sourdough toast
JSON: {"log":true,"meal":"Breakfast","day":"today","items":[{"food":"eggs","quantity":2,"unit":null},{"food":"sourdough toast","quantity":null,"unit":null}]}
Message: how much protein do I have left
JSON: {"log":false}
Message: yesterday's dinner was 6 oz salmon with a cup of rice
JSON: {"log":true,"meal":"Dinner","day":"yesterday","items":[{"food":"salmon","quantity":6,"unit":"oz"},{"food":"rice","quantity":1,"unit":"cup"}]}
Message: change the rice to 2 cups
JSON: {"log":false}
Message: ${message.replace('\n', ' ').take(400)}
JSON:""".trimStart()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * The model's [reply] as a request to log food, or null when it says the message isn't one, or the reply makes no
     * sense. Foods must use the user's own words from [message], so the model can't add a food they never named.
     */
    fun read(reply: String, message: String): ParsedLog? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(reply.substring(start, end + 1)) as? JsonObject }.getOrNull() ?: return null
        if ((obj["log"] as? JsonPrimitive)?.booleanOrNull != true) return null
        val said = FoodMatcher.tokens(message).toSet()
        val items = (obj["items"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val food = (o["food"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase().orEmpty()
            val words = FoodMatcher.tokens(food)
            if (words.isEmpty() || words.any { it !in said }) return@mapNotNull null
            val q = (o["quantity"] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
                ?.takeIf { it > 0 && it < 1000 }
            val unit = (o["unit"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
                ?.takeIf { it.isNotEmpty() && it != "null" && it.length <= 20 }
            ParsedItem(q, unit, food)
        }
        if (items.isEmpty()) return null
        val meal = (obj["meal"] as? JsonPrimitive)?.contentOrNull?.trim()?.let { m ->
            listOf("Breakfast", "Lunch", "Dinner", "Snacks").firstOrNull { it.equals(m, true) || (m.equals("snack", true) && it == "Snacks") }
        }
        val day = if ((obj["day"] as? JsonPrimitive)?.contentOrNull.equals("yesterday", true)) -1 else 0
        return ParsedLog(items, meal, day)
    }

    private val questionStart = Regex(
        "^(?:what|what's|whats|how|why|when|where|which|who|should|can|could|is|are|does|do|did|will|would|show|tell|" +
            "find|search|look|plan|suggest|recommend|give|compare|explain|delete|remove|change|update|edit|move|undo|" +
            "make|create|set|hi|hello|hey|thanks|thank|analyze|estimate|help|check|review|build|calculate)\\b"
    )

    private val involvedKeyword = Regex(
        "\\b(?:calories|macros|protein|carbs|recipe|meal plan|diet|analyze|estimate|advice|recommend|suggest|" +
            "compare|healthier|restaurant|menu|workout|fasting|weight|weekly|trend|photo|picture|image|label)\\b"
    )

    /** Messages that are plainly not a quick food log, so they go straight to Claude without running the local model. */
    fun clearlyNotALog(message: String): Boolean {
        val t = message.trim().lowercase()
        return t.isEmpty() || t.contains('?') || t.contains('\n') || t.length > 140 ||
            questionStart.containsMatchIn(t) || involvedKeyword.containsMatchIn(t)
    }
}

/**
 * Reads requests with the rule parser first (instant), then, for longer or looser wording, with an on-phone model.
 * [model] is looked up each time, so changing the setting takes effect at once.
 */
class ModelReader(
    private val model: () -> OnDeviceModel?,
    private val timeoutMs: Long = 25_000,
) : RequestReader {
    override suspend fun read(text: String): ParsedLog? {
        LogParser.parse(text)?.let { return it }
        if (ModelPrompt.clearlyNotALog(text)) return null
        val m = model() ?: return null
        val reply = withTimeoutOrNull(timeoutMs) { runCatching { m.generate(ModelPrompt.build(text)) }.getOrNull() } ?: return null
        return ModelPrompt.read(reply, text)
    }
}
