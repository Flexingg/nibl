package com.bytelog.app.assistant

import com.bytelog.app.recipes.UnitConverter

/** One food the user named: "2 cups of rice" is 2.0, "cup", "rice". A null quantity means none was given. */
data class ParsedItem(val quantity: Double?, val unit: String?, val food: String)

/**
 * A request to log food, read on the phone. [meal] is a meal name ("Breakfast") when the user named one; [dayOffset]
 * is 0 for today and -1 for yesterday.
 */
data class ParsedLog(val items: List<ParsedItem>, val meal: String? = null, val dayOffset: Int = 0)

/**
 * Reads plain logging requests ("I had 2 eggs and a slice of toast for breakfast", "log 200g chicken") without any
 * AI. Anything that isn't clearly a request to log food (a question, an edit, a plan) reads as null and goes to the
 * assistant.
 */
object LogParser {

    private val politePrefix = Regex("^(?:(?:ok(?:ay)?|hey|please|pls|so|also|and)[,\\s]+)*(?:(?:can|could|would) you\\s+)?(?:please\\s+)?")
    private val verb = Regex("^(?:i\\s+(?:just\\s+|also\\s+)?|i'm\\s+(?:just\\s+)?|i've\\s+(?:just\\s+)?|i have\\s+|just\\s+)?(?:log(?:ged)?|add(?:ed)?|ate|eaten|eat|had|have|having|drank|drink|drinking|track|record)\\b\\s*(?:me\\s+|in\\s+)?")
    private val notALog = Regex("^(?:i|you|we|it|that|this|those|these|them|to|been|any|anything|everything|nothing|enough|left|more|my\\s+(?:weight|water|goal))\\b")

    private val mealWords = mapOf(
        "breakfast" to "Breakfast", "brunch" to "Breakfast", "lunch" to "Lunch", "dinner" to "Dinner",
        "supper" to "Dinner", "snack" to "Snacks", "snacks" to "Snacks", "dessert" to "Snacks",
    )
    private val mealPhrase = Regex("\\b(?:for|at|with|during|as|in)\\s+(?:my\\s+|a\\s+|an\\s+|the\\s+)?(breakfast|brunch|lunch|dinner|supper|snacks?|dessert)\\b")
    private val mealLead = Regex("^(breakfast|brunch|lunch|dinner|supper|snacks?|dessert)\\s*[:\\-–]\\s*")

