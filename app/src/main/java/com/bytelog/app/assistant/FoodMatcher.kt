package com.bytelog.app.assistant

import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.recipes.HouseholdServings
import com.bytelog.app.recipes.IngredientDensities
import com.bytelog.app.recipes.UnitConverter
import kotlin.math.ln

/** A food on the phone that answers what the user named, and how many of its servings they meant. */
data class FoodMatch(val item: ParsedItem, val food: FoodItem, val servings: Double) {
    val calories: Double get() = food.calories * servings
    val amount: Double get() = food.servingSize * servings

    /**
     * The amount in the user's own unit when the food understands it ("2 slices", "6 oz", "2 large"), otherwise in
     * the food's serving unit.
     */
    fun portion(): Pair<Float, String> {
        val q = (item.quantity ?: 1.0).toFloat()
        val named = item.unit ?: HouseholdServings.find(food, item.food.trim().split(' ').last())?.unit
        if (named != null && named.lowercase() !in setOf("serving", "servings", "portion", "portions")) {
            val ratio = food.servingRatio(q, named).toDouble()
            if (kotlin.math.abs(ratio - servings) <= 0.01 * servings.coerceAtLeast(0.01)) return q to named
        }
        return (servings * food.servingSize).toFloat() to food.servingUnit
    }
}

/**
 * Finds what the user named among the foods saved on the phone (ones they've logged, made or saved), and only
 * answers when one food is clearly the one: every word they used is in its name, and no other food fits about as
 * well. Nutrition always comes from the saved food, never from a guess.
 */
object FoodMatcher {

    private val stop = setOf("of", "the", "a", "an", "and", "with", "some", "my", "in", "on", "for", "to")
    /** Words in a food's name that don't make it a different food. */
    private val neutral = setOf(
        "raw", "cooked", "whole", "fresh", "large", "medium", "small", "plain", "regular", "original", "generic",
        "homemade", "prepared", "boneless", "skinless", "ns", "nfs", "as", "to", "ingredient", "unsalted", "salted",
    )

    fun stem(w: String): String = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("oes") || w.endsWith("sses")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    fun tokens(s: String?): List<String> =
        s.orEmpty().lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in stop }.map(::stem)

    /** The longest words of [query], to fetch candidate foods with. */
    fun searchWords(query: String): List<String> =
        // "berry" has to find "blueberries" too
        tokens(query).sortedByDescending { it.length }.take(3).map { if (it.length > 4 && it.endsWith("y")) it.dropLast(1) else it }

    private fun fits(q: String, n: String) = q == n || (q.length >= 4 && n.startsWith(q)) || (n.length >= 4 && q.startsWith(n))

    data class Scored(val food: FoodItem, val score: Double, val extras: Int)

    /** [candidates] that contain every word of [query], best first. */
    fun rank(query: String, candidates: List<FoodItem>): List<Scored> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val qJoined = q.joinToString(" ")
        return candidates.distinctBy { it.id }.mapNotNull { food ->
            val name = tokens(food.name)
            val brand = tokens(food.brand)
            if (!q.all { w -> name.any { fits(w, it) } || brand.any { fits(w, it) } }) return@mapNotNull null
            val extras = name.count { n -> n !in neutral && q.none { fits(it, n) } }
            var score = 1.0 - 0.12 * extras + 0.08 * ln(1.0 + food.useCount) + (if (food.isFavorite) 0.1 else 0.0)
            if (name.joinToString(" ") == qJoined) score += 0.5
            Scored(food, score, extras)
        }.sortedByDescending { it.score }
    }

    /**
     * Returns the food only when it is an exact or very close match (at most [MAX_EXTRAS] extra
     * non-neutral word, score >= [MIN_SCORE], and clearly ahead of the runner-up by [MARGIN]).
     * Otherwise returns null so the request is immediately passed to Claude with all its tools.
     */
    fun best(query: String, candidates: List<FoodItem>): FoodItem? {
        val ranked = rank(query, candidates)
        val top = ranked.firstOrNull() ?: return null
        if (top.extras > MAX_EXTRAS || top.score < MIN_SCORE) return null
        val second = ranked.getOrNull(1) ?: return top.food
        return top.food.takeIf { top.score - second.score >= MARGIN }
    }

    const val MAX_EXTRAS = 1
    const val MIN_SCORE = 0.85
    const val MARGIN = 0.20

    /**
     * How many of [food]'s servings "[quantity] [unit] [named]" is, or null when the amount can't be worked out
     * (a weight for a food measured by volume with no density, or a bare count of a per-100 g food).
     */
    fun servings(food: FoodItem, quantity: Double?, unit: String?, named: String): Double? {
        val n = quantity ?: 1.0
        if (food.servingSize <= 0f) return null
        val servingUnit = food.servingUnit.trim().lowercase()
        if (unit == null) {
            // "3 cookies" of a food whose serving is "2 cookie"; "2 eggs" of an egg with a "large" piece
            val last = named.trim().split(' ').last()
            if (HouseholdServings.singular(last) == HouseholdServings.singular(servingUnit)) return n / food.servingSize
            HouseholdServings.find(food, last)?.let { return n * it.perUnit }
            if (!HouseholdServings.isPer100(food)) return n
            HouseholdServings.forFood(food).firstOrNull()?.let { return n * it.perUnit }
            HouseholdServings.usualPortion(food)?.let { (q, u) -> return ratio(food, q * n, u) }
            return null
        }
        val u = unit.trim().lowercase()
        if (u == "serving" || u == "servings" || u == "portion" || u == "portions") return n
        if (HouseholdServings.singular(u) == HouseholdServings.singular(servingUnit)) return n / food.servingSize
        HouseholdServings.find(food, u)?.let { return n * it.perUnit }
        return ratio(food, n, u)
    }

    private fun ratio(food: FoodItem, quantity: Double, unit: String): Double? {
        val converted = UnitConverter.convert(quantity, unit, food.servingUnit, IngredientDensities.lookup(food.name)) ?: return null
        return (converted / food.servingSize).takeIf { it.isFinite() && it > 0 }
    }
}
