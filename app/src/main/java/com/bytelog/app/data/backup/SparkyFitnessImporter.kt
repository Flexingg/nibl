package com.bytelog.app.data.backup

import android.content.Context
import android.net.Uri
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.local.model.RecipeDetails
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.recipes.RecipeStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Imports recipes, meals, and custom foods from a Sparky Fitness JSON export file (or directly from a Sparky Fitness
 * server API using URL + X-API-Key) into Salt's Room database (which automatically mirrors to Cor925 Firestore).
 *
 * Accepts flexible Sparky Fitness export structures:
 * - Object with `recipes`, `meals`, `meal_templates`, and/or `foods` arrays (also supports wrapped `{ "data": ... }`)
 * - Top-level JSON array of recipe/meal or food objects
 * - Single recipe JSON object
 */
object SparkyFitnessImporter {
    private val json = Json { ignoreUnknownKeys = true }

    data class ImportSummary(
        val recipesImported: Int,
        val foodsImported: Int,
        val skippedDuplicates: Int,
    )

    suspend fun importFromUri(context: Context, uri: Uri): Result<ImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Could not read selected file.")
            val app = context.applicationContext as? com.bytelog.app.ByteLogApplication
                ?: error("Database unavailable.")
            importJson(raw, app.database)
        }
    }

    /**
     * Connects directly to a Sparky Fitness server using [baseUrl] and [apiKey] (`X-API-Key`), pulls custom foods and
     * meals/recipes, and imports them into Salt's Room database.
     */
    suspend fun importFromServer(
        context: Context,
        baseUrl: String,
        apiKey: String,
        client: OkHttpClient = defaultHttpClient(),
    ): Result<ImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext as? com.bytelog.app.ByteLogApplication
                ?: error("Database unavailable.")
            importFromServer(baseUrl, apiKey, app.database, client)
        }
    }

    internal suspend fun importFromServer(
        baseUrl: String,
        apiKey: String,
        db: ByteLogDatabase,
        client: OkHttpClient = defaultHttpClient(),
    ): ImportSummary = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.startsWith("http://") || cleanBase.startsWith("https://")) {
            "Server URL must start with http:// or https://"
        }
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "API key is required." }

        fun getJson(path: String): JsonElement? {
            val req = Request.Builder()
                .url("$cleanBase$path")
                .header("X-API-Key", cleanKey)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    error("Sparky Fitness rejected the API key (HTTP ${resp.code}).")
                }
                if (resp.code == 404) return null
                if (!resp.isSuccessful) error("Sparky Fitness returned HTTP ${resp.code} for $path.")
                val body = resp.body?.string().orEmpty().trim()
                if (body.isEmpty()) return null
                return json.parseToJsonElement(body)
            }
        }

        fun extractArray(el: JsonElement?, vararg keys: String): List<JsonObject> {
            if (el == null) return emptyList()
            val arr = when (el) {
                is JsonArray -> el
                is JsonObject -> {
                    val direct = keys.firstNotNullOfOrNull { k -> el[k] as? JsonArray }
                    if (direct != null) direct
                    else {
                        val data = el["data"]
                        when (data) {
                            is JsonArray -> data
                            is JsonObject -> keys.firstNotNullOfOrNull { k -> data[k] as? JsonArray }
                            else -> null
                        }
                    }
                }
                else -> null
            } ?: return emptyList()
            return arr.mapNotNull { it as? JsonObject }
        }

        val foodsRaw = getJson("/api/foods/foods-paginated?currentPage=1&itemsPerPage=1000")
            ?: getJson("/api/foods")
        val mealsRaw = getJson("/api/meals")
        val recipesRaw = getJson("/api/recipes")

        if (foodsRaw == null && mealsRaw == null && recipesRaw == null) {
            error("Could not find Sparky Fitness food or meal endpoints at $cleanBase.")
        }

        val foodsList = extractArray(foodsRaw, "foods", "items", "custom_foods")
        val mealsList = extractArray(mealsRaw, "meals", "meal_templates", "recipes", "items") +
            extractArray(recipesRaw, "recipes", "meals", "items")

        val combined = buildJsonObject {
            put("foods", buildJsonArray { foodsList.forEach { add(it) } })
            put("recipes", buildJsonArray { mealsList.forEach { add(it) } })
        }
        importJson(combined.toString(), db)
    }

    private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun importJson(rawJson: String, db: ByteLogDatabase): ImportSummary = withContext(Dispatchers.IO) {
        val root = json.parseToJsonElement(rawJson.trim())
        val unwrapped = (root as? JsonObject)?.get("data") as? JsonObject ?: root

        val foodObjs = mutableListOf<JsonObject>()
        val recipeObjs = mutableListOf<JsonObject>()

        when (unwrapped) {
            is JsonArray -> {
                unwrapped.mapNotNull { it as? JsonObject }.forEach { obj ->
                    if (looksLikeRecipe(obj)) recipeObjs += obj else foodObjs += obj
                }
            }
            is JsonObject -> {
                fun addArray(key: String, target: MutableList<JsonObject>) {
                    (unwrapped[key] as? JsonArray)?.mapNotNull { it as? JsonObject }?.let { target += it }
                }
                addArray("foods", foodObjs)
                addArray("custom_foods", foodObjs)
                addArray("recipes", recipeObjs)
                addArray("meals", recipeObjs)
                addArray("meal_templates", recipeObjs)
                if (foodObjs.isEmpty() && recipeObjs.isEmpty()) {
                    if (looksLikeRecipe(unwrapped)) recipeObjs += unwrapped
                    else if (unwrapped.str("name") != null) foodObjs += unwrapped
                }
            }
            else -> error("Unsupported Sparky Fitness JSON format.")
        }

        val foodDao = db.foodDao()
        val templateDao = db.mealTemplateDao()
        val recipeDetailsDao = db.recipeDetailsDao()

        val allExistingFoods = foodDao.searchFoods("").first()
        val existingFoodsByKey = allExistingFoods
            .associateBy { foodKey(it.name, it.brand) }
            .toMutableMap()
        val existingFoodById = allExistingFoods.associateBy { it.id }.toMutableMap()
        val existingRecipeNames = templateDao.getAllTemplates().first()
            .map { it.name.trim().lowercase() }
            .toHashSet()

        var foodsImported = 0
        var recipesImported = 0
        var skipped = 0

        val newFoods = mutableListOf<FoodItem>()
        for (obj in foodObjs) {
            val name = obj.str("name") ?: obj.str("food_name") ?: continue
            val brand = obj.str("brand") ?: obj.str("brand_name")
            val key = foodKey(name, brand)
            if (key in existingFoodsByKey) {
                skipped++
                continue
            }
            val food = parseFood(obj, name, brand)
            newFoods += food
            existingFoodsByKey[key] = food
            existingFoodById[food.id] = food
            foodsImported++
        }
        if (newFoods.isNotEmpty()) {
            newFoods.chunked(250).forEach { foodDao.insertFoods(it) }
        }

        val extraFoods = mutableListOf<FoodItem>()
        val newTemplates = mutableListOf<MealTemplate>()
        val newDetails = mutableListOf<RecipeDetails>()

        for (obj in recipeObjs) {
            val name = obj.str("name") ?: obj.str("title") ?: obj.str("meal_name") ?: continue
            if (name.trim().lowercase() in existingRecipeNames) {
                skipped++
                continue
            }
            val servings = (obj.num("servings") ?: obj.num("total_servings") ?: obj.num("totalServings") ?: 1.0)
                .toFloat().coerceAtLeast(1f)
            val templateId = obj.str("id")?.takeIf { it.length >= 6 }?.let { "sparky-$it" } ?: UUID.randomUUID().toString()

            val ingArray = (obj["ingredients"] as? JsonArray)
                ?: (obj["foods"] as? JsonArray)
                ?: (obj["items"] as? JsonArray)
                ?: JsonArray(emptyList())

            val ingredients = mutableListOf<TemplateIngredient>()
            val rawLines = mutableListOf<String>()

            for (el in ingArray) {
                val ingObj = el as? JsonObject ?: continue
                val ingName = ingObj.str("food_name") ?: ingObj.str("foodName") ?: ingObj.str("name") ?: continue
                val ingBrand = ingObj.str("brand") ?: ingObj.str("brand_name")
                val qty = (ingObj.num("quantity") ?: ingObj.num("amount") ?: 1.0).toFloat().coerceAtLeast(0.01f)
                val unit = ingObj.str("unit") ?: ingObj.str("serving_unit") ?: "serving"

                val existingFood = ingObj.str("food_id")?.let { existingFoodById[it] }
                    ?: existingFoodsByKey[foodKey(ingName, ingBrand)]

                val kcal = ingObj.num("calories")?.toFloat() ?: existingFood?.let { it.calories * qty } ?: 0f
                val protein = ingObj.num("protein")?.toFloat() ?: existingFood?.let { it.protein * qty } ?: 0f
                val carbs = (ingObj.num("carbs") ?: ingObj.num("carbohydrates"))?.toFloat() ?: existingFood?.let { it.carbs * qty } ?: 0f
                val fat = ingObj.num("fat")?.toFloat() ?: existingFood?.let { it.fat * qty } ?: 0f

                val foodId = existingFood?.id ?: UUID.randomUUID().toString().also { generatedId ->
                    val perUnit = qty.coerceAtLeast(0.01f)
                    val f = FoodItem(
                        id = generatedId,
                        name = ingName,
                        brand = ingBrand,
                        servingSize = 1f,
                        servingUnit = unit,
                        calories = kcal / perUnit,
                        protein = protein / perUnit,
                        carbs = carbs / perUnit,
                        fat = fat / perUnit,
                    )
                    extraFoods += f
                    existingFoodsByKey[foodKey(ingName, ingBrand)] = f
                    existingFoodById[generatedId] = f
                    foodsImported++
                }

                ingredients += TemplateIngredient(
                    foodId = foodId,
                    foodName = ingName,
                    quantity = qty,
                    unit = unit,
                    calories = kcal,
                    protein = protein,
                    carbs = carbs,
                    fat = fat,
                )
                rawLines += ingObj.str("line") ?: ingObj.str("raw") ?: "${fmt(qty)} $unit $ingName"
            }

            val sumCal = ingredients.sumOf { it.calories.toDouble() }.toFloat()
            val sumPro = ingredients.sumOf { it.protein.toDouble() }.toFloat()
            val sumCarb = ingredients.sumOf { it.carbs.toDouble() }.toFloat()
            val sumFat = ingredients.sumOf { it.fat.toDouble() }.toFloat()

            // Fall back to recipe-level totals if ingredients didn't carry macros
            val totalCal = if (sumCal > 0f) sumCal else (obj.num("total_calories") ?: obj.num("calories")?.let { it * servings } ?: 0.0).toFloat()
            val totalPro = if (sumPro > 0f) sumPro else (obj.num("total_protein") ?: obj.num("protein")?.let { it * servings } ?: 0.0).toFloat()
            val totalCarb = if (sumCarb > 0f) sumCarb else (obj.num("total_carbs") ?: (obj.num("carbs") ?: obj.num("carbohydrates"))?.let { it * servings } ?: 0.0).toFloat()
            val totalFat = if (sumFat > 0f) sumFat else (obj.num("total_fat") ?: obj.num("fat")?.let { it * servings } ?: 0.0).toFloat()

            newTemplates += MealTemplate(
                id = templateId,
                name = name.trim(),
                description = obj.str("description"),
                servingSize = 1f,
                servingUnit = "serving",
                totalServings = servings,
                calories = totalCal,
                protein = totalPro,
                carbs = totalCarb,
                fat = totalFat,
                foodsJson = json.encodeToString(ingredients),
                isPublic = false,
                createdAt = obj.str("created_at") ?: Instant.now().toString(),
                syncStatus = MealTemplate.SYNC_STATUS_SYNCED,
            )

            val steps = parseSteps(obj["steps"] ?: obj["instructions"] ?: obj["directions"])
            val prepMin = (obj.int("prep_time_minutes") ?: obj.int("prep_time") ?: obj.int("prepTimeMinutes"))
            val cookMin = (obj.int("cook_time_minutes") ?: obj.int("cook_time") ?: obj.int("cookTimeMinutes"))
            val notes = obj.str("notes")
            val sourceUrl = obj.str("source_url") ?: obj.str("url")
            val imageUrl = obj.str("image_url") ?: obj.str("image")

            if (steps.isNotEmpty() || prepMin != null || cookMin != null || notes != null || sourceUrl != null || rawLines.isNotEmpty()) {
                newDetails += RecipeDetails(
                    templateId = templateId,
                    prepTimeMinutes = prepMin,
                    cookTimeMinutes = cookMin,
                    sourceUrl = sourceUrl,
                    imageUrl = imageUrl,
                    stepsJson = json.encodeToString(steps),
                    notes = notes,
                    rawIngredientLinesJson = json.encodeToString(rawLines),
                    updatedAt = System.currentTimeMillis(),
                )
            }

            existingRecipeNames += name.trim().lowercase()
            recipesImported++
        }

        if (extraFoods.isNotEmpty()) extraFoods.chunked(250).forEach { foodDao.insertFoods(it) }
        newTemplates.forEach { templateDao.insertTemplate(it) }
        newDetails.forEach { recipeDetailsDao.upsert(it) }

        ImportSummary(recipesImported = recipesImported, foodsImported = foodsImported, skippedDuplicates = skipped)
    }

    private fun looksLikeRecipe(obj: JsonObject): Boolean =
        obj["ingredients"] is JsonArray || obj["steps"] != null || obj["instructions"] != null ||
            obj["directions"] != null || obj["foods"] is JsonArray || obj["total_servings"] != null ||
            obj["servings"] != null && obj["serving_size"] == null

    private fun parseFood(obj: JsonObject, name: String, brand: String?): FoodItem {
        val defaultVariant = (obj["variants"] as? JsonArray)?.firstOrNull() as? JsonObject
        val src = defaultVariant ?: obj
        return FoodItem(
            id = obj.str("id")?.takeIf { it.length >= 6 }?.let { "sparky-food-$it" } ?: UUID.randomUUID().toString(),
            name = name.trim(),
            brand = brand?.trim()?.takeIf { it.isNotEmpty() },
            servingSize = (src.num("serving_size") ?: src.num("servingSize") ?: 100.0).toFloat().coerceAtLeast(0.01f),
            servingUnit = src.str("serving_unit") ?: src.str("servingUnit") ?: "g",
            calories = (src.num("calories") ?: 0.0).toFloat(),
            protein = (src.num("protein") ?: 0.0).toFloat(),
            carbs = (src.num("carbs") ?: src.num("carbohydrates") ?: 0.0).toFloat(),
            fat = (src.num("fat") ?: 0.0).toFloat(),
            fiber = (src.num("fiber") ?: src.num("dietary_fiber"))?.toFloat(),
            barcode = obj.str("barcode"),
        )
    }

    private fun parseSteps(el: JsonElement?): List<RecipeStep> = when (el) {
        is JsonArray -> el.mapNotNull { item ->
            val text = when (item) {
                is JsonPrimitive -> item.contentOrNull?.trim()
                is JsonObject -> item.str("text") ?: item.str("instruction") ?: item.str("step")
                else -> null
            }?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            RecipeStep(text = text)
        }
        is JsonPrimitive -> el.contentOrNull.orEmpty()
            .lines()
            .map { it.trim().removePrefix("- ").removePrefix("• ").replace(Regex("^\\d+[.)]\\s*"), "") }
            .filter { it.isNotBlank() }
            .map { line -> RecipeStep(text = line) }
        else -> emptyList()
    }

    private fun foodKey(name: String, brand: String?) =
        "${name.trim().lowercase()}|${brand?.trim()?.lowercase().orEmpty()}"

    private fun fmt(v: Float) = if (v == Math.rint(v.toDouble()).toFloat()) v.toInt().toString() else "%.1f".format(v)

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    private fun JsonObject.num(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() ?: it.contentOrNull?.toIntOrNull() }
}