    private val numberWords = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0,
        "twelve" to 12.0, "half" to 0.5, "dozen" to 12.0, "couple" to 2.0, "quarter" to 0.25,
    )
    private val unicodeFractions = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3, '⅛' to 0.125)

    /** Unit words that aren't weights or volumes but still say how much. */
    private val countWords = UnitConverter.countUnits - setOf("egg", "eggs", "whole") + setOf(
        "scoop", "scoops", "bowl", "bowls", "glass", "glasses", "bar", "bars", "pack", "packs", "mug", "mugs",
        "plate", "plates", "shot", "shots", "tub", "tubs", "pouch", "pouches", "carton", "cartons",
    )

    private val pronouns = setOf("it", "them", "that", "this", "those", "these", "all", "everything", "same", "the same", "them all", "it all")

    /** The request read into foods, or null when it isn't a plain request to log food. */
    fun parse(input: String): ParsedLog? {
        var t = input.trim().lowercase().replace('’', '\'')
        if (t.isEmpty() || t.contains('?') || t.length > 300) return null
        t = t.trimEnd('.', '!', ' ')

        var meal: String? = null
        var day = 0
        mealLead.find(t)?.let { m -> meal = mealWords[m.groupValues[1]]; t = t.substring(m.range.last + 1) }
        t = t.replace(Regex("^for\\s+(breakfast|brunch|lunch|dinner|supper|snacks?|dessert)\\b[,\\s]*")) { m ->
            meal = mealWords[m.groupValues[1]]; ""
        }
        t = t.replace(Regex("^(yesterday|today)\\b[,\\s]*")) { m -> if (m.groupValues[1] == "yesterday") day = -1; "" }

        t = t.replace(politePrefix, "")
        val v = verb.find(t)
        val hasVerb = v != null
        if (v != null) t = t.substring(v.range.last + 1)
        if (notALog.containsMatchIn(t)) return null
        // Without a verb it has to start with an amount ("2 eggs"), so "make that 2 servings" isn't a log
        if (!hasVerb && (!startsWithAmount(t) || t.startsWith("a ") || t.startsWith("an "))) return null

        mealPhrase.find(t)?.let { m -> meal = mealWords[m.groupValues[1]]; t = t.removeRange(m.range) }
        when {
            Regex("\\blast night\\b").containsMatchIn(t) -> { day = -1; if (meal == null) meal = "Dinner" }
            Regex("\\byesterday\\b").containsMatchIn(t) -> day = -1
        }
        if (meal == null) {
            if (Regex("\\bthis morning\\b").containsMatchIn(t)) meal = "Breakfast"
            else if (Regex("\\btonight\\b").containsMatchIn(t)) meal = "Dinner"
        }
        t = t.replace(Regex("\\b(?:last night|yesterday|today|this morning|tonight|just now|earlier|please|thanks|thank you)\\b"), " ")
        t = t.replace(Regex("\\s+"), " ").trim().trim(',', ' ')
        if (t.isEmpty()) return null

        val items = segments(t).map { parseItem(it) ?: return null }
        if (items.isEmpty()) return null
        // Without a verb ("2 eggs"), every food needs an amount, so "chicken recipes" isn't read as a log
        if (!hasVerb && items.any { it.quantity == null }) return null
        return ParsedLog(items, meal, day)
    }

    /** The parts of a list of foods: commas and "plus" always split, "and" only before a new amount. */
    private fun segments(t: String): List<String> =
        t.split(Regex("\\s*(?:,|;|\\bplus\\b|&|\\band then\\b|\\bthen\\b)\\s*"))
            .flatMap { part -> splitOnAnd(part.trim()) }
            .map { it.trim().removePrefix("and ").trim() }
            .filter { it.isNotEmpty() }

    private fun splitOnAnd(part: String): List<String> {
        val pieces = part.split(Regex("\\s+(?:and|with)\\s+"))
        if (pieces.size == 1) return pieces
        val out = mutableListOf(pieces.first())
        for (p in pieces.drop(1)) {
            if (startsWithAmount(p)) out += p else out[out.lastIndex] = out.last() + " and " + p
        }
        return out
    }

    private fun startsWithAmount(s: String): Boolean = readAmount(s.split(' ')) != null

    /** "and" or "with" inside one item ("eggs and toast", "oatmeal with berries") as separate items, if any. */
    fun splitCompound(item: ParsedItem): List<ParsedItem>? {
        val parts = item.food.split(Regex("\\s+(?:and|with)\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        return parts.mapIndexed { i, p ->
            if (i == 0) item.copy(food = cleanName(p)) else parseItem(p) ?: ParsedItem(null, null, cleanName(p))
        }.filter { it.food.isNotEmpty() }
    }

    /** One food with its amount. Null when it names no food. */
    fun parseItem(segment: String): ParsedItem? {
        var words = segment.trim().replace(Regex("(\\d)([a-z])")) { m ->
            // "200g" -> "200 g", but keep "1st"/"2nd"
            if (m.value.endsWith("s") || m.value.endsWith("n") || m.value.endsWith("r")) m.value else "${m.groupValues[1]} ${m.groupValues[2]}"
        }.split(' ').filter { it.isNotBlank() }
        var quantity: Double? = null
        var unit: String? = null

        readAmount(words)?.let { (q, used) -> quantity = q; words = words.drop(used) }
        if (quantity != null) {
            readUnit(words)?.let { (u, used) -> unit = u; words = words.drop(used) }
            if (words.firstOrNull() == "of") words = words.drop(1)
        } else {
            // "chicken 200 g", "rice, 1 cup"
            val n = words.size
            if (n >= 3) {
                val tailAmount = readAmount(words.takeLast(2))
                val tailUnit = readUnit(words.takeLast(1))
                if (tailAmount != null && tailAmount.second == 1 && tailUnit != null) {
                    quantity = tailAmount.first; unit = tailUnit.first; words = words.dropLast(2)
                }
            }
        }
        val food = cleanName(words.joinToString(" "))
        if (food.isEmpty() || food in pronouns || food.all { it.isDigit() || it == '.' }) return null
        return ParsedItem(quantity, unit, food)
    }

    private fun cleanName(s: String): String =
        s.replace(Regex("^(?:(?:some|of|the|my|a|an|more)\\s+)+"), "").replace(Regex("\\s+"), " ").trim().trim(',', '.', ' ')

    /** An amount at the start of [words] and how many words it took. */
    private fun readAmount(words: List<String>): Pair<Double, Int>? {
        val w0 = words.getOrNull(0) ?: return null
        val w1 = words.getOrNull(1)
        val w2 = words.getOrNull(2)
        // "half a", "a half", "a couple of", "a dozen", "one and a half"
        if (w0 == "half" && (w1 == "a" || w1 == "an")) return 0.5 to 2
        if ((w0 == "a" || w0 == "an") && w1 == "half") return 0.5 to 2
        if ((w0 == "a" || w0 == "an") && w1 == "quarter") return 0.25 to 2
        if ((w0 == "a" || w0 == "an") && (w1 == "couple" || w1 == "dozen")) return numberWords.getValue(w1) to (if (words.getOrNull(2) == "of") 3 else 2)
        if (w0 == "couple" && w1 == "of") return 2.0 to 2
        val first = number(w0) ?: return null
        // "1 1/2", "one and a half"
        if (w1 != null) {
            val frac = number(w1)
            if (frac != null && frac < 1 && w1.contains('/')) return first + frac to 2
            if (w1 == "and" && w2 == "a" && words.getOrNull(3) == "half") return first + 0.5 to 4
        }
        if (w0 == "half" && w1 == "of") return 0.5 to 2
        return first to 1
    }

    private fun number(w: String): Double? {
        numberWords[w]?.let { return it }
        if (w.length == 1) unicodeFractions[w[0]]?.let { return it }
        if (w.length == 2 && w[0].isDigit()) unicodeFractions[w[1]]?.let { return w[0].digitToInt() + it }
        Regex("^(\\d+)/(\\d+)$").find(w)?.let { m ->
            val d = m.groupValues[2].toDouble(); if (d > 0) return m.groupValues[1].toDouble() / d
        }
        return w.toDoubleOrNull()?.takeIf { it > 0 && it < 100_000 }
    }

    /** A unit at the start of [words] ("fl oz", "cups", "slices") and how many words it took. */
    private fun readUnit(words: List<String>): Pair<String, Int>? {
        val two = words.take(2).joinToString(" ").trimEnd('.')
        if (words.size >= 2 && UnitConverter.canonical(two) != null) return two to 2
        val one = words.firstOrNull()?.trimEnd('.') ?: return null
        if (UnitConverter.canonical(one) != null || one in countWords) {
            // "a large coffee" keeps "large"; but "1 can" alone ("1 can") is no food, handled by the caller
            return one to 1
        }
        return null
    }
}
