package com.bytelog.app.assistant

import com.bytelog.app.data.local.model.FoodItem
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * What the phone made of a logging request: the foods it found, and what it couldn't (those go to the AI assistant).
 */
data class QuickLogPlan(
    val meal: String,
    val date: LocalDate,
    val matches: List<FoodMatch>,
    /** Foods the user named that no saved food answers. */
    val misses: List<ParsedItem>,
) {
    /** Everything was found: the phone can log it without the AI. */
    val complete: Boolean get() = misses.isEmpty() && matches.isNotEmpty()

    fun line(m: FoodMatch): String {
        val amt = m.amount
        val amount = if (amt == amt.roundToInt().toDouble()) amt.roundToInt().toString() else "%.1f".format(amt)
        val what = listOfNotNull(m.food.name, m.food.brand?.takeIf { it.isNotBlank() }).joinToString(", ")
        return "$what · $amount ${m.food.servingUnit} · ${m.calories.roundToInt()} kcal"
    }

    /** A note for the AI assistant: what was already found, so it doesn't look those up again. */
    fun noteForAssistant(): String = buildString {
        append("[Found on the phone, not shown to the user. Meal: $meal, date: $date.")
        if (matches.isNotEmpty()) {
            append(" Saved foods that match: ")
            append(matches.joinToString("; ") { "\"${it.item.food}\" = food_id ${it.food.id} (${it.food.name}), ${"%.2f".format(it.servings)} servings" })
            append(".")
        }
        if (misses.isNotEmpty()) append(" No saved food for: " + misses.joinToString(", ") { "\"${it.food}\"" } + ".")
        append("]")
    }
}

/** Reads a request into a [ParsedLog]: the rule parser, or an on-phone model. */
fun interface RequestReader {
    suspend fun read(text: String): ParsedLog?
}

/**
 * Handles plain logging requests on the phone: reads them, finds each food among saved foods, and works out the
 * amount. Asks [candidates] for foods whose name has any of the given words.
 */
class QuickLogRouter(
    private val candidates: suspend (List<String>) -> List<FoodItem>,
    private val reader: RequestReader = RequestReader { LogParser.parse(it) },
) {
    /** The plan for [text], or null when it isn't a plain request to log food. */
    suspend fun plan(text: String, today: LocalDate, now: LocalTime): QuickLogPlan? {
        // Voice and launcher shortcuts can commit directly to self. Hand recipient phrases to chat.
        if (FamilyRequest.read(text) != null) return null
        val parsed = reader.read(text) ?: return null
        val matches = mutableListOf<FoodMatch>()
        val misses = mutableListOf<ParsedItem>()
        for (item in parsed.items) {
            val whole = match(item)
            if (whole != null) { matches += whole; continue }
            // "eggs and toast", "oatmeal with blueberries": each part on its own
            val parts = LogParser.splitCompound(item)
            if (parts != null) {
                parts.forEach { p -> match(p)?.let { matches += it } ?: run { misses += p } }
            } else misses += item
        }
        val meal = parsed.meal ?: com.bytelog.app.data.repository.ChatRepository.mealAt(now)
        return QuickLogPlan(meal, today.plusDays(parsed.dayOffset.toLong()), matches, misses)
    }

    private suspend fun match(item: ParsedItem): FoodMatch? {
        val words = FoodMatcher.searchWords(item.food)
        if (words.isEmpty()) return null
        val found = candidates(words)
        val food = FoodMatcher.best(item.food, found) ?: return null
        val servings = FoodMatcher.servings(food, item.quantity, item.unit, item.food) ?: return null
        if (!servings.isFinite() || servings <= 0 || servings > 50) return null
        return FoodMatch(item, food, servings)
    }
}
