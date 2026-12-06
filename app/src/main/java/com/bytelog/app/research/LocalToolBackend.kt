package com.bytelog.app.research

import com.bytelog.app.data.local.db.FoodDao
import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.db.WeightDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.FoodSearchRemote
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate
import java.util.UUID

/**
 * The assistant's tools over the data on the phone (Google Play build, no Sparky server): the food library and
 * diary, water, weight and goals. Names follow Sparky's tools, so the categories in Settings and the approval of
 * changes (every `sparky_manage_*` action that isn't a read asks first) work the same way.
 */
class LocalToolBackend(
    private val foods: FoodRepository,
    private val foodDao: FoodDao,
    private val entries: FoodEntryDao,
    private val search: FoodSearchRemote,
    private val water: WaterRepository,
    private val weight: WeightRepository,
    private val weightDao: WeightDao,
    private val settings: SettingsRepository,
    private val today: () -> LocalDate = { LocalDate.now() },
) : SparkyToolBackend {

    override suspend fun listTools(): Result<List<ToolSpec>> = Result.success(TOOLS)

    override suspend fun call(name: String, args: JsonObject): Result<ToolOutput> = runCatching {
        val action = args.s("action")?.lowercase()
        val text = when (name) {
            SEARCH.name -> searchFoods(args)
            DIARY.name -> diary(args.s("date") ?: today().toString())
            SUMMARY.name -> summary(args.s("start_date") ?: today().toString(), args.s("end_date") ?: args.s("start_date") ?: today().toString())
            FOOD.name -> when (action) {
                "log_food" -> logFood(args)
                "update_entry" -> updateEntry(args)
                "delete_entry" -> deleteEntry(args)
                "create_food" -> createFood(args)
                else -> error("Unknown action '$action'. Use log_food, update_entry, delete_entry or create_food.")
            }
            CHECKIN.name -> when (action) {
                "log_weight" -> logWeight(args)
                "log_water" -> logWater(args)
                "get_weight_history" -> weightHistory(args)
                else -> error("Unknown action '$action'. Use log_weight, log_water or get_weight_history.")
            }
            GOALS.name -> when (action) {
                "get_goals" -> goals()
                "set_goals" -> setGoals(args)
                else -> error("Unknown action '$action'. Use get_goals or set_goals.")
            }
            else -> error("Unknown tool $name.")
        }
        ToolOutput(text, false)
    }.recoverCatching { ToolOutput(it.message ?: "The tool failed.", true) }

    // ----- food --------------------------------------------------------------------------------------------------------

    private fun FoodItem.line() = "id=$id · $name${brand?.let { " ($it)" }.orEmpty()} · per ${num(servingSize)} $servingUnit: " +
        "${num(calories)} kcal, P ${num(protein)} g, C ${num(carbs)} g, F ${num(fat)} g"

    private suspend fun searchFoods(args: JsonObject): String {
        val q = args.s("query") ?: args.s("name") ?: error("query is required")
        val own = foodDao.getOwnFoods(q, 15)
        val online = if (args.b("include_online") == false) emptyList() else search.searchFoods(q).getOrNull().orEmpty().take(15)
        val out = StringBuilder()
        out.append(if (own.isEmpty()) "No foods in the user's library match \"$q\".\n" else "The user's foods:\n" + own.joinToString("\n") { "- " + it.line() } + "\n")
        if (online.isNotEmpty()) out.append("Open Food Facts / USDA:\n").append(online.joinToString("\n") { "- " + it.line() })
        return out.toString().trim()
    }

    private suspend fun diary(date: String): String {
        val list = entries.getEntriesForDateOnce(date).filter { it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }
        if (list.isEmpty()) return "Nothing logged on $date."
        return "Diary for $date:\n" + list.groupBy { it.mealName }.entries.joinToString("\n") { (meal, es) ->
            "$meal:\n" + es.joinToString("\n") { "- entry_id=${it.id} · ${it.foodName} · ${num(it.quantity)} ${it.unit} · ${num(it.calories)} kcal, P ${num(it.protein)}, C ${num(it.carbs)}, F ${num(it.fat)}" }
        } + "\nTotal: " + totals(list)
    }

    private fun totals(list: List<FoodEntry>) =
        "${num(list.sumOf { it.calories.toDouble() })} kcal, P ${num(list.sumOf { it.protein.toDouble() })} g, " +
            "C ${num(list.sumOf { it.carbs.toDouble() })} g, F ${num(list.sumOf { it.fat.toDouble() })} g"

    private suspend fun summary(start: String, end: String): String {
        val list = entries.getEntriesInRange(start, end).first()
        val days = list.groupBy { it.entryDate }
        val goal = settings.targetCalories.first()
        return "From $start to $end (${days.size} day(s) logged), calorie goal ${num(goal)} kcal:\n" +
            days.entries.joinToString("\n") { (d, es) -> "- $d: ${totals(es)}" } + if (days.size > 1) "\nAverage per logged day: ${num(list.sumOf { it.calories.toDouble() } / days.size)} kcal" else ""
    }

    private suspend fun findFood(id: String): FoodItem = foodDao.getFoodById(id)
        ?: search.searchFoods(id).getOrNull()?.firstOrNull { it.id == id }?.also { foods.rememberFood(it) }
        ?: error("No food with id $id. Search for it first.")

    private suspend fun logFood(args: JsonObject): String {
        val food = findFood(args.s("food_id") ?: error("food_id is required"))
        val servings = (args.d("quantity") ?: 1.0).toFloat()
        val date = args.s("date") ?: today().toString()
        val meal = (args.s("meal") ?: "Snacks").replaceFirstChar { it.titlecase() }
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
            mealTypeId = meal.lowercase(), mealName = meal, quantity = servings * food.servingSize, unit = food.servingUnit,
            calories = food.calories * servings, protein = food.protein * servings, carbs = food.carbs * servings, fat = food.fat * servings,
            entryDate = date,
        )
        foods.commitMultiAdd(listOf(entry))
        foods.rememberFood(food.copy(useCount = food.useCount + 1, lastUsedAt = System.currentTimeMillis()))
        return "Logged entry_id=${entry.id}: ${food.name}, ${num(entry.quantity)} ${entry.unit} to $meal on $date (${num(entry.calories)} kcal, P ${num(entry.protein)}, C ${num(entry.carbs)}, F ${num(entry.fat)})."
    }

    private suspend fun updateEntry(args: JsonObject): String {
        val e = entries.getEntryById(args.s("entry_id") ?: error("entry_id is required")) ?: error("No such entry.")
        val scale = args.d("quantity")?.let { (it.toFloat() / e.quantity.coerceAtLeast(0.0001f)) } ?: 1f
        val meal = args.s("meal")?.replaceFirstChar { it.titlecase() }
        val updated = e.copy(
            quantity = e.quantity * scale, calories = e.calories * scale, protein = e.protein * scale, carbs = e.carbs * scale, fat = e.fat * scale,
            mealName = meal ?: e.mealName, mealTypeId = meal?.lowercase() ?: e.mealTypeId, entryDate = args.s("date") ?: e.entryDate,
        )
        foods.updateEntry(updated)
        return "Updated ${e.foodName}: ${num(updated.quantity)} ${updated.unit}, ${updated.mealName} on ${updated.entryDate} (${num(updated.calories)} kcal)."
    }

    private suspend fun deleteEntry(args: JsonObject): String {
        val e = entries.getEntryById(args.s("entry_id") ?: error("entry_id is required")) ?: error("No such entry.")
        foods.deleteEntry(e)
        return "Deleted ${e.foodName} from ${e.mealName} on ${e.entryDate}."
    }

    private suspend fun createFood(args: JsonObject): String {
        val made = foods.createCustomFood(
            name = args.s("name") ?: error("name is required"), brand = args.s("brand"),
            servingSize = (args.d("serving_size") ?: 100.0).toFloat(), servingUnit = args.s("serving_unit") ?: "g",
            calories = (args.d("calories") ?: error("calories is required")).toFloat(), protein = (args.d("protein") ?: 0.0).toFloat(),
            carbs = (args.d("carbs") ?: 0.0).toFloat(), fat = (args.d("fat") ?: 0.0).toFloat(), fiber = args.d("fiber")?.toFloat(),
        ).getOrThrow()
        return "Created food: " + made.line()
    }

    // ----- check-ins and goals -------------------------------------------------------------------------------------

    private suspend fun logWeight(args: JsonObject): String {
        val w = (args.d("weight") ?: error("weight is required")).toFloat()
        val unit = args.s("unit") ?: settings.weightUnit.first()
        val date = args.s("date") ?: today().toString()
        weight.logWeight(date, w, unit, args.d("body_fat_percentage")?.toFloat())
        return "Logged ${num(w)} $unit on $date."
    }

    private suspend fun logWater(args: JsonObject): String {
        val ml = args.d("ml") ?: args.d("oz")?.let { it * 29.5735 } ?: error("ml or oz is required")
        val date = args.s("date") ?: today().toString()
        water.quickAddWaterOz(date, (ml / 29.5735).toFloat())
        return "Logged ${num(ml)} ml of water on $date."
    }

    private suspend fun weightHistory(args: JsonObject): String {
        val days = (args.d("days") ?: 90.0).toLong()
        val from = today().minusDays(days).toString()
        val list = weightDao.getAllWeightsList().filter { it.entryDate >= from }.sortedBy { it.entryDate }
        if (list.isEmpty()) return "No weigh-ins in the last $days days."
        return "Weigh-ins:\n" + list.joinToString("\n") { "- ${it.entryDate}: ${num(it.weight)} ${it.unit}${it.bodyFatPercentage?.let { b -> ", ${num(b)}% body fat" }.orEmpty()}" }
    }

    private suspend fun goals(): String =
        "Daily goals: ${num(settings.targetCalories.first())} kcal, protein ${num(settings.targetProtein.first())} g, " +
            "carbs ${num(settings.targetCarbs.first())} g, fat ${num(settings.targetFat.first())} g, water ${num(settings.targetWaterOz.first())} oz."

    private suspend fun setGoals(args: JsonObject): String {
        settings.saveMacroTargets(
            calories = args.d("calories")?.toFloat() ?: settings.targetCalories.first(),
            protein = args.d("protein")?.toFloat() ?: settings.targetProtein.first(),
            carbs = args.d("carbs")?.toFloat() ?: settings.targetCarbs.first(),
            fat = args.d("fat")?.toFloat() ?: settings.targetFat.first(),
            waterGoalOz = args.d("water_oz")?.toFloat(),
        )
        return "Goals saved. " + goals()
    }

    // ----- helpers -----------------------------------------------------------------------------------------------------

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.d(k: String) = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()

    companion object {
        private fun num(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else "%.1f".format(v)
        private fun num(v: Float) = num(v.toDouble())

        private fun p(type: String, description: String) = buildJsonObject { put("type", JsonPrimitive(type)); put("description", JsonPrimitive(description)) }
        private fun schema(required: List<String>, vararg props: Pair<String, JsonObject>) = buildJsonObject {
            put("type", JsonPrimitive("object"))
            put("properties", buildJsonObject { props.forEach { (k, v) -> put(k, v) } })
            put("required", JsonArray(required.map { JsonPrimitive(it) }))
        }
        private fun actions(vararg a: String) = buildJsonObject {
            put("type", JsonPrimitive("string")); put("enum", buildJsonArray { a.forEach { add(JsonPrimitive(it)) } })
        }

        val SEARCH = ToolSpec(
            "sparky_search_foods", "Search the user's food library and Open Food Facts / USDA for a food. Returns food ids with nutrition per serving.",
            schema(listOf("query"), "query" to p("string", "What to look for"), "include_online" to p("boolean", "Also search Open Food Facts and USDA (default true)")),
        )
        val DIARY = ToolSpec(
            "sparky_get_food_diary", "The user's food diary for one day, with entry ids, meals and totals.",
            schema(emptyList(), "date" to p("string", "YYYY-MM-DD, default today")),
        )
        val SUMMARY = ToolSpec(
            "sparky_get_nutrition_summary", "Daily calorie and macro totals over a date range, with the calorie goal.",
            schema(emptyList(), "start_date" to p("string", "YYYY-MM-DD"), "end_date" to p("string", "YYYY-MM-DD")),
        )
        val FOOD = ToolSpec(
            "sparky_manage_food",
            "Change the diary or food library. log_food: food_id, quantity (servings of the food's serving), meal, date. " +
                "update_entry: entry_id and any of quantity (in the entry's unit), meal, date. delete_entry: entry_id. " +
                "create_food: name, brand, serving_size, serving_unit, calories, protein, carbs, fat, fiber (per serving).",
            schema(
                listOf("action"), "action" to actions("log_food", "update_entry", "delete_entry", "create_food"),
                "food_id" to p("string", "From sparky_search_foods"), "entry_id" to p("string", "From the diary"),
                "quantity" to p("number", "Servings (log_food) or amount in the entry's unit (update_entry)"),
                "meal" to p("string", "Breakfast, Lunch, Dinner or Snacks"), "date" to p("string", "YYYY-MM-DD"),
                "name" to p("string", "Food name"), "brand" to p("string", "Brand"), "serving_size" to p("number", "Serving size"),
                "serving_unit" to p("string", "g, ml, cup, piece…"), "calories" to p("number", "kcal per serving"),
                "protein" to p("number", "g"), "carbs" to p("number", "g"), "fat" to p("number", "g"), "fiber" to p("number", "g"),
            ),
        )
        val CHECKIN = ToolSpec(
            "sparky_manage_checkin",
            "Weight and water. log_weight: weight, unit (kg or lbs), date, body_fat_percentage. log_water: ml or oz, date. get_weight_history: days.",
            schema(
                listOf("action"), "action" to actions("log_weight", "log_water", "get_weight_history"),
                "weight" to p("number", "Weight"), "unit" to p("string", "kg or lbs"), "body_fat_percentage" to p("number", "Optional"),
                "ml" to p("number", "Water in ml"), "oz" to p("number", "Water in fl oz"), "date" to p("string", "YYYY-MM-DD"),
                "days" to p("number", "How far back (default 90)"),
            ),
        )
        val GOALS = ToolSpec(
            "sparky_manage_goals", "The user's daily goals. get_goals, or set_goals with any of calories, protein, carbs, fat (g), water_oz.",
            schema(
                listOf("action"), "action" to actions("get_goals", "set_goals"), "calories" to p("number", "kcal"),
                "protein" to p("number", "g"), "carbs" to p("number", "g"), "fat" to p("number", "g"), "water_oz" to p("number", "fl oz"),
            ),
        )
        val TOOLS = listOf(SEARCH, DIARY, SUMMARY, FOOD, CHECKIN, GOALS)
    }
}
