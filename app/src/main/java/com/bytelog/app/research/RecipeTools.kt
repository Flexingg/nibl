package com.bytelog.app.research

import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.repository.RecipeDraft
import com.bytelog.app.data.repository.RecipeRepository
import com.bytelog.app.recipes.HouseholdServings
import com.bytelog.app.recipes.ImportedRecipe
import com.bytelog.app.recipes.IngredientDensities
import com.bytelog.app.recipes.IngredientLineParser
import com.bytelog.app.recipes.IngredientMatch
import com.bytelog.app.recipes.MatchSource
import com.bytelog.app.recipes.PantryStaples
import com.bytelog.app.recipes.RecipeStep
import com.bytelog.app.recipes.RecipeTextParser
import com.bytelog.app.recipes.UnitConverter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the recipe tools need from the app: reading recipes, matching ingredients, foods by id, saving, the pantry. */
interface RecipeBackend {
    suspend fun read(url: String): Result<ImportedRecipe>
    suspend fun match(lines: List<String>): List<IngredientMatch>
    suspend fun food(id: String): FoodItem?
    suspend fun save(draft: RecipeDraft): Result<String>
    suspend fun pantryCheck(names: List<String>, missingWanted: Int): List<Pair<String, FoodItem?>>
}

/** The app's recipe pipeline, the same one the "Import recipe" screen uses. */
class RepositoryRecipeBackend(private val repo: RecipeRepository) : RecipeBackend {
    override suspend fun read(url: String) = repo.fetchRecipe(url)
    override suspend fun match(lines: List<String>) = repo.matchIngredients(lines)
    override suspend fun food(id: String) = repo.foodById(id)
    override suspend fun save(draft: RecipeDraft) = repo.saveRecipe(draft)
    override suspend fun pantryCheck(names: List<String>, missingWanted: Int) = repo.pantryCheck(names, missingWanted)
}

/**
 * The assistant's recipe builder and pantry builder.
 *
 * - `read_recipe`: a recipe from a web page (or pasted text), with every ingredient line matched against the user's
 *   foods, so the assistant sees what's there and what's missing.
 * - `check_recipe`: works out a recipe's totals from the foods chosen, per ingredient and per serving, flags amounts
 *   that can't be converted, and compares with the nutrition the site printed. Changes nothing.
 * - `save_recipe`: saves it as a recipe (a Salt meal, directions kept) and remembers each ingredient → food, so the
 *   next recipe with that ingredient matches straight away. Needs approval.
 * - `pantry_gaps`: which everyday ingredients (or ones named) the user's library has no food for yet.
 *
 * Missing foods are made with the food-library tools (salt_manage_food create_food), so every new food is approved like any other.
 * One instance serves one question: the last recipe read is kept so saving doesn't need its directions sent back.
 */
class RecipeTools(private val backend: RecipeBackend) {
    private val read = linkedMapOf<String, ImportedRecipe>()

    fun specs(): List<ToolSpec> = ALL
    fun handles(name: String) = name in NAMES
    fun isWrite(name: String) = name == SAVE.name
    fun isRead(name: String) = handles(name) && !isWrite(name)

    /** The approval headline for a save: what's saved, how many servings and ingredients. */
    fun approvalLines(name: String, args: JsonObject): List<String> = when (name) {
        SAVE.name -> listOf(
            "Save recipe \"${args.text("name") ?: "Recipe"}\" · ${args.num("servings")?.let { num(it) } ?: "?"} servings · " +
                "${ingredientsOf(args).size} ingredients" + (args.num("calories_per_serving")?.let { " · about ${it.roundToInt()} kcal a serving" } ?: "")
        )
        else -> listOf(name)
    }

    /** Each ingredient of a save, in plain words, under its headline. */
    fun approvalDetails(name: String, args: JsonObject): List<String> = when (name) {
        SAVE.name -> ingredientsOf(args).map { i ->
            "${i.text("line") ?: "?"} → ${num(i.num("quantity") ?: 0.0)} ${i.text("unit").orEmpty()} ${i.text("food_name") ?: "food ${i.text("food_id")?.take(8)}"}".trim()
        }
        else -> emptyList()
    }

