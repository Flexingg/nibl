package com.bytelog.app.research

import com.bytelog.app.data.remote.ChatMessageInput
import com.bytelog.app.data.remote.ChatMessageOutput
import com.bytelog.app.data.remote.DiaryRemote
import com.bytelog.app.data.remote.FoodPhotoEstimateResult
import com.bytelog.app.data.remote.LabelScan
import com.bytelog.app.data.remote.PhotoMealEstimate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * The diary's AI features with the user's own model (Google Play build, no Sparky AI): meal and food photos, label
 * scans and plain questions go to the provider chosen in Settings > Research assistant, with the user's key. Without
 * one set up, each says how to set it up. Everything else is [base].
 */
class ByokDiaryAi(
    private val base: DiaryRemote,
    private val provider: suspend () -> LlmProvider?,
) : DiaryRemote by base {

    private suspend fun model(needsImages: Boolean): LlmProvider {
        val p = provider() ?: throw ProviderException(NOT_SET_UP)
        if (needsImages && !p.readsImages) throw ProviderException("${p.id.shortName} can't read photos. Choose Claude or Gemini in Settings > Research assistant.")
        return p
    }

    override suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String?): Result<PhotoMealEstimate> =
        runCatching { model(true) }.fold({ MealPhotoGuesser(it).estimate(images, note) }, { Result.failure(it) })

    override suspend fun estimateFoodPhoto(base64: String, mimeType: String, description: String?): Result<FoodPhotoEstimateResult> = runCatching {
        val p = model(true)
        val est = MealPhotoGuesser(p).estimate(listOf(clean(base64) to mimeType), description).getOrThrow()
        // One food: the whole photo, summed, per the estimated weight
        val items = est.items
        val grams = items.sumOf { it.grams.toDouble() }.toFloat()
        FoodPhotoEstimateResult(
            mealSummary = description?.takeIf { it.isNotBlank() } ?: est.summary,
            calories = items.sumOf { it.calories.toDouble() }.toFloat(),
            protein = items.sumOf { it.protein.toDouble() }.toFloat(),
            carbs = items.sumOf { it.carbs.toDouble() }.toFloat(),
            fat = items.sumOf { it.fat.toDouble() }.toFloat(),
            fiber = items.sumOf { it.fiber.toDouble() }.toFloat(),
            servingSize = if (grams > 0f) grams else 100f,
            servingUnit = "g",
        )
    }

    override suspend fun scanNutritionLabel(imageBase64: String, mimeType: String): Result<LabelScan> = runCatching {
        val p = model(true)
        val raw = p.lookAt(LABEL_INSTRUCTIONS, listOf(clean(imageBase64) to mimeType), LABEL_SCHEMA, ask = "Read this nutrition label.", maxTokens = 2000)
        val start = raw.indexOf('{'); val end = raw.lastIndexOf('}')
        (if (start >= 0 && end > start) LabelScan.parse(raw.substring(start, end + 1)) else null)
            ?: throw ProviderException("Couldn't read the nutrition facts on that label. Try a sharper, closer photo.")
    }

    override suspend fun sendChatMessage(messages: List<ChatMessageInput>, toolCategories: List<String>?): Result<ChatMessageOutput> = runCatching {
        val p = model(false)
        val last = messages.lastOrNull { it.role == "user" } ?: throw ProviderException("Nothing to ask.")
        val history = messages.dropLast(1).filter { it.content.isNotBlank() }.map { ChatTurn(it.role == "user", it.content) }
        val turn = p.newSession(CHAT_SYSTEM, history, last.content, emptyList()).next()
        ChatMessageOutput(content = turn.text.ifBlank { turn.notice ?: "" }, webSources = turn.sources)
    }

    private fun clean(b64: String) = if (b64.contains(",")) b64.substringAfter(",") else b64

    companion object {
        const val NOT_SET_UP = "AI needs your own key: set up a provider in Settings > Research assistant."

        private const val CHAT_SYSTEM =
            "You help with food logging and nutrition in a food and macro tracking app. Answer briefly and practically. " +
                "When asked for nutrition, give realistic values for one standard serving."

        private const val LABEL_INSTRUCTIONS =
            "You read packaged-food nutrition labels for a food-logging app. Copy what is printed for one serving; never guess a " +
                "number that isn't there (null instead). serving_size and serving_unit are the serving the numbers are for " +
                "(grams or ml when printed, e.g. 30 and \"g\"). Calories in kcal; protein, carbs, fat and fiber in grams. " +
                "name and brand from the package if visible. Reply with only the JSON object."

        private fun prop(vararg types: String) = buildJsonObject {
            put("type", if (types.size == 1) JsonPrimitive(types[0]) else JsonArray(types.map { JsonPrimitive(it) }))
        }

        private val LABEL_SCHEMA: JsonObject = buildJsonObject {
            val props = listOf(
                "name" to prop("string", "null"), "brand" to prop("string", "null"),
                "serving_size" to prop("number", "null"), "serving_unit" to prop("string", "null"),
                "calories" to prop("number", "null"), "protein" to prop("number", "null"), "carbs" to prop("number", "null"),
                "fat" to prop("number", "null"), "fiber" to prop("number", "null"),
            )
            put("type", JsonPrimitive("object"))
            put("properties", buildJsonObject { props.forEach { (k, v) -> put(k, v) } })
            put("required", buildJsonArray { props.forEach { add(JsonPrimitive(it.first)) } })
            put("additionalProperties", JsonPrimitive(false))
        }
    }
}
