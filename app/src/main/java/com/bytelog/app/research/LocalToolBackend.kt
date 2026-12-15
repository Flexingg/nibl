package com.bytelog.app.research

import com.bytelog.app.data.caffeine.CaffeineRepository
import com.bytelog.app.data.fasting.FastingRepository
import com.bytelog.app.data.local.db.FoodDao
import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.db.MealTemplateDao
import com.bytelog.app.data.local.db.RecipeDetailsDao
import com.bytelog.app.data.local.db.WaterLogDao
import com.bytelog.app.data.local.db.WeightDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.data.remote.FoodSearchRemote
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.MealPrepRepository
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.health.HealthConnectExtendedSync
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The assistant's tools over the data on the phone: food library, diary, recipes & meal templates, water, weight,
 * fasting, caffeine, meal-prep batches, Health Connect summary, and goals. Every `salt_manage_*` action that isn't a
 * read asks the user first.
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
    private val waterLogDao: WaterLogDao? = null,
    private val mealTemplates: MealTemplateRepository? = null,
    private val mealTemplateDao: MealTemplateDao? = null,
    private val recipeDetailsDao: RecipeDetailsDao? = null,
    private val fasting: FastingRepository? = null,
    private val caffeine: CaffeineRepository? = null,
    private val mealPrep: MealPrepRepository? = null,
    private val healthSync: HealthConnectExtendedSync? = null,
    private val family: com.bytelog.app.data.family.FamilyRepository? = null,
) : ToolBackend {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun listTools(): Result<List<ToolSpec>> = Result.success(buildList {
        add(SEARCH); add(LIBRARY); add(DIARY); add(SUMMARY); add(FOOD); add(CHECKIN); add(GOALS)
        if (mealTemplateDao != null || mealTemplates != null) add(RECIPES)
        if (fasting != null) add(FASTING)
        if (caffeine != null) add(CAFFEINE)
        if (mealPrep != null) add(BATCHES)
        if (healthSync != null) add(HEALTH)
        if (family != null) add(FAMILY)
    })

    override suspend fun call(name: String, args: JsonObject): Result<ToolOutput> = runCatching {
        val action = args.s("action")?.lowercase()
        val text = when (name) {
            SEARCH.name -> searchFoods(args)
            LIBRARY.name -> browseLibrary(args)
            DIARY.name -> diary(args.s("date") ?: today().toString())
            SUMMARY.name -> summary(args.s("start_date") ?: today().toString(), args.s("end_date") ?: args.s("start_date") ?: today().toString())
            FOOD.name -> when (action) {
                "log_food" -> logFood(args)
                "log_meal" -> logMeal(args)
                "update_entry" -> updateEntry(args)
                "delete_entry" -> deleteEntry(args)
                "create_food" -> createFood(args)
                "get_food" -> getFood(args)
                "update_food" -> updateFood(args)
                "delete_food" -> deleteFood(args)
                "toggle_favorite" -> toggleFavorite(args)
                else -> error("Unknown action '$action'. Use log_food, log_meal, update_entry, delete_entry, create_food, get_food, update_food, delete_food or toggle_favorite.")
            }
            CHECKIN.name -> when (action) {
                "log_weight" -> logWeight(args)
                "log_water" -> logWater(args)
                "get_weight_history" -> weightHistory(args)
                "get_water_logs" -> waterLogs(args)
                "delete_water" -> deleteWater(args)
                "delete_weight" -> deleteWeight(args)
                else -> error("Unknown action '$action'. Use log_weight, log_water, get_weight_history, get_water_logs, delete_water or delete_weight.")
            }
            GOALS.name -> when (action) {
                "get_goals" -> goals()
                "set_goals" -> setGoals(args)
                else -> error("Unknown action '$action'. Use get_goals or set_goals.")
            }
            RECIPES.name -> when (action) {
                "list_recipes" -> listRecipes(args)
                "get_recipe" -> getRecipe(args)
                "log_recipe" -> logRecipe(args)
                "delete_recipe" -> deleteRecipe(args)
                else -> error("Unknown action '$action'. Use list_recipes, get_recipe, log_recipe or delete_recipe.")
            }
            FASTING.name -> when (action) {
                "get_active_fast" -> getActiveFast()
                "start_fast" -> startFast(args)
                "end_fast" -> endFast()
                "get_fast_history" -> fastHistory(args)
                else -> error("Unknown action '$action'. Use get_active_fast, start_fast, end_fast or get_fast_history.")
            }
            CAFFEINE.name -> when (action) {
                "get_caffeine" -> getCaffeine(args)
                "log_caffeine" -> logCaffeine(args)
                else -> error("Unknown action '$action'. Use get_caffeine or log_caffeine.")
            }
            BATCHES.name -> when (action) {
                "list_batches" -> listBatches()
                "log_batch_portion" -> logBatchPortion(args)
                "delete_batch" -> deleteBatch(args)
                else -> error("Unknown action '$action'. Use list_batches, log_batch_portion or delete_batch.")
            }
            HEALTH.name -> healthSummary(args)
            FAMILY.name -> when (action) {
                "list_members" -> listMembers()
                "get_member_diary" -> memberDiary(args)
                "log_for_member" -> logForMember(args)
                else -> error("Unknown action '$action'. Use list_members, get_member_diary or log_for_member.")
            }
            else -> error("Unknown tool $name.")
        }
        ToolOutput(text, false)
    }.recoverCatching { ToolOutput(it.message ?: "The tool failed.", true) }

    // ----- approval cards ----------------------------------------------------------------------------------------------

    /** A whole meal shows a card for each of its foods; every other change shows one card. */
    override suspend fun describeChanges(name: String, args: JsonObject): List<ChangeCard>? {
        if (name != FOOD.name || args.s("action")?.lowercase() != "log_meal") return super.describeChanges(name, args)
        return runCatching {
            val items = mealItems(args)
            val where = whereFor(args)
            items.map { item -> logCard("Log", savedFood(item) ?: return null, item, where) }
        }.getOrNull()
    }

    private fun whereFor(args: JsonObject) = listOfNotNull(
        args.s("meal")?.replaceFirstChar { it.titlecase() },
        ToolCatalog.dayLabel(args.s("date") ?: today().toString(), today()),
    ).joinToString(" · ")

    override suspend fun describeChange(name: String, args: JsonObject): ChangeCard? = runCatching {
        val action = args.s("action")?.lowercase()
        val where = whereFor(args)
        when (name) {
            FOOD.name -> when (action) {
                "log_food" -> savedFood(args)?.let { f -> logCard("Log", f, args, where) }
                "create_food" -> ChangeCard(
                    "New food", args.s("name") ?: return@runCatching null,
                    listOfNotNull(args.s("brand"), "per ${num(args.d("serving_size") ?: 100.0)} ${args.s("serving_unit") ?: "g"}").joinToString(" · "),
                    calories = args.d("calories")?.toFloat(), protein = args.d("protein")?.toFloat(),
                    carbs = args.d("carbs")?.toFloat(), fat = args.d("fat")?.toFloat(),
                )
                "update_food" -> foodDao.getFoodById(args.s("food_id") ?: return@runCatching null)?.let { f ->
                    val changed = listOf("name", "brand", "serving_size", "serving_unit", "calories", "protein", "carbs", "fat", "fiber")
                        .filter { args[it] != null }
                    ChangeCard(
                        "Edit food", f.name, "Changes " + changed.joinToString(", ") { it.replace('_', ' ') }.ifEmpty { "nothing" },
                        calories = args.d("calories")?.toFloat() ?: f.calories, protein = args.d("protein")?.toFloat() ?: f.protein,
                        carbs = args.d("carbs")?.toFloat() ?: f.carbs, fat = args.d("fat")?.toFloat() ?: f.fat,
                    )
                }
                "delete_food" -> foodDao.getFoodById(args.s("food_id") ?: return@runCatching null)?.let { f ->
                    ChangeCard("Delete food", f.name, listOfNotNull(f.brand, "per ${num(f.servingSize)} ${f.servingUnit}").joinToString(" · "),
                        calories = f.calories, protein = f.protein, carbs = f.carbs, fat = f.fat, destructive = true)
                }
                "toggle_favorite" -> foodDao.getFoodById(args.s("food_id") ?: return@runCatching null)?.let { f ->
                    ChangeCard(if (args.b("favorite") ?: !f.isFavorite) "Favourite" else "Unfavourite", f.name, f.brand)
                }
                "update_entry", "delete_entry" -> entries.getEntryById(args.s("entry_id") ?: return@runCatching null)?.let { e ->
                    val del = action == "delete_entry"
                    val scale = if (del) 1f else args.d("quantity")?.let { it.toFloat() / e.quantity.coerceAtLeast(0.0001f) } ?: 1f
                    val q = e.quantity * scale
                    val meal = if (del) e.mealName else args.s("meal")?.replaceFirstChar { it.titlecase() } ?: e.mealName
                    val day = if (del) e.entryDate else args.s("date") ?: e.entryDate
                    ChangeCard(
                        if (del) "Remove from diary" else "Change entry", e.foodName,
                        listOfNotNull(e.brandName, amount(q, e.unit)).joinToString(" · "),
                        "$meal · ${ToolCatalog.dayLabel(day, today())}",
                        e.calories * scale, e.protein * scale, e.carbs * scale, e.fat * scale, destructive = del,
                    )
                }
                else -> null
            }
            FAMILY.name -> if (action == "log_for_member") savedFood(args)?.let { f ->
                logCard("Log for ${args.s("member")?.replaceFirstChar { it.titlecase() } ?: "family"}", f, args, where)
            } else null
            RECIPES.name -> {
                val t = mealTemplateDao?.getTemplateById(args.s("recipe_id") ?: return@runCatching null)?.first() ?: return@runCatching null
                val per = 1f / t.totalServings.coerceAtLeast(1f)
                when (action) {
                    "log_recipe" -> {
                        val n = (args.d("servings") ?: args.d("quantity") ?: 1.0).toFloat()
                        ChangeCard("Log recipe", t.name, "${num(n)} serving${if (n == 1f) "" else "s"} of ${num(t.totalServings)}",
                            listOfNotNull(args.s("meal")?.replaceFirstChar { it.titlecase() } ?: "Dinner", ToolCatalog.dayLabel(args.s("date") ?: today().toString(), today())).joinToString(" · "),
                            t.calories * per * n, t.protein * per * n, t.carbs * per * n, t.fat * per * n)
                    }
                    "delete_recipe" -> ChangeCard("Delete recipe", t.name, "${num(t.totalServings)} servings", destructive = true)
                    else -> null
                }
            }
            BATCHES.name -> {
                val b = mealPrep?.getBatch(args.s("batch_id") ?: return@runCatching null) ?: return@runCatching null
                when (action) {
                    "log_batch_portion" -> {
                        val portions = args.d("portions")?.toFloat()
                        val grams = args.d("grams")?.toFloat()
                        val share = when {
                            portions != null && b.portions != null -> portions / b.portions
                            grams != null && b.cookedWeightG != null && b.cookedWeightG > 0f -> grams / b.cookedWeightG
                            grams == null && b.portions != null -> 1f / b.portions
                            else -> null
                        }
                        ChangeCard("Log from the ${b.location}", b.name,
                            grams?.let { "${num(it)} g" } ?: "${num(portions ?: 1f)} portion${if ((portions ?: 1f) == 1f) "" else "s"}",
                            listOfNotNull(args.s("meal")?.replaceFirstChar { it.titlecase() } ?: "Lunch", ToolCatalog.dayLabel(args.s("date") ?: today().toString(), today())).joinToString(" · "),
                            share?.let { b.calories * it }, share?.let { b.protein * it }, share?.let { b.carbs * it }, share?.let { b.fat * it })
                    }
                    "delete_batch" -> ChangeCard("Remove batch", b.name, "from the ${b.location}", destructive = true)
                    else -> null
                }
            }
            CHECKIN.name -> when (action) {
                "log_weight" -> ChangeCard("Log weight", "${num(args.d("weight") ?: return@runCatching null)} ${args.s("unit") ?: settings.weightUnit.first()}",
                    args.d("body_fat_percentage")?.let { "${num(it)}% body fat" }, ToolCatalog.dayLabel(args.s("date") ?: today().toString(), today()))
                "log_water" -> ChangeCard("Log water", args.d("ml")?.let { "${num(it)} ml" } ?: args.d("oz")?.let { "${num(it)} fl oz" } ?: return@runCatching null,
                    where = ToolCatalog.dayLabel(args.s("date") ?: today().toString(), today()))
                else -> null
            }
            else -> null
        }
    }.getOrNull()

    /** The saved food a log call means, from the phone only (no web lookups to draw a card). */
    private suspend fun savedFood(args: JsonObject): FoodItem? =
        args.s("food_id")?.let { foodDao.getFoodById(it) } ?: runCatching { foodFor(args) }.getOrNull()

    private fun logCard(verb: String, f: FoodItem, args: JsonObject, where: String): ChangeCard {
        val n = (args.d("quantity") ?: 1.0).toFloat()
        val servings = if (n == 1f) "1 serving" else "${num(n)} servings"
        val unit = f.servingUnit.trim()
        val measured = unit.lowercase() in setOf("g", "ml", "oz", "fl oz", "kg", "l", "lb", "mg")
        val amountText = when {
            unit.lowercase() in setOf("serving", "servings") -> servings
            // A food served one piece at a time reads as pieces: "1 ball", "2 bowls"
            f.servingSize == 1f && !measured -> "${num(n)} " + if (n != 1f && unit.isNotEmpty() && !unit.endsWith("s")) unit + "s" else unit
            else -> "$servings (${amount(n * f.servingSize, unit)})"
        }
        return ChangeCard(
            verb, f.name, listOfNotNull(f.brand, amountText).joinToString(" · "),
            where, f.calories * n, f.protein * n, f.carbs * n, f.fat * n,
        )
    }

    private fun amount(q: Float, unit: String) = "${num(q)} $unit"

    // ----- food --------------------------------------------------------------------------------------------------------

    private fun FoodItem.line() = "id=$id · $name${brand?.let { " ($it)" }.orEmpty()} · per ${num(servingSize)} $servingUnit: " +
        "${num(calories)} kcal, P ${num(protein)} g, C ${num(carbs)} g, F ${num(fat)} g" +
        (if (isFavorite) " ★" else "")

    /** Every saved food (made, kept from search or synced from family) whose name shares words with [q], best first. */
    private suspend fun libraryFoods(q: String, limit: Int = 25): List<LibraryMatch.Hit<FoodItem>> {
        val words = com.bytelog.app.assistant.FoodMatcher.searchWords(q)
        val candidates = (if (words.isEmpty()) emptyList() else foods.savedFoodsMatching(words)) +
            foodDao.getOwnFoods(q, 50) + foodDao.getFoodsNamed(q)
        return LibraryMatch.rank(q, candidates.distinctBy { it.id }, { it.name }, { it.brand }, { it.useCount }, { it.isFavorite }).take(limit)
    }

    private suspend fun libraryRecipes(q: String) = mealTemplateDao?.getAllTemplates()?.first().orEmpty().let { all ->
        LibraryMatch.rank(q, all, { it.name }, { it.description }).take(10)
    }

    private fun com.bytelog.app.data.local.model.MealTemplate.line(): String {
        val perServ = totalServings.coerceAtLeast(1f)
        return "recipe_id=$id · $name · ${num(totalServings)} servings · per serving: ${num(calories / perServ)} kcal, " +
            "P ${num(protein / perServ)} g, C ${num(carbs / perServ)} g, F ${num(fat / perServ)} g"
    }

    private suspend fun searchFoods(args: JsonObject): String {
        val q = args.s("query") ?: args.s("name") ?: error("query is required")
        val own = libraryFoods(q)
        val recipes = libraryRecipes(q)
        val batches = mealPrep?.activeBatches?.first().orEmpty().let { b -> LibraryMatch.rank(q, b, { it.batch.name }).take(5) }
        val inLibrary = own.isNotEmpty() || recipes.isNotEmpty() || batches.isNotEmpty()
        // Online results only when the library has nothing, or when asked: a saved food is always the one to log
        val wantOnline = args.b("include_online") ?: !inLibrary
        val online = if (wantOnline) search.searchFoods(q).getOrNull().orEmpty().filter { o -> own.none { it.item.id == o.id } }.take(10) else emptyList()
        val out = StringBuilder()
        if (own.isNotEmpty()) {
            out.append("ALREADY IN THE USER'S LIBRARY (log one of these with log_food and its food_id; don't create a new food):\n")
            own.forEach { h -> out.append("- ").append(h.item.line()).append(if (h.exact) " · exact name match" else "").append('\n') }
        }
        if (recipes.isNotEmpty()) {
            out.append("The user's saved recipes & meals (log with salt_manage_recipes log_recipe):\n")
            recipes.forEach { out.append("- ").append(it.item.line()).append('\n') }
        }
        if (batches.isNotEmpty()) {
            out.append("Meal-prep batches in the fridge/freezer (log with salt_manage_batches log_batch_portion):\n")
            batches.forEach { h ->
                val b = h.item.batch
                out.append("- batch_id=${b.id} · ${b.name} (${b.location}) · total ${num(b.calories)} kcal\n")
            }
        }
        if (!inLibrary) out.append("Nothing in the user's library matches \"$q\". Try other words (salt_browse_library lists everything) before creating a food.\n")
        if (online.isNotEmpty()) out.append("Open Food Facts / USDA (not saved yet; logging one saves it):\n").append(online.joinToString("\n") { "- " + it.line() })
        return out.toString().trim()
    }

    /** The whole library, a page at a time: foods (most used first), recipes, or favourites. */
    private suspend fun browseLibrary(args: JsonObject): String {
        val kind = args.s("kind")?.lowercase() ?: "foods"
        val limit = (args.d("limit") ?: 150.0).toInt().coerceIn(1, 300)
        val offset = (args.d("offset") ?: 0.0).toInt().coerceAtLeast(0)
        return when (kind) {
            "recipes", "meals", "templates" -> {
                val all = mealTemplateDao?.getAllTemplates()?.first().orEmpty().sortedBy { it.name.lowercase() }
                if (all.isEmpty()) "No saved recipes or meals." else
                    "Recipes & meals ${offset + 1}–${minOf(all.size, offset + limit)} of ${all.size}:\n" +
                        all.drop(offset).take(limit).joinToString("\n") { "- " + it.line() }
            }
            "favorites", "favourites" -> {
                val favs = foodDao.getFavoriteFoods().first()
                if (favs.isEmpty()) "No favourite foods." else "Favourites (${favs.size}):\n" + favs.joinToString("\n") { "- " + it.line() }
            }
            else -> {
                val total = foodDao.getCount()
                val page = foodDao.pageFoods(limit, offset)
                if (page.isEmpty()) "No foods ${if (offset > 0) "past $offset" else "saved yet"} (library has $total)." else
                    "Library foods ${offset + 1}–${offset + page.size} of $total, most used first" +
                        (if (offset + page.size < total) " (next page: offset ${offset + page.size})" else "") + ":\n" +
                        page.joinToString("\n") { "- " + it.line() }
            }
        }
    }

    private suspend fun getFood(args: JsonObject): String {
        val f = findFood(args.s("food_id") ?: error("food_id is required"))
        return buildString {
            append(f.line())
            f.fiber?.let { append(", fiber ${num(it)} g") }
            f.barcode?.let { append(" · barcode $it") }
        }
    }

    private suspend fun updateFood(args: JsonObject): String {
        val id = args.s("food_id") ?: error("food_id is required")
        val f = foodDao.getFoodById(id) ?: error("No saved food with id $id.")
        val updated = f.copy(
            name = args.s("name") ?: f.name,
            brand = args.s("brand") ?: f.brand,
            servingSize = args.d("serving_size")?.toFloat() ?: f.servingSize,
            servingUnit = args.s("serving_unit") ?: f.servingUnit,
            calories = args.d("calories")?.toFloat() ?: f.calories,
            protein = args.d("protein")?.toFloat() ?: f.protein,
            carbs = args.d("carbs")?.toFloat() ?: f.carbs,
            fat = args.d("fat")?.toFloat() ?: f.fat,
            fiber = args.d("fiber")?.toFloat() ?: f.fiber,
        )
        foodDao.updateFood(updated)
        return "Updated food: " + updated.line()
    }

    private suspend fun deleteFood(args: JsonObject): String {
        val id = args.s("food_id") ?: error("food_id is required")
        val f = foodDao.getFoodById(id) ?: error("No saved food with id $id.")
        foods.deleteFood(id, hideOnly = false).getOrThrow()
        return "Deleted food ${f.name} (id=$id)."
    }

    private suspend fun toggleFavorite(args: JsonObject): String {
        val id = args.s("food_id") ?: error("food_id is required")
        val f = foodDao.getFoodById(id) ?: error("No saved food with id $id.")
        val target = args.b("favorite") ?: !f.isFavorite
        foodDao.setFavorite(id, target)
        return if (target) "Starred ${f.name} as a favorite." else "Removed ${f.name} from favorites."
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

    /** The saved food [args] names: by food_id, else the one library food that plainly is food_name. */
    private suspend fun foodFor(args: JsonObject): FoodItem {
        args.s("food_id")?.let { return findFood(it) }
        val name = args.s("food_name") ?: args.s("name") ?: error("food_id (or food_name) is required")
        val hits = libraryFoods(name, 8)
        val exact = hits.filter { it.exact }
        if (exact.size == 1 || (exact.isNotEmpty() && exact.map { it.item.name.lowercase() }.distinct().size == 1)) return exact.first().item
        if (hits.size == 1) return hits.first().item
        if (hits.isEmpty()) error("No food called \"$name\" in the user's library. Search with salt_search_foods first.")
        error("Several saved foods could be \"$name\"; pick one by food_id:\n" + hits.joinToString("\n") { "- " + it.item.line() })
    }

    private suspend fun logFood(args: JsonObject): String {
        val food = foodFor(args)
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

    /** The foods of a log_meal call: each item's own food and quantity. */
    private fun mealItems(args: JsonObject): List<JsonObject> {
        val items = (args["items"] as? JsonArray)?.map { it as? JsonObject ?: error("Each item needs food_id (or food_name) and quantity.") }
        if (items.isNullOrEmpty()) error("items is required: one entry per food, each with food_id (or food_name) and quantity.")
        if (items.size > MAX_MEAL_ITEMS) error("At most $MAX_MEAL_ITEMS foods in one log_meal; split the rest into another call.")
        return items
    }

    /**
     * Logs several foods to one meal and day in one go. Every food is found before anything is saved, so a food that
     * can't be found logs nothing and the model can fix that item and send the whole meal again.
     */
    private suspend fun logMeal(args: JsonObject): String {
        val items = mealItems(args)
        val date = args.s("date") ?: today().toString()
        val meal = (args.s("meal") ?: "Snacks").replaceFirstChar { it.titlecase() }
        val picked = items.mapIndexed { i, item ->
            val food = runCatching { foodFor(item) }.getOrElse { e ->
                error("Nothing was logged. Item ${i + 1} (${item.s("food_id") ?: item.s("food_name") ?: item.s("name") ?: "no food"}): ${e.message}")
            }
            food to (item.d("quantity") ?: 1.0).toFloat()
        }
        val logged = picked.map { (food, servings) ->
            FoodEntry(
                id = UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
                mealTypeId = meal.lowercase(), mealName = meal, quantity = servings * food.servingSize, unit = food.servingUnit,
                calories = food.calories * servings, protein = food.protein * servings, carbs = food.carbs * servings, fat = food.fat * servings,
                entryDate = date,
            )
        }
        foods.commitMultiAdd(logged)
        val now = System.currentTimeMillis()
        picked.groupBy { it.first.id }.values.forEach { same ->
            val food = same.first().first
            foods.rememberFood(food.copy(useCount = food.useCount + same.size, lastUsedAt = now))
        }
        return "Logged ${logged.size} food${if (logged.size == 1) "" else "s"} to $meal on $date: ${totals(logged)}\n" +
            logged.joinToString("\n") { e ->
                "- entry_id=${e.id}: ${e.foodName}, ${num(e.quantity)} ${e.unit} (${num(e.calories)} kcal, P ${num(e.protein)}, C ${num(e.carbs)}, F ${num(e.fat)})"
            }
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
        val name = args.s("name") ?: error("name is required")
        if (args.b("force") != true) {
            val same = libraryFoods(name, 10).filter { h ->
                h.exact && (args.s("brand") == null || h.item.brand == null || LibraryMatch.sameName(h.item.brand, args.s("brand")!!))
            }
            if (same.isNotEmpty()) {
                return "Not created: the user's library already has this food. Log it with log_food and this food_id instead:\n" +
                    same.joinToString("\n") { "- " + it.item.line() } +
                    "\n(Only if it is really a different food, call create_food again with force=true.)"
            }
        }
        val made = foods.createCustomFood(
            name = name, brand = args.s("brand"),
            servingSize = (args.d("serving_size") ?: 100.0).toFloat(), servingUnit = args.s("serving_unit") ?: "g",
            calories = (args.d("calories") ?: error("calories is required")).toFloat(), protein = (args.d("protein") ?: 0.0).toFloat(),
            carbs = (args.d("carbs") ?: 0.0).toFloat(), fat = (args.d("fat") ?: 0.0).toFloat(), fiber = args.d("fiber")?.toFloat(),
        ).getOrThrow()
        return "Created food: " + made.line()
    }

    // ----- recipes & meal templates --------------------------------------------------------------------------------

    private suspend fun listRecipes(args: JsonObject): String {
        val dao = mealTemplateDao ?: error("Recipes aren't available.")
        val q = args.s("query")?.lowercase()
        val all = dao.getAllTemplates().first()
            .filter { q == null || it.name.lowercase().contains(q) || (it.description?.lowercase()?.contains(q) == true) }
        if (all.isEmpty()) return if (q == null) "No saved recipes or meal templates yet." else "No saved recipes match \"$q\"."
        return "Saved recipes (${all.size}):\n" + all.take(40).joinToString("\n") { t ->
            val perServ = t.totalServings.coerceAtLeast(1f)
            "- recipe_id=${t.id} · ${t.name} · ${num(t.totalServings)} servings · per serving: ${num(t.calories / perServ)} kcal, P ${num(t.protein / perServ)} g, C ${num(t.carbs / perServ)} g, F ${num(t.fat / perServ)} g"
        }
    }

    private suspend fun getRecipe(args: JsonObject): String {
        val dao = mealTemplateDao ?: error("Recipes aren't available.")
        val id = args.s("recipe_id") ?: error("recipe_id is required")
        val t = dao.getTemplateById(id).first() ?: error("No recipe with id $id.")
        val details = recipeDetailsDao?.get(id)
        val ingredients = runCatching { json.decodeFromString<List<TemplateIngredient>>(t.foodsJson) }.getOrDefault(emptyList())
        val perServ = t.totalServings.coerceAtLeast(1f)
        return buildString {
            append("${t.name} (recipe_id=${t.id}) · ${num(t.totalServings)} servings\n")
            append("Per serving: ${num(t.calories / perServ)} kcal, P ${num(t.protein / perServ)} g, C ${num(t.carbs / perServ)} g, F ${num(t.fat / perServ)} g\n")
            if (!t.description.isNullOrBlank()) append("Description: ${t.description}\n")
            if (ingredients.isNotEmpty()) {
                append("Ingredients:\n")
                ingredients.forEach { i ->
                    append("- ${num(i.quantity)} ${i.unit} ${i.foodName} (${num(i.calories)} kcal, P ${num(i.protein)} g)\n")
                }
            }
            if (details != null) {
                details.prepTimeMinutes?.let { append("Prep: $it min ") }
                details.cookTimeMinutes?.let { append("Cook: $it min") }
                if (details.prepTimeMinutes != null || details.cookTimeMinutes != null) append("\n")
                if (!details.notes.isNullOrBlank()) append("Notes: ${details.notes}\n")
                if (details.stepsJson.isNotBlank() && details.stepsJson != "[]") {
                    append("Steps JSON: ${details.stepsJson.take(1500)}\n")
                }
            }
        }.trim()
    }

    private suspend fun logRecipe(args: JsonObject): String {
        val repo = mealTemplates ?: error("Recipes aren't available.")
        val id = args.s("recipe_id") ?: error("recipe_id is required")
        val servings = (args.d("servings") ?: args.d("quantity") ?: 1.0).toFloat()
        val meal = (args.s("meal") ?: "Dinner").replaceFirstChar { it.titlecase() }
        val date = args.s("date") ?: today().toString()
        val ok = repo.logTemplateToDiary(id, meal, meal.lowercase(), date, servings).getOrThrow()
        if (!ok) error("Could not log recipe $id.")
        return "Logged ${num(servings)} serving(s) of recipe $id to $meal on $date."
    }

    private suspend fun deleteRecipe(args: JsonObject): String {
        val repo = mealTemplates ?: error("Recipes aren't available.")
        val id = args.s("recipe_id") ?: error("recipe_id is required")
        repo.deleteTemplate(id).getOrThrow()
        return "Deleted recipe $id."
    }

    // ----- check-ins and goals -------------------------------------------------------------------------------------

    private suspend fun logWeight(args: JsonObject): String {
        val w = (args.d("weight") ?: error("weight is required")).toFloat()
        val unit = args.s("unit") ?: settings.weightUnit.first()
        val date = args.s("date") ?: today().toString()
        weight.logWeight(date, w, unit, args.d("body_fat_percentage")?.toFloat())
        return "Logged ${num(w)} $unit on $date."
    }

    private suspend fun deleteWeight(args: JsonObject): String {
        val date = args.s("date") ?: today().toString()
        weightDao.deleteByDate(date)
        return "Deleted weigh-in on $date."
    }

    private suspend fun logWater(args: JsonObject): String {
        val ml = args.d("ml") ?: args.d("oz")?.let { it * 29.5735 } ?: error("ml or oz is required")
        val date = args.s("date") ?: today().toString()
        water.quickAddWaterOz(date, (ml / 29.5735).toFloat())
        return "Logged ${num(ml)} ml of water on $date."
    }

    private suspend fun waterLogs(args: JsonObject): String {
        val dao = waterLogDao ?: error("Water logs aren't available.")
        val date = args.s("date") ?: today().toString()
        val logs = dao.getLogsForDateOnce(date)
        if (logs.isEmpty()) return "No water logged on $date."
        val totalMl = logs.sumOf { it.waterMl.toDouble() }
        return "Water on $date (total ${num(totalMl)} ml / ${num(totalMl / 29.5735)} oz):\n" +
            logs.joinToString("\n") { "- water_id=${it.id} · ${num(it.waterMl)} ml${it.containerName?.let { c -> " ($c)" }.orEmpty()}${it.loggedAt?.let { t -> " at $t" }.orEmpty()}" }
    }

    private suspend fun deleteWater(args: JsonObject): String {
        val dao = waterLogDao ?: error("Water logs aren't available.")
        val id = args.s("water_id") ?: error("water_id is required")
        dao.deleteLogById(id)
        return "Deleted water log $id."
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

    // ----- fasting, caffeine, meal-prep batches, health ------------------------------------------------------------

    private suspend fun getActiveFast(): String {
        val repo = fasting ?: error("Fasting isn't available.")
        val active = repo.activeFast.value
        if (active == null) return "No active fast right now."
        return "Active fast (id=${active.id}): type=${active.fastingType}, started=${active.startTime}, targetEnd=${active.targetEndTime ?: "none"}."
    }

    private suspend fun startFast(args: JsonObject): String {
        val repo = fasting ?: error("Fasting isn't available.")
        val startIso = args.s("start_time") ?: Instant.now().toString()
        val hours = args.d("target_hours")
        val targetEnd = hours?.let { Instant.parse(startIso).plusSeconds((it * 3600.0).toLong()).toString() }
        val type = args.s("fasting_type") ?: hours?.let { "${it.toInt()}:${(24 - it.toInt()).coerceAtLeast(0)}" } ?: "16:8"
        val log = repo.startFast(startTimeIso = startIso, targetEndTimeIso = targetEnd, fastingType = type).getOrThrow()
        return "Started fast (id=${log.id}, $type) at ${log.startTime}${log.targetEndTime?.let { ", target end $it" }.orEmpty()}."
    }

    private suspend fun endFast(): String {
        val repo = fasting ?: error("Fasting isn't available.")
        val active = repo.activeFast.value ?: error("No active fast to end.")
        val ended = repo.endFast(active.id).getOrThrow()
        return "Ended fast (id=${ended.id}) at ${ended.endTime ?: Instant.now()}."
    }

    private suspend fun fastHistory(args: JsonObject): String {
        val repo = fasting ?: error("Fasting isn't available.")
        val limit = (args.d("limit") ?: 15.0).toInt().coerceIn(1, 50)
        val list = repo.history.value.take(limit)
        if (list.isEmpty()) return "No completed fasts yet."
        return "Recent fasts:\n" + list.joinToString("\n") { f ->
            "- id=${f.id} · ${f.fastingType} · start=${f.startTime} · end=${f.endTime ?: "active"}"
        }
    }

    private suspend fun getCaffeine(args: JsonObject): String {
        val repo = caffeine ?: error("Caffeine isn't available.")
        val date = args.s("date") ?: today().toString()
        runCatching { repo.refresh(date) }
        val st = repo.status.value
            ?: return "No caffeine status available for $date yet."
        if (st.doses.isEmpty()) return "No caffeine logged on $date (bedtime threshold ${num(st.thresholdMg)} mg)."
        return "Caffeine on $date: ${num(st.totalTodayMg)} mg total, active now ${num(st.activeMgNow)} mg, at bedtime (${st.targetBedtime}) ${num(st.atBedtimeMg)} mg (${st.cutoffState}):\n" +
            st.doses.joinToString("\n") { "- ${it.name}: ${num(it.mg)} mg at ${it.at}" }
    }

    private suspend fun logCaffeine(args: JsonObject): String {
        val repo = caffeine ?: error("Caffeine isn't available.")
        val name = args.s("name") ?: "Coffee"
        val mg = (args.d("mg") ?: error("mg is required")).toFloat()
        val date = args.s("date") ?: today().toString()
        val time = args.s("time") ?: LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        val meal = args.s("meal")?.lowercase().orEmpty()
        repo.logCaffeine(name, mg, time, date, meal).getOrThrow()
        return "Logged $name (${num(mg)} mg caffeine) at $time on $date."
    }

    private suspend fun listBatches(): String {
        val repo = mealPrep ?: error("Meal prep batches aren't available.")
        val batches = repo.activeBatches.first()
        if (batches.isEmpty()) return "No active meal-prep batches in the fridge or freezer."
        return "Active meal-prep batches:\n" + batches.joinToString("\n") { s ->
            val b = s.batch
            val left = b.portions?.let { "${num(it * s.remainingFraction)}/${it} portions left" }
                ?: "${num(s.remainingFraction * 100f)}% left"
            "- batch_id=${b.id} · ${b.name} (${b.location}) · $left · total ${num(b.calories)} kcal, P ${num(b.protein)} g"
        }
    }

    private suspend fun logBatchPortion(args: JsonObject): String {
        val repo = mealPrep ?: error("Meal prep batches aren't available.")
        val id = args.s("batch_id") ?: error("batch_id is required")
        val date = args.s("date") ?: today().toString()
        val meal = (args.s("meal") ?: "Lunch").replaceFirstChar { it.titlecase() }
        val portions = args.d("portions")?.toFloat()
        val grams = args.d("grams")?.toFloat()
        val entry = repo.logFromBatch(id, date, meal.lowercase(), meal, portions ?: if (grams == null) 1f else null, grams)
            ?: error("Could not log from batch $id.")
        return "Logged ${num(entry.quantity)} ${entry.unit} of ${entry.foodName} to $meal on $date (${num(entry.calories)} kcal, P ${num(entry.protein)} g)."
    }

    private suspend fun deleteBatch(args: JsonObject): String {
        val repo = mealPrep ?: error("Meal prep batches aren't available.")
        val id = args.s("batch_id") ?: error("batch_id is required")
        repo.deleteBatch(id)
        return "Removed meal-prep batch $id."
    }

    private suspend fun healthSummary(args: JsonObject): String {
        val sync = healthSync ?: error("Health Connect summary isn't available.")
        val days = (args.d("days") ?: 7.0).toInt().coerceIn(1, 30)
        val snaps = sync.snapshots.value
        val start = today().minusDays((days - 1).toLong()).toString()
        val recent = snaps.values.filter { it.date >= start }.sortedBy { it.date }
        if (recent.isEmpty()) return "No Health Connect activity/sleep snapshots cached for the last $days days."
        return "Health Connect summary (last $days days):\n" + recent.joinToString("\n") { s ->
            buildList {
                s.steps.takeIf { it > 0 }?.let { add("$it steps") }
                s.activeCaloriesKcal.takeIf { it > 0 }?.let { add("${num(it)} active kcal") }
                s.sleepMinutes.takeIf { it > 0 }?.let { add("${num(it / 60.0)}h sleep") }
                s.restingHrBpm?.takeIf { it > 0 }?.let { add("$it bpm resting HR") }
            }.joinToString(", ").ifEmpty { "no metrics" }.let { "- ${s.date}: $it" }
        }
    }

    // ----- family ------------------------------------------------------------------------------------------------------

    private suspend fun members() = (family ?: error("Family isn't available.")).members().getOrThrow()

    private suspend fun memberNamed(args: JsonObject): com.bytelog.app.data.remote.FamilyMember {
        val all = members()
        if (all.isEmpty()) error("The user has no family members yet.")
        val key = args.s("member") ?: args.s("member_id") ?: error("member is required (a name from list_members)")
        all.firstOrNull { it.userId == key }?.let { return it }
        val k = key.lowercase()
        val hits = all.filter { m -> m.displayName.lowercase() == k || m.email?.lowercase() == k }
            .ifEmpty { all.filter { m -> m.displayName.lowercase().startsWith(k) || m.displayName.lowercase().split(' ').any { it == k } } }
        return when (hits.size) {
            1 -> hits.first()
            0 -> error("No family member called \"$key\". Family: " + all.joinToString(", ") { it.displayName })
            else -> error("Several family members match \"$key\": " + hits.joinToString(", ") { "${it.displayName} (member_id=${it.userId})" })
        }
    }

    private suspend fun listMembers(): String {
        val all = members()
        if (all.isEmpty()) return "The user has no family members or shared friends yet."
        return "Family & friends:\n" + all.joinToString("\n") { m ->
            val can = buildList {
                if (m.isFamily) add("family")
                if (m.canViewDiary) add("can see their diary")
                if (m.canWriteDiary) add("can log food for them")
                if (m.canUseFoods) add("their foods are in the user's library")
            }
            "- ${m.displayName} (member_id=${m.userId}) · ${can.joinToString(", ").ifEmpty { "no access" }}"
        }
    }

    private suspend fun memberDiary(args: JsonObject): String {
        val m = memberNamed(args)
        if (!m.canViewDiary) error("${m.displayName} hasn't shared their diary.")
        val date = args.s("date") ?: today().toString()
        val day = family!!.memberDay(m, date).getOrThrow()
        if (day.entries.isEmpty()) return "${m.displayName} has nothing logged on $date."
        return "${m.displayName}'s diary for $date:\n" + day.entries.groupBy { it.mealName }.entries.joinToString("\n") { (meal, es) ->
            "$meal:\n" + es.joinToString("\n") { "- ${it.foodName} · ${num(it.quantity)} ${it.unit} · ${num(it.calories)} kcal" }
        } + "\nTotal: " + totals(day.entries)
    }

    private suspend fun logForMember(args: JsonObject): String {
        val m = memberNamed(args)
        if (!m.canWriteDiary) error("${m.displayName} hasn't let the user add food to their diary.")
        val food = foodFor(args)
        val servings = (args.d("quantity") ?: 1.0).toFloat()
        val date = args.s("date") ?: today().toString()
        val meal = (args.s("meal") ?: "Snacks").replaceFirstChar { it.titlecase() }
        val out = family!!.logForMember(m, food, servings, date, meal.lowercase(), meal)
        if (!out.ok) error(out.error ?: "Couldn't log it for ${m.displayName}.")
        return "Logged ${num(servings * food.servingSize)} ${food.servingUnit} of ${food.name} to ${m.displayName}'s $meal on $date " +
            "(${num(food.calories * servings)} kcal, P ${num(food.protein * servings)}, C ${num(food.carbs * servings)}, F ${num(food.fat * servings)})."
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
        /** The most foods one log_meal takes. */
        const val MAX_MEAL_ITEMS = 25

        private fun mealItemsSchema() = buildJsonObject {
            put("type", JsonPrimitive("array"))
            put("description", JsonPrimitive("log_meal: the foods of the meal, one entry per food (at most $MAX_MEAL_ITEMS)"))
            put("items", schema(
                listOf("quantity"),
                "food_id" to p("string", "From salt_search_foods"),
                "food_name" to p("string", "Name of a saved food, when you have no food_id"),
                "quantity" to p("number", "Servings of that food"),
            ))
        }
        private fun actions(vararg a: String) = buildJsonObject {
            put("type", JsonPrimitive("string")); put("enum", buildJsonArray { a.forEach { add(JsonPrimitive(it)) } })
        }

        val SEARCH = ToolSpec(
            "salt_search_foods",
            "Search everything the user has saved — their own foods, products they've kept, foods synced from family, recipes & meals, " +
                "and meal-prep batches — by any words of the name, in any order. Always call this before logging or creating a food: " +
                "when the library has it, log that food_id. Open Food Facts / USDA results are added only when the library has no match " +
                "(or include_online is true).",
            schema(listOf("query"), "query" to p("string", "Food name or a few words of it"), "include_online" to p("boolean", "Also search Open Food Facts and USDA (default: only when the library has nothing)")),
        )
        val LIBRARY = ToolSpec(
            "salt_browse_library",
            "Read through the user's whole food library: kind=foods (default; every saved food, most used first, paged with offset/limit), " +
                "kind=recipes (saved recipes & meal templates) or kind=favorites. Use it when a search misses, or to see what the user usually eats.",
            schema(
                emptyList(), "kind" to actions("foods", "recipes", "favorites"),
                "offset" to p("number", "Skip this many (default 0)"), "limit" to p("number", "How many (default 150, max 300)"),
            ),
        )
        val DIARY = ToolSpec(
            "salt_get_food_diary", "The user's food diary for one day, with entry ids, meals and totals.",
            schema(emptyList(), "date" to p("string", "YYYY-MM-DD, default today")),
        )
        val SUMMARY = ToolSpec(
            "salt_get_nutrition_summary", "Daily calorie and macro totals over a date range, with the calorie goal.",
            schema(emptyList(), "start_date" to p("string", "YYYY-MM-DD"), "end_date" to p("string", "YYYY-MM-DD")),
        )
        val FOOD = ToolSpec(
            "salt_manage_food",
            "Change or inspect the diary or food library. log_food: food_id (or food_name of a saved food), quantity (servings), meal, date. " +
                "log_meal: several foods to one meal and day in one call — items (each with food_id or food_name, and quantity in servings), meal, date; " +
                "every food must be found or nothing is logged. " +
                "update_entry: entry_id and any of quantity (in entry's unit), meal, date. delete_entry: entry_id. " +
                "create_food (only for a food salt_search_foods didn't find; a food already saved under the same name is refused unless force=true): " +
                "name, brand, serving_size, serving_unit, calories, protein, carbs, fat, fiber (per serving). " +
                "get_food: food_id. update_food: food_id and any nutrition/name fields to change. delete_food: food_id. toggle_favorite: food_id, favorite (optional).",
            schema(
                listOf("action"), "action" to actions("log_food", "log_meal", "update_entry", "delete_entry", "create_food", "get_food", "update_food", "delete_food", "toggle_favorite"),
                "food_id" to p("string", "From salt_search_foods"), "entry_id" to p("string", "From the diary"),
                "quantity" to p("number", "Servings (log_food) or amount in the entry's unit (update_entry)"),
                "meal" to p("string", "Breakfast, Lunch, Dinner or Snacks"), "date" to p("string", "YYYY-MM-DD"),
                "name" to p("string", "Food name"), "brand" to p("string", "Brand"), "serving_size" to p("number", "Serving size"),
                "serving_unit" to p("string", "g, ml, cup, piece…"), "calories" to p("number", "kcal per serving"),
                "protein" to p("number", "g"), "carbs" to p("number", "g"), "fat" to p("number", "g"), "fiber" to p("number", "g"),
                "favorite" to p("boolean", "Set favorite status (for toggle_favorite)"),
                "food_name" to p("string", "log_food: name of a food already in the library, when you have no food_id"),
                "items" to mealItemsSchema(),
                "force" to p("boolean", "create_food: create even though a saved food has the same name"),
            ),
        )
        val CHECKIN = ToolSpec(
            "salt_manage_checkin",
            "Weight and water. log_weight: weight, unit (kg or lbs), date, body_fat_percentage. delete_weight: date. " +
                "log_water: ml or oz, date. get_water_logs: date. delete_water: water_id. get_weight_history: days.",
            schema(
                listOf("action"), "action" to actions("log_weight", "delete_weight", "log_water", "get_water_logs", "delete_water", "get_weight_history"),
                "weight" to p("number", "Weight"), "unit" to p("string", "kg or lbs"), "body_fat_percentage" to p("number", "Optional"),
                "ml" to p("number", "Water in ml"), "oz" to p("number", "Water in fl oz"), "water_id" to p("string", "From get_water_logs"),
                "date" to p("string", "YYYY-MM-DD"), "days" to p("number", "How far back (default 90)"),
            ),
        )
        val GOALS = ToolSpec(
            "salt_manage_goals", "The user's daily goals. get_goals, or set_goals with any of calories, protein, carbs, fat (g), water_oz.",
            schema(
                listOf("action"), "action" to actions("get_goals", "set_goals"), "calories" to p("number", "kcal"),
                "protein" to p("number", "g"), "carbs" to p("number", "g"), "fat" to p("number", "g"), "water_oz" to p("number", "fl oz"),
            ),
        )
        val RECIPES = ToolSpec(
            "salt_manage_recipes",
            "Inspect, log or delete saved recipes & meal templates (to build and save a new recipe from ingredients or a URL, use read_recipe, check_recipe and save_recipe). " +
                "list_recipes: optional query. get_recipe: recipe_id. log_recipe: recipe_id, servings, meal, date. delete_recipe: recipe_id.",
            schema(
                listOf("action"), "action" to actions("list_recipes", "get_recipe", "log_recipe", "delete_recipe"),
                "query" to p("string", "Filter recipes by name"), "recipe_id" to p("string", "From list_recipes"),
                "servings" to p("number", "Servings to log (default 1)"), "meal" to p("string", "Breakfast, Lunch, Dinner or Snacks"),
                "date" to p("string", "YYYY-MM-DD"),
            ),
        )
        val FASTING = ToolSpec(
            "salt_manage_fasting",
            "Intermittent fasting timer. get_active_fast, start_fast (optional target_hours, fasting_type e.g. 16:8), end_fast, get_fast_history (limit).",
            schema(
                listOf("action"), "action" to actions("get_active_fast", "start_fast", "end_fast", "get_fast_history"),
                "target_hours" to p("number", "Fast duration in hours (e.g. 16)"), "fasting_type" to p("string", "Protocol label e.g. 16:8, 18:6, OMAD"),
                "start_time" to p("string", "ISO-8601 start time (default now)"), "limit" to p("number", "Max history items (default 15)"),
            ),
        )
        val CAFFEINE = ToolSpec(
            "salt_manage_caffeine",
            "Track caffeine intake and active caffeine. get_caffeine (date), log_caffeine (name, mg, optional date, time HH:mm, meal).",
            schema(
                listOf("action"), "action" to actions("get_caffeine", "log_caffeine"),
                "name" to p("string", "Drink name e.g. Espresso, Cold Brew"), "mg" to p("number", "Caffeine in mg"),
                "date" to p("string", "YYYY-MM-DD"), "time" to p("string", "HH:mm 24-hour time"), "meal" to p("string", "Optional meal"),
            ),
        )
        val BATCHES = ToolSpec(
            "salt_manage_batches",
            "Meal-prep batches in the fridge/freezer. list_batches, log_batch_portion (batch_id, portions or grams, meal, date), delete_batch (batch_id).",
            schema(
                listOf("action"), "action" to actions("list_batches", "log_batch_portion", "delete_batch"),
                "batch_id" to p("string", "From list_batches"), "portions" to p("number", "Portions eaten"), "grams" to p("number", "Cooked grams eaten"),
                "meal" to p("string", "Breakfast, Lunch, Dinner or Snacks"), "date" to p("string", "YYYY-MM-DD"),
            ),
        )
        val HEALTH = ToolSpec(
            "salt_get_health_summary",
            "Read Health Connect activity, steps, active calories, sleep, and resting heart rate snapshots.",
            schema(emptyList(), "days" to p("number", "How many recent days to show (default 7, max 30)")),
        )
        val FAMILY = ToolSpec(
            "salt_manage_family",
            "The user's family & friends in Salt. list_members: who they are and what the user may do. get_member_diary: member, date. " +
                "log_for_member: log a food from the user's library into a family member's diary — member (name or member_id), " +
                "food_id (or food_name of a saved food), quantity (servings), meal, date. Search the library first, as for the user's own logging.",
            schema(
                listOf("action"), "action" to actions("list_members", "get_member_diary", "log_for_member"),
                "member" to p("string", "Their name or member_id from list_members"), "food_id" to p("string", "From salt_search_foods"),
                "food_name" to p("string", "Name of a saved food, when you have no food_id"), "quantity" to p("number", "Servings (default 1)"),
                "meal" to p("string", "Breakfast, Lunch, Dinner or Snacks"), "date" to p("string", "YYYY-MM-DD, default today"),
            ),
        )
        val TOOLS = listOf(SEARCH, LIBRARY, DIARY, SUMMARY, FOOD, CHECKIN, GOALS)
    }
}