    suspend fun run(name: String, args: JsonObject): ToolOutput = runCatching {
        when (name) {
            READ.name -> readRecipe(args)
            CHECK.name -> check(args, save = false)
            SAVE.name -> check(args, save = true)
            PANTRY.name -> pantry(args)
            else -> ToolOutput("Unknown tool $name.", true)
        }
    }.getOrElse { ToolOutput("$name failed: ${it.message}", true) }

    // ----- reading -----

    private suspend fun readRecipe(args: JsonObject): ToolOutput {
        val url = args.text("url")
        val pasted = args.text("text")
        val recipe = when {
            url != null -> backend.read(url).getOrElse {
                return ToolOutput("Couldn't read a recipe from that page (${it.message}). Try another source from your search, or read it with fetch_url and send its text here as text.", true)
            }
            pasted != null -> RecipeTextParser.parse(pasted, args.text("name") ?: "Recipe")
            else -> return ToolOutput("read_recipe needs a url or the recipe's text.", true)
        }
        if (recipe.ingredientLines.isEmpty()) return ToolOutput("No ingredient list found there. Try another recipe page.", true)
        read[recipe.sourceUrl ?: url ?: "text"] = recipe
        val matches = backend.match(recipe.ingredientLines)
        return ToolOutput(buildString {
            append("Recipe: ${recipe.name}")
            recipe.yieldServings?.let { append(" · serves ${num(it)}") } ?: recipe.yieldText?.let { append(" · yield \"$it\"") }
            recipe.sourceUrl?.let { append(" · source $it") }
            append('\n')
            recipe.siteNutrition?.let { n ->
                append("The site's nutrition per serving: ${listOfNotNull(n.calories?.let { "${it.roundToInt()} kcal" }, n.protein?.let { "P ${num(it)}" }, n.carbs?.let { "C ${num(it)}" }, n.fat?.let { "F ${num(it)}" }).joinToString(", ")}\n")
            }
            append("Directions: ${recipe.steps.size} steps (kept when you save; you don't need to send them).\n")
            append("Ingredients, matched against the user's foods (✓ good match, ? check it, ✗ nothing found):\n")
            matches.forEachIndexed { i, m ->
                append("${i + 1}. \"${m.parsed.raw}\"")
                if (!m.include) append(" (optional)")
                val f = m.food
                if (f == null) {
                    append(" → ✗ no food")
                } else {
                    append(" → ${if (m.needsReview) "?" else "✓"} ${foodLine(f)} · as ${num(m.quantity.toDouble())} ${m.unit} = ${m.macros.calories.roundToInt()} kcal")
                    append(" [${sourceWord(m.source)}]")
                }
                val others = m.candidates.filter { it.id != f?.id }.take(3)
                if (others.isNotEmpty()) append("\n   other options: " + others.joinToString("; ") { foodLine(it) })
                append('\n')
            }
            append("Next: for ✗ lines and wrong ? matches, look for the food with salt_search_foods; if the user doesn't have it, research it and create it with salt_manage_food create_food. ")
            append("Then run check_recipe, and save_recipe when the totals make sense.")
        }, false)
    }

    // ----- checking and saving -----

    private class Line(val line: String, val food: FoodItem, val quantity: Float, val unit: String, val kcal: Float, val p: Float, val c: Float, val f: Float, val grams: Float?)

