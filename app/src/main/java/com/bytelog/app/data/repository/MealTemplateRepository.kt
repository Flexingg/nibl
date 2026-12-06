package com.bytelog.app.data.repository

import com.bytelog.app.data.local.db.MealTemplateDao
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.data.remote.SparkyApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MealTemplateRepository(
    private val mealTemplateDao: MealTemplateDao,
    private val remote: com.bytelog.app.data.remote.MealsRemote,
    private val appScope: CoroutineScope,
    /** Without a server, the diary a template is made from or logged to (the Google Play build). */
    private val localDiary: LocalMealDiary? = null
) {
    constructor(mealTemplateDao: MealTemplateDao, api: SparkyApiClient, appScope: CoroutineScope) :
        this(mealTemplateDao, com.bytelog.app.data.remote.SparkyMealsRemote(api), appScope)

    /**
     * What a template needs from the diary when there is no server to do it: the entries of one meal (to make a
     * template from) and logging a template's foods as entries.
     */
    interface LocalMealDiary {
        suspend fun mealEntries(date: String, mealName: String): List<com.bytelog.app.data.local.model.FoodEntry>
        suspend fun logFoods(foods: List<TemplateIngredient>, scale: Float, date: String, mealTypeId: String?, mealName: String)
    }

    private val local get() = !remote.hasServer

    val templates: Flow<List<MealTemplate>> = mealTemplateDao.getAllTemplates()

    init {
        refreshTemplates()
    }

    fun refreshTemplates() {
        if (local) return
        appScope.launch(Dispatchers.IO) {
            val remoteResult = remote.fetchMealTemplates()
            if (remoteResult.isSuccess) {
                val list = remoteResult.getOrDefault(emptyList())
                if (list.isNotEmpty()) {
                    mealTemplateDao.insertTemplates(list)
                }
            }
        }
    }

    suspend fun createTemplateFromDiary(
        date: String,
        mealType: String,
        mealName: String,
        description: String? = null,
        isPublic: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        if (local) return@withContext createLocalFromDiary(date, mealName, description, isPublic)
        val result = remote.createMealFromDiary(date, mealType, mealName, description, isPublic)
        if (result.isSuccess) {
            refreshTemplates()
        }
        result
    }

    suspend fun createRecipeTemplate(
        name: String,
        description: String? = null,
        servingSize: Float = 1f,
        servingUnit: String = "serving",
        totalServings: Float = 1f,
        foods: List<TemplateIngredient>,
        notes: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (local) return@withContext Result.success(
            saveLocal(name, description, servingSize, servingUnit, totalServings, foods, isPublic = false)
        )
        val result = remote.createMealTemplate(
            name = name,
            description = description,
            servingSize = servingSize,
            servingUnit = servingUnit,
            totalServings = totalServings,
            foods = foods,
            notes = notes
        )
        if (result.isSuccess) {
            refreshTemplates()
        }
        result
    }

    suspend fun logTemplateToDiary(
        templateId: String,
        mealType: String,
        mealTypeId: String?,
        date: String,
        quantity: Float = 1f
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (local) return@withContext logLocal(templateId, mealType, mealTypeId, date, quantity)
        remote.logMealTemplate(
            templateId = templateId,
            mealType = mealType,
            mealTypeId = mealTypeId,
            date = date,
            quantity = quantity
        )
    }

    suspend fun deleteTemplate(templateId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        mealTemplateDao.deleteTemplate(templateId)
        if (local) Result.success(true) else remote.deleteMealTemplate(templateId)
    }

    // ----- no server: templates live in Room only -------------------------------------------------------------

    private suspend fun saveLocal(
        name: String, description: String?, servingSize: Float, servingUnit: String, totalServings: Float,
        foods: List<TemplateIngredient>, isPublic: Boolean
    ): String {
        val id = java.util.UUID.randomUUID().toString()
        mealTemplateDao.insertTemplates(listOf(
            MealTemplate(
                id = id, name = name, description = description, servingSize = servingSize, servingUnit = servingUnit,
                totalServings = totalServings.takeIf { it > 0f } ?: 1f,
                // The whole recipe, as Sparky reports templates (screens divide by the servings)
                calories = foods.sumOf { it.calories.toDouble() }.toFloat(),
                protein = foods.sumOf { it.protein.toDouble() }.toFloat(),
                carbs = foods.sumOf { it.carbs.toDouble() }.toFloat(),
                fat = foods.sumOf { it.fat.toDouble() }.toFloat(),
                foodsJson = foodsJson(foods),
                isPublic = isPublic, createdAt = java.time.Instant.now().toString(),
                syncStatus = MealTemplate.SYNC_STATUS_SYNCED
            )
        ))
        return id
    }

    private suspend fun createLocalFromDiary(date: String, mealName: String, description: String?, isPublic: Boolean): Result<String> {
        val diary = localDiary ?: return Result.failure(IllegalStateException("No diary to make the meal from"))
        val entries = diary.mealEntries(date, mealName)
        if (entries.isEmpty()) return Result.failure(IllegalStateException("$mealName is empty on $date"))
        val foods = entries.map {
            TemplateIngredient(it.foodId ?: it.id, it.foodName, it.quantity, it.unit, it.calories, it.protein, it.carbs, it.fat)
        }
        return Result.success(saveLocal(mealName, description, 1f, "serving", 1f, foods, isPublic))
    }

    private suspend fun logLocal(templateId: String, mealType: String, mealTypeId: String?, date: String, quantity: Float): Result<Boolean> {
        val diary = localDiary ?: return Result.failure(IllegalStateException("No diary to log to"))
        val template = mealTemplateDao.getTemplateById(templateId).first() ?: return Result.failure(IllegalStateException("Meal not found"))
        val foods = com.bytelog.app.recipes.TemplateNutrition.parseRows(template.foodsJson).mapNotNull { row ->
            val per = row.per ?: return@mapNotNull null
            val ratio = com.bytelog.app.recipes.UnitConverter.servingRatio(row.quantity, row.unit, row.servingSize ?: 1f, row.servingUnit ?: row.unit, row.name)
            TemplateIngredient(row.foodId ?: java.util.UUID.randomUUID().toString(), row.name, row.quantity, row.unit,
                per.calories * ratio, per.protein * ratio, per.carbs * ratio, per.fat * ratio)
        }
        if (foods.isEmpty()) return Result.failure(IllegalStateException("${template.name} has no foods"))
        // [quantity] servings of a template that makes totalServings
        val scale = quantity / (template.totalServings.takeIf { it > 0f } ?: 1f)
        diary.logFoods(foods, scale, date, mealTypeId, mealType)
        return Result.success(true)
    }

    companion object {
        /** A template's ingredients in the shape Sparky keeps them (`foods` of a meal), so every screen reads both alike. */
        fun foodsJson(foods: List<TemplateIngredient>): String = kotlinx.serialization.json.buildJsonArray {
            foods.forEach { ing ->
                add(kotlinx.serialization.json.buildJsonObject {
                    put("item_type", kotlinx.serialization.json.JsonPrimitive("food"))
                    put("food_id", kotlinx.serialization.json.JsonPrimitive(ing.foodId))
                    put("food_name", kotlinx.serialization.json.JsonPrimitive(ing.foodName))
                    put("quantity", kotlinx.serialization.json.JsonPrimitive(ing.quantity))
                    put("unit", kotlinx.serialization.json.JsonPrimitive(ing.unit))
                    put("serving_size", kotlinx.serialization.json.JsonPrimitive(ing.quantity))
                    put("serving_unit", kotlinx.serialization.json.JsonPrimitive(ing.unit))
                    put("calories", kotlinx.serialization.json.JsonPrimitive(ing.calories))
                    put("protein", kotlinx.serialization.json.JsonPrimitive(ing.protein))
                    put("carbs", kotlinx.serialization.json.JsonPrimitive(ing.carbs))
                    put("fat", kotlinx.serialization.json.JsonPrimitive(ing.fat))
                })
            }
        }.toString()
    }
}
