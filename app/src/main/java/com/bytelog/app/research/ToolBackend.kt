package com.bytelog.app.research

import kotlinx.serialization.json.JsonObject

/** The assistant's tools for the user's own data: their food library, diary, goals and the rest. */
interface ToolBackend {
    suspend fun listTools(): Result<List<ToolSpec>>
    suspend fun call(name: String, args: JsonObject): Result<ToolOutput>

    /** What a change would do, in the user's terms (the food's name, amount and macros), for the approval card; null when unknown. */
    suspend fun describeChange(name: String, args: JsonObject): ChangeCard? = null

    /** Every card a change shows: one for most changes, one per food for a whole meal; null when unknown. */
    suspend fun describeChanges(name: String, args: JsonObject): List<ChangeCard>? = describeChange(name, args)?.let { listOf(it) }
}

data class ToolOutput(val text: String, val isError: Boolean)

/**
 * One change the assistant asks to make, as the approval dialog shows it: [verb] ("Log", "New food", "Delete"),
 * the food or thing it's about, its amount, where it goes and its nutrition.
 */
data class ChangeCard(
    val verb: String,
    val title: String,
    /** Brand and amount, e.g. "Trader Joe's · 2 balls (64 g)". */
    val detail: String? = null,
    /** Meal and day, e.g. "Lunch · today". */
    val where: String? = null,
    val calories: Float? = null,
    val protein: Float? = null,
    val carbs: Float? = null,
    val fat: Float? = null,
    /** Removes something. */
    val destructive: Boolean = false,
) {
    /** One line for notifications, the watch and the "what I did" note. */
    fun line(): String = listOfNotNull(
        "$verb: $title", detail, where, calories?.let { "${kotlin.math.round(it).toInt()} kcal" },
    ).joinToString(" · ")
}