    private suspend fun check(args: JsonObject, save: Boolean): ToolOutput {
        val name = args.text("name") ?: return ToolOutput("Give the recipe a name.", true)
        val servings = args.num("servings")?.toFloat()?.takeIf { it > 0f } ?: return ToolOutput("Give the number of servings the recipe makes.", true)
        val items = ingredientsOf(args)
        if (items.isEmpty()) return ToolOutput("Send the ingredients: each with its line, food_id, quantity and unit.", true)

        val problems = mutableListOf<String>()
        val lines = mutableListOf<Line>()
        for ((i, item) in items.withIndex()) {
            val line = item.text("line") ?: "ingredient ${i + 1}"
            val id = item.text("food_id")
            if (id == null) { problems += "\"$line\": no food_id."; continue }
            val food = backend.food(id)
            if (food == null) { problems += "\"$line\": no food with id $id (create it first, or use an id from salt_search_foods)."; continue }
            val q = item.num("quantity")?.toFloat()?.takeIf { it > 0f }
            if (q == null) { problems += "\"$line\": no quantity."; continue }
            val unit = item.text("unit") ?: food.servingUnit
            if (!converts(food, unit)) {
                problems += "\"$line\": ${food.name} is measured in ${units(food)}, and \"$unit\" doesn't convert to that. Use one of those units, or add a \"$unit\" serving to the food (add_serving)."
                continue
            }
            val r = food.servingRatio(q, unit)
            val grams = UnitConverter.toGrams((food.servingSize * r).toDouble(), food.servingUnit, food.name)?.toFloat()
            lines += Line(line, food, q, unit, food.calories * r, food.protein * r, food.carbs * r, food.fat * r, grams)
        }
        if (problems.isNotEmpty()) return ToolOutput("Fix these first:\n" + problems.joinToString("\n") { "- $it" }, true)

        val kcal = lines.sumOf { it.kcal.toDouble() }.toFloat()
        val p = lines.sumOf { it.p.toDouble() }.toFloat()
        val c = lines.sumOf { it.c.toDouble() }.toFloat()
        val f = lines.sumOf { it.f.toDouble() }.toFloat()
        val recipe = recipeFor(args)
        val warnings = warnings(lines, kcal / servings, recipe)

        val report = buildString {
            append("$name · $servings servings\n")
            lines.forEach { l ->
                append("- \"${l.line}\" → ${num(l.quantity.toDouble())} ${l.unit} ${l.food.name}")
                l.grams?.let { append(" (${it.roundToInt()} g)") }
                append(": ${l.kcal.roundToInt()} kcal, P ${num(l.p.toDouble())} C ${num(l.c.toDouble())} F ${num(l.f.toDouble())}\n")
            }
            append("Whole recipe: ${kcal.roundToInt()} kcal, P ${p.roundToInt()} C ${c.roundToInt()} F ${f.roundToInt()}\n")
            append("Per serving: ${(kcal / servings).roundToInt()} kcal, P ${num((p / servings).toDouble())} C ${num((c / servings).toDouble())} F ${num((f / servings).toDouble())}\n")
            recipe?.siteNutrition?.calories?.let { site -> append("The site says ${site.roundToInt()} kcal per serving.\n") }
            if (warnings.isNotEmpty()) append("Check these:\n" + warnings.joinToString("\n") { "- $it" } + "\n")
        }
        if (!save) return ToolOutput(report + if (warnings.isEmpty()) "Looks right: save it with save_recipe." else "Fix what's wrong (or explain it to the user), then save_recipe.", false)

        val draft = RecipeDraft(
            name = name.trim(),
            description = args.text("description") ?: recipe?.description,
            servings = servings,
            ingredients = lines.map { l ->
                IngredientMatch(parsed = IngredientLineParser.parse(l.line), food = l.food, quantity = l.quantity, unit = l.unit,
                    source = MatchSource.AI, include = true, needsReview = false)
            },
            steps = stepsOf(args) ?: recipe?.steps.orEmpty(),
            prepMinutes = recipe?.prepMinutes,
            cookMinutes = recipe?.cookMinutes,
            sourceUrl = args.text("source_url") ?: recipe?.sourceUrl,
            imageUrl = recipe?.imageUrl,
            notes = args.text("notes"),
            rawLines = lines.map { it.line },
            siteNutrition = recipe?.siteNutrition
        )
        val id = backend.save(draft).getOrElse { return ToolOutput("Couldn't save the recipe: ${it.message}", true) }
        return ToolOutput("✓ Saved recipe \"${draft.name}\" (recipe id $id). Each ingredient is remembered for next time.\n$report", false)
    }

    /** Things that look wrong: a large gap from the site's own numbers, and ingredients whose calories don't add up. */
    private fun warnings(lines: List<Line>, perServing: Float, recipe: ImportedRecipe?): List<String> {
        val out = mutableListOf<String>()
        recipe?.siteNutrition?.calories?.takeIf { it > 0f }?.let { site ->
            val gap = (perServing - site) / site
            if (abs(gap) > SITE_GAP) out += "Per serving is ${abs(gap * 100).roundToInt()}% ${if (gap > 0) "above" else "below"} the site's ${site.roundToInt()} kcal: check the servings count, the amounts and the foods (raw vs cooked, dry vs cooked)."
        }
        lines.forEach { l ->
            val fromMacros = l.p * 4 + l.c * 4 + l.f * 9
            if (l.kcal > 40f && abs(fromMacros - l.kcal) / l.kcal > MACRO_GAP)
                out += "${l.food.name}: ${l.kcal.roundToInt()} kcal but its macros make ${fromMacros.roundToInt()}: its nutrition may be wrong."
            if (l.kcal > 1500f) out += "${l.food.name} adds ${l.kcal.roundToInt()} kcal: check the amount (${num(l.quantity.toDouble())} ${l.unit})."
        }
        return out
    }

