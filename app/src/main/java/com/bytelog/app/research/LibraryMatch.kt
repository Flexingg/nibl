package com.bytelog.app.research

import com.bytelog.app.assistant.FoodMatcher
import kotlin.math.ln

/**
 * Word-based matching for the assistant over everything the user has saved: foods they made, products they kept from
 * search, recipes and meal templates. Looser than [FoodMatcher.best] (which has to be sure enough to log without
 * asking): here the assistant sees every close name, so "chicken burrito bowl" still finds the saved "Burrito Bowl"
 * instead of making a new food.
 */
object LibraryMatch {

    data class Hit<T>(val item: T, val score: Double, val exact: Boolean)

    private fun fits(q: String, n: String) =
        q == n || (q.length >= 4 && n.startsWith(q)) || (n.length >= 4 && q.startsWith(n))

    /** Same words in any order, ignoring plurals, case, punctuation and filler words ("Eggs, scrambled" = "scrambled egg"). */
    fun sameName(a: String, b: String): Boolean {
        val x = FoodMatcher.tokens(a).sorted()
        val y = FoodMatcher.tokens(b).sorted()
        return x.isNotEmpty() && x == y
    }

    /**
     * [items] that share at least half of [query]'s words (all of them for a one- or two-word query, bar one), best
     * first. [name] and [brand] read an item's text; [useCount] and [favorite] lift what the user eats often.
     */
    fun <T> rank(
        query: String,
        items: List<T>,
        name: (T) -> String,
        brand: (T) -> String? = { null },
        useCount: (T) -> Int = { 0 },
        favorite: (T) -> Boolean = { false },
    ): List<Hit<T>> {
        val q = FoodMatcher.tokens(query).distinct()
        if (q.isEmpty()) return emptyList()
        val need = when (q.size) { 1 -> 1; 2 -> 1; else -> (q.size + 1) / 2 }
        return items.mapNotNull { item ->
            val n = FoodMatcher.tokens(name(item))
            val b = FoodMatcher.tokens(brand(item))
            val matched = q.count { w -> n.any { fits(w, it) } || b.any { fits(w, it) } }
            if (matched < need) return@mapNotNull null
            val extras = n.count { t -> q.none { fits(it, t) } }
            val exact = sameName(query, name(item))
            var score = matched.toDouble() / q.size - 0.05 * extras + 0.06 * ln(1.0 + useCount(item)) +
                (if (favorite(item)) 0.08 else 0.0)
            if (exact) score += 1.0
            Hit(item, score, exact)
        }.sortedByDescending { it.score }
    }
}
