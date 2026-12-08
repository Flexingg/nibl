package com.bytelog.wear.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToInt

/** Shared JSON serializer with lenient decoding so minor version skew between phone and watch stays safe. */
val WearJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
}

@Serializable
data class WearMealOption(
    val id: String,
    val name: String
)

@Serializable
data class WearNudgeConfig(
    val enabled: Boolean = false,
    /** Remind to drink water if no water logged in this many hours (0 = off). */
    val waterIntervalHours: Int = 3,
    /** Remind to log a meal if 0 kcal logged by this hour of day (24h, 0 = off). */
    val mealCheckinHour: Int = 14,
    val quietStartHour: Int = 21,
    val quietEndHour: Int = 8,
)

/** Snapshot of today's nutrition pushed from phone to watch. */
@Serializable
data class WearTodaySummary(
    val date: String = "",
    val eaten: Int = 0,
    val goal: Int = 2000,
    val protein: Int = 0,
    val proteinGoal: Int = 150,
    val carbs: Int = 0,
    val carbsGoal: Int = 200,
    val fat: Int = 0,
    val fatGoal: Int = 65,
    val waterOz: Float = 0f,
    val waterGoalOz: Float = 64f,
    val bottleOz: Float = 16f,
    val suggestedMealId: String = "lunch",
    val suggestedMealName: String = "Lunch",
    val meals: List<WearMealOption> = defaultMeals(),
    val updatedAt: Long = 0L,
    val nudgeConfig: WearNudgeConfig = WearNudgeConfig(),
    val kitchenClosed: Boolean = false,
) {
    val left: Int get() = (goal - eaten).coerceAtLeast(0)
    val over: Int get() = (eaten - goal).coerceAtLeast(0)
    val calorieProgress: Float get() = if (goal > 0) (eaten.toFloat() / goal).coerceIn(0f, 1f) else 0f

    companion object {
        fun defaultMeals(): List<WearMealOption> = listOf(
            WearMealOption("breakfast", "Breakfast"),
            WearMealOption("lunch", "Lunch"),
            WearMealOption("dinner", "Dinner"),
            WearMealOption("snacks", "Snack")
        )

        fun encode(summary: WearTodaySummary): String = WearJson.encodeToString(summary)
        fun decode(raw: String): WearTodaySummary? = runCatching { WearJson.decodeFromString<WearTodaySummary>(raw) }.getOrNull()
    }
}

@Serializable
data class WearMacros(
    val calories: Int,
    val protein: Int,
    val carbs: Int,
    val fat: Int
)

/** Precomputed conversion metadata for one valid unit of a food so the watch can adjust portions with zero latency. */
@Serializable
data class WearUnitOption(
    val unit: String,
    /** Ratio of 1 [unit] relative to the food's reference serving (same as FoodItem.servingRatio(1f, unit)). */
    val ratioPerUnit: Float,
    /** Step size below 50 (for fine units like g/ml) or standard step (e.g. 0.5). */
    val stepSmall: Float = 0.5f,
    /** Step size at/above 50 (for fine units like g/ml) or standard step. */
    val stepLarge: Float = 0.5f,
    /** Quick-tap amounts for this unit (e.g. [0.5, 1, 1.5, 2] or [50, 100, 150, 200]). */
    val quickAmounts: List<Float> = listOf(0.5f, 1f, 1.5f, 2f),
    /** True for g/ml/mg where whole numbers look best. */
    val isFine: Boolean = false
)