    /** True when [unit] can be turned into [food]'s own measure. Otherwise "2 cups" of a food in "pieces" would count as 2. */
    private fun converts(food: FoodItem, unit: String): Boolean {
        val u = unit.trim().lowercase()
        if (u.equals(food.servingUnit.trim(), ignoreCase = true) || u in SERVING_WORDS) return true
        if (UnitConverter.convert(1.0, unit, food.servingUnit, IngredientDensities.lookup(food.name)) != null) return true
        return HouseholdServings.find(food, unit) != null
    }

    private fun units(food: FoodItem): String =
        (listOf(food.servingUnit) + HouseholdServings.decode(food.householdServings).map { it.unit }).distinct().joinToString(", ") { "\"$it\"" }

    private fun recipeFor(args: JsonObject): ImportedRecipe? =
        args.text("source_url")?.let { read[it] } ?: read.values.lastOrNull()?.takeIf { args.text("source_url") == null }

    // ----- pantry -----

    private suspend fun pantry(args: JsonObject): ToolOutput {
        val asked = (args["names"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
        val limit = (args.num("limit")?.toInt() ?: DEFAULT_PANTRY_BATCH).coerceIn(1, MAX_PANTRY_BATCH)
        val skip = (args["skip"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }.toSet()
        val names = (asked.ifEmpty { PantryStaples.ALL }).filter { it.lowercase() !in skip }
        val checked = backend.pantryCheck(names, if (asked.isEmpty()) limit else Int.MAX_VALUE)
        val missing = checked.filter { it.second == null }.map { it.first }.take(if (asked.isEmpty()) limit else Int.MAX_VALUE)
        val have = checked.filter { it.second != null }
        val unchecked = if (asked.isEmpty()) names.size - checked.size else 0
        return ToolOutput(buildString {
            if (missing.isEmpty()) append("The user's library already has a food for every one of these ${checked.size}.\n")
            else append("No food yet for these ${missing.size}:\n" + missing.joinToString("\n") { "- $it" } + "\n")
            if (have.isNotEmpty()) append("Already covered (${have.size}): " + have.joinToString("; ") { (n, f) -> "$n → ${f!!.name}" } + "\n")
            if (unchecked > 0) append("$unchecked more everyday ingredients not checked yet: call pantry_gaps again (it skips what now exists) for the next batch.\n")
            if (missing.isNotEmpty()) append("Create the missing ones with salt_manage_food create_food (all the calls in one step): generic names as listed, nutrition from USDA FoodData Central (search the web if you need to), " +
                "a 100 g serving (or 100 ml for liquids) plus the household measures a recipe uses (1 cup, 1 tbsp, 1 large, 1 clove…), and the source in notes.")
        }.trim(), false)
    }

    // ----- helpers -----

    private fun ingredientsOf(args: JsonObject): List<JsonObject> = (args["ingredients"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun stepsOf(args: JsonObject): List<RecipeStep>? =
        (args["steps"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }?.let { s -> RecipeStep(s) } }?.takeIf { it.isNotEmpty() }

    private fun foodLine(f: FoodItem) =
        "${f.name}${f.brand?.let { " ($it)" }.orEmpty()} (food_id ${f.id}; ${num(f.servingSize.toDouble())} ${f.servingUnit} = ${f.calories.roundToInt()} kcal)"

    private fun sourceWord(s: MatchSource) = when (s) {
        MatchSource.ALIAS -> "the user's earlier choice"
        MatchSource.LIBRARY -> "user's foods"
        MatchSource.SEARCH -> "food search"
        else -> s.name.lowercase()
    }

    companion object {
        /** Per-serving calories this far from the site's own figure are worth a second look. */
        private const val SITE_GAP = 0.25f
        /** An ingredient whose calories and macros disagree by this much probably has wrong nutrition. */
        private const val MACRO_GAP = 0.3f
        private const val DEFAULT_PANTRY_BATCH = 12
        private const val MAX_PANTRY_BATCH = 25
        private val SERVING_WORDS = setOf("serving", "servings", "portion", "portions")

        private fun prop(type: String, description: String) = buildJsonObject { put("type", JsonPrimitive(type)); put("description", JsonPrimitive(description)) }
        private fun array(description: String, items: JsonObject) = buildJsonObject {
            put("type", JsonPrimitive("array")); put("description", JsonPrimitive(description)); put("items", items)
        }
        private fun obj(required: List<String>, vararg props: Pair<String, JsonObject>) = buildJsonObject {
            put("type", JsonPrimitive("object"))
            put("properties", JsonObject(props.toMap()))
            put("required", JsonArray(required.map { JsonPrimitive(it) }))
        }

        private val ingredientSchema = obj(
            listOf("line", "food_id", "quantity", "unit"),
            "line" to prop("string", "The recipe's ingredient line, as written."),
            "food_id" to prop("string", "The food it's made of (from read_recipe, salt_search_foods or salt_manage_food create_food)."),
            "food_name" to prop("string", "That food's name (shown to the user)."),
            "quantity" to prop("number", "How much the recipe uses, in unit."),
            "unit" to prop("string", "A unit the food has or that converts to it: g, oz, lb, ml, cup, tbsp, tsp, or one of its servings (clove, large…).")
        )
        private val recipeSchema = obj(
            listOf("name", "servings", "ingredients"),
            "name" to prop("string", "The recipe's name."),
            "servings" to prop("number", "How many servings the whole recipe makes."),
            "source_url" to prop("string", "The page it came from (the same url as read_recipe), so its directions and nutrition are used."),
            "description" to prop("string", "One line about it (optional)."),
            "ingredients" to array("Every ingredient that counts toward nutrition (leave out water and \"to taste\" salt only when negligible).", ingredientSchema),
            "steps" to array("Directions, only for a recipe not read with read_recipe.", buildJsonObject { put("type", JsonPrimitive("string")) }),
            "notes" to prop("string", "Anything to keep: substitutions, what you assumed."),
            "calories_per_serving" to prop("number", "Per-serving calories from check_recipe (shown to the user).")
        )

        val READ = ToolSpec("read_recipe",
            "Read a recipe from a web page (or pasted text): its name, servings, the site's nutrition if printed, and every ingredient line matched against the user's foods with food_ids. " +
                "Use it on recipe pages found with web_search or given by the user.",
            obj(emptyList(), "url" to prop("string", "The recipe page."), "text" to prop("string", "The recipe's text, when there's no page that reads."),
                "name" to prop("string", "A name for pasted text.")))
        val CHECK = ToolSpec("check_recipe",
            "Work out a recipe's nutrition from the foods you chose: per ingredient, whole recipe and per serving, with warnings (units that don't convert, a big gap from the site's numbers, foods whose calories don't add up). Changes nothing.",
            recipeSchema)
        val SAVE = ToolSpec("save_recipe",
            "Save the recipe to the user's recipes (a Salt recipe they can log by the serving), with its directions, and remember each ingredient's food for next time. Run check_recipe first. Needs the user's approval.",
            recipeSchema)
        val PANTRY = ToolSpec("pantry_gaps",
            "Find everyday ingredients the user's library has no food for yet (or check the ingredients you name). Use it to build out their pantry so recipes match accurately.",
            obj(emptyList(),
                "names" to array("Ingredients to check, e.g. a cuisine's staples. Leave out to go through the standard list of everyday ingredients.", buildJsonObject { put("type", JsonPrimitive("string")) }),
                "limit" to prop("integer", "How many missing ones to return at most (default 12)."),
                "skip" to array("Names to leave out (ones the user doesn't want).", buildJsonObject { put("type", JsonPrimitive("string")) })))

        val ALL = listOf(READ, CHECK, SAVE, PANTRY)
        private val NAMES = ALL.map { it.name }.toSet()

        internal fun num(v: Double): String = if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
        private fun num(v: Float) = num(v.toDouble())
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }
