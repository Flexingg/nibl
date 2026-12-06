package com.bytelog.app.ui.components

/**
 * What the assistant did, as a few short chips under its answer: tools grouped by what they did ("Logged food ×4"),
 * changes first, then what it only looked at.
 */
object ChatToolChips {
    data class Chip(val label: String, val count: Int, val wrote: Boolean)

    private val reads = listOf("search", "lookup", "list", "get", "find", "read", "check", "summary", "history", "calculate", "preview", "estimate")

    /** [tools] are names as the chat keeps them: "tool" or "tool#action". */
    fun summarize(tools: List<String>): List<Chip> {
        val labelled = tools.filter { it.isNotBlank() }.map { label(it) }
        return labelled.groupBy { it }.map { (k, v) -> Chip(k.first, v.size, k.second) }
            .sortedBy { if (it.wrote) 0 else 1 }
    }

    /** A tool's chip label and whether it changed something. */
    fun label(raw: String): Pair<String, Boolean> {
        val name = raw.substringBefore('#')
        val action = raw.substringAfter('#', "").lowercase()
        return labelFor(name.lowercase(), action)
    }

    private fun labelFor(name: String, action: String): Pair<String, Boolean> {
        if (action.isNotEmpty()) {
            return when {
                action in setOf("log_food", "log_external_food", "log_meal") -> "Logged food" to true
                action == "log_water" -> "Logged water" to true
                action == "update_entry" -> "Edited an entry" to true
                action == "delete_entry" -> "Deleted an entry" to true
                action == "create_food" -> "Created a food" to true
                action == "delete_food" -> "Deleted a food" to true
                action.startsWith("set_food") || action == "update_food_variant" -> "Edited a food" to true
                action == "copy_from_yesterday" -> "Copied meals" to true
                action == "save_as_meal_template" -> "Saved a meal" to true
                reads.any { action.startsWith(it) || action.contains("_$it") } -> readLabel(name) to false
                else -> action.replace('_', ' ').replaceFirstChar { it.uppercase() } to true
            }
        }
        return when {
            reads.any { name.startsWith("salt_$it") } || name.startsWith("salt_get_") -> readLabel(name) to false
            name.contains("checkin") || name.contains("weight") || name.contains("measurement") -> "Updated check-in" to true
            name.contains("exercise") || name.contains("workout") -> "Logged exercise" to true
            name.contains("goal") -> "Updated goals" to true
            name.contains("water") -> "Logged water" to true
            name.contains("food") || name.contains("meal") || name.contains("diary") -> "Logged food" to true
            name.contains("report") -> "Checked reports" to false
            else -> name.removePrefix("salt_").replace('_', ' ').replaceFirstChar { it.uppercase() } to true
        }
    }

    private fun readLabel(name: String) = when {
        name.contains("food") || name.contains("meal") || name.contains("diary") -> "Checked foods"
        name.contains("exercise") -> "Checked exercise"
        name.contains("goal") -> "Checked goals"
        name.contains("report") -> "Checked reports"
        name.contains("checkin") || name.contains("weight") -> "Checked check-ins"
        else -> "Checked your data"
    }
}