@Serializable
data class WearFoodMatch(
    val id: String,
    val name: String,
    val brand: String? = null,
    val servingSize: Float = 100f,
    val servingUnit: String = "g",
    val baseCalories: Float = 0f,
    val baseProtein: Float = 0f,
    val baseCarbs: Float = 0f,
    val baseFat: Float = 0f,
    val householdServings: String? = null,
    val defaultQuantity: Float = 1f,
    val defaultUnit: String = "serving",
    val units: List<WearUnitOption> = emptyList()
) {
    fun unitOption(unit: String): WearUnitOption? =
        units.firstOrNull { it.unit.equals(unit, ignoreCase = true) }

    fun ratioFor(quantity: Float, unit: String): Float {
        val opt = unitOption(unit)
        if (opt != null && opt.ratioPerUnit > 0f) return quantity * opt.ratioPerUnit
        if (unit.equals("serving", ignoreCase = true)) return quantity
        if (unit.equals(servingUnit, ignoreCase = true) && servingSize > 0f) return quantity / servingSize
        return quantity
    }

    fun macrosFor(quantity: Float, unit: String): WearMacros {
        val ratio = ratioFor(quantity, unit).coerceAtLeast(0f)
        return WearMacros(
            calories = (baseCalories * ratio).roundToInt(),
            protein = (baseProtein * ratio).roundToInt(),
            carbs = (baseCarbs * ratio).roundToInt(),
            fat = (baseFat * ratio).roundToInt()
        )
    }

    /** Converts [quantity] in [fromUnit] into the equivalent amount in [toUnit]. */
    fun convert(quantity: Float, fromUnit: String, toUnit: String): Float {
        if (fromUnit.equals(toUnit, ignoreCase = true)) return quantity
        val toOpt = unitOption(toUnit)
        val toRatio = toOpt?.ratioPerUnit ?: return 1f
        if (toRatio <= 0f) return 1f
        val raw = ratioFor(quantity, fromUnit) / toRatio
        return if (toOpt.isFine) {
            raw.roundToInt().toFloat().coerceAtLeast(1f)
        } else {
            val quarter = (raw * 4f).roundToInt() / 4f
            if (quarter > 0f && abs(raw - quarter) <= quarter * 0.02f) quarter
            else ((raw * 100f).roundToInt() / 100f).coerceAtLeast(0.05f)
        }
    }

    fun stepFor(quantity: Float, unit: String): Float {
        val opt = unitOption(unit) ?: return 0.5f
        return if (opt.isFine) {
            if (quantity < 50f) opt.stepSmall else opt.stepLarge
        } else {
            opt.stepSmall
        }
    }

    fun adjustQuantity(current: Float, unit: String, deltaSteps: Int): Float {
        val opt = unitOption(unit)
        val step = stepFor(current, unit)
        val next = current + (step * deltaSteps)
        val minVal = if (opt?.isFine == true) 1f else 0.25f
        val clamped = next.coerceAtLeast(minVal)
        return if (opt?.isFine == true) {
            clamped.roundToInt().toFloat()
        } else {
            ((clamped * 20f).roundToInt() / 20f).coerceAtLeast(0.25f)
        }
    }
}

@Serializable
data class WearAskRequest(
    val requestId: String,
    val prompt: String,
    val web: Boolean = false
)

@Serializable
data class WearPendingApproval(
    val requestId: String,
    val summary: String,
    val items: List<String> = emptyList()
)

@Serializable
data class WearApprovalDecision(
    val requestId: String,
    val approved: Boolean
)

@Serializable
data class WearAskReply(
    val requestId: String,
    val answer: String,
    val options: List<String> = emptyList(),
    val error: String? = null,
    val summary: WearTodaySummary? = null
)

@Serializable
data class WearSearchRequest(
    val requestId: String,
    val query: String
)

@Serializable
data class WearSearchResponse(
    val requestId: String,
    val query: String,
    val suggestedMealId: String = "lunch",
    val suggestedMealName: String = "Lunch",
    val meals: List<WearMealOption> = WearTodaySummary.defaultMeals(),
    val matches: List<WearFoodMatch> = emptyList(),
    val error: String? = null
)

@Serializable
data class WearLogFoodRequest(
    val requestId: String,
    val food: WearFoodMatch,
    val quantity: Float,
    val unit: String,
    val mealTypeId: String,
    val mealName: String
)

@Serializable
data class WearLogFoodResponse(
    val requestId: String,
    val success: Boolean,
    val entryId: String? = null,
    val foodName: String = "",
    val portionLabel: String = "",
    val calories: Int = 0,
    val mealName: String = "",
    val error: String? = null,
    val summary: WearTodaySummary? = null
)

@Serializable
data class WearUndoRequest(
    val requestId: String,
    val entryId: String
)

@Serializable
data class WearUndoResponse(
    val requestId: String,
    val success: Boolean,
    val foodName: String = "",
    val summary: WearTodaySummary? = null
)
