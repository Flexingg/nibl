package com.bytelog.app.data.discipline

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Discipline, Weekly Calorie Bank, Pre-Log Overage Warning, and Kitchen Closed settings.
 */
@Serializable
data class DisciplineConfig(
    val weeklyCalorieBankEnabled: Boolean = false,
    val preLogWarningEnabled: Boolean = true,
    /** YYYY-MM-DD when the user manually closed the kitchen. Automatically resets at midnight. */
    val kitchenClosedManualDate: String? = null,
    val kitchenAutoCloseEnabled: Boolean = false,
    val kitchenAutoCloseHour: Int = 20,
    val kitchenAutoCloseMinute: Int = 30,
    /** Auto-close only triggers if at least this many calories are logged today (confirming the day was logged). */
    val kitchenAutoCloseMinCalories: Int = 800,
    /** If the user manually reopened after auto-close today, don't immediately re-lock until tomorrow. */
    val kitchenReopenedDate: String? = null,
) {
    /**
     * True if Kitchen Closed mode is active right now.
     * Automatically reopens every day at midnight because manual/reopen dates roll over and `nowTime` resets.
     */
    fun isKitchenClosed(
        today: LocalDate = LocalDate.now(),
        nowTime: LocalTime = LocalTime.now(),
        eatenTodayCalories: Float = 0f,
    ): Boolean {
        val todayStr = today.toString()
        if (kitchenReopenedDate == todayStr) return false
        if (kitchenClosedManualDate == todayStr) return true
        if (kitchenAutoCloseEnabled) {
            val cutoff = LocalTime.of(kitchenAutoCloseHour.coerceIn(0, 23), kitchenAutoCloseMinute.coerceIn(0, 59))
            if (!nowTime.isBefore(cutoff) && eatenTodayCalories >= kitchenAutoCloseMinCalories) {
                return true
            }
        }
        return false
    }

    fun closedReason(
        today: LocalDate = LocalDate.now(),
        nowTime: LocalTime = LocalTime.now(),
        eatenTodayCalories: Float = 0f,
    ): String? {
        if (!isKitchenClosed(today, nowTime, eatenTodayCalories)) return null
        return if (kitchenClosedManualDate == today.toString()) {
            "Closed manually · reopens automatically at midnight"
        } else {
            val h = if (kitchenAutoCloseHour == 0) 12 else if (kitchenAutoCloseHour > 12) kitchenAutoCloseHour - 12 else kitchenAutoCloseHour
            val m = String.format(Locale.US, "%02d", kitchenAutoCloseMinute)
            val ampm = if (kitchenAutoCloseHour >= 12) "PM" else "AM"
            "Auto-closed after $h:$m $ampm · reopens automatically at midnight"
        }
    }
}

/**
 * Theorized weight gain warning shown before logging food that pushes the user over their daily calorie goal.
 * Uses 3,500 kcal ≈ 1 lb (7,700 kcal ≈ 1 kg).
 */
data class PreLogOverage(
    val overCalories: Float,
    val newTotalCalories: Float,
    val dailyGoal: Float,
    val theorizedGainLbs: Double,
    val theorizedGainKg: Double,
) {
    fun formattedGain(weightUnit: String): String {
        val grams = (theorizedGainKg * 1000.0).roundToInt()
        return if (weightUnit.equals("kg", ignoreCase = true)) {
            String.format(Locale.US, "+%.2f kg (+%d g)", theorizedGainKg, grams)
        } else {
            String.format(Locale.US, "+%.2f lbs (+%d g)", theorizedGainLbs, grams)
        }
    }

    companion object {
        const val KCAL_PER_LB = 3500.0
        const val KCAL_PER_KG = 7700.0

        fun evaluate(
            eatenToday: Float,
            addingCalories: Float,
            dailyGoal: Float,
        ): PreLogOverage? {
            if (dailyGoal <= 0f || addingCalories <= 0f) return null
            val newTotal = eatenToday + addingCalories
            val over = newTotal - dailyGoal
            if (over <= 1f) return null
            return PreLogOverage(
                overCalories = over,
                newTotalCalories = newTotal,
                dailyGoal = dailyGoal,
                theorizedGainLbs = over / KCAL_PER_LB,
                theorizedGainKg = over / KCAL_PER_KG,
            )
        }
    }
}

/**
 * Rolling 7-day Calorie Bank: eating slightly under earlier in the week banks calories for later days,
 * avoiding the all-or-nothing daily pass/fail spiral.
 */
data class WeeklyCalorieBank(
    val weeklyGoal: Float,
    val weeklyEaten: Float,
    /** Positive = calories banked (under budget); negative = calories over weekly pace. */
    val bankedCalories: Float,
    val daysCounted: Int,
    /** Today's effective budget = dailyGoal + bankedFromPriorDays (clamped >= 0). */
    val effectiveTodayBudget: Float,
) {
    val isAhead: Boolean get() = bankedCalories >= 0f

    fun summaryLine(): String = if (bankedCalories >= 0f) {
        String.format(Locale.US, "+%,d kcal banked (%dd)", bankedCalories.roundToInt(), daysCounted)
    } else {
        String.format(Locale.US, "-%,d kcal over bank (%dd)", abs(bankedCalories.roundToInt()), daysCounted)
    }

    companion object {
        /**
         * Computes the rolling 7-day calorie bank from [dailyTotals] (`"YYYY-MM-DD"` -> kcal).
         * Prior days with 0 logged calories are excluded from the bank delta so unlogged days don't fake a massive credit.
         */
        fun compute(
            dailyTotals: Map<String, Float>,
            dailyGoal: Float,
            today: LocalDate = LocalDate.now(),
        ): WeeklyCalorieBank {
            if (dailyGoal <= 0f) return WeeklyCalorieBank(0f, 0f, 0f, 0, 0f)
            var priorBank = 0f
            var totalEaten = 0f
            var daysCounted = 0
            for (offset in 6 downTo 1) {
                val d = today.minusDays(offset.toLong()).toString()
                val kcal = dailyTotals[d] ?: 0f
                if (kcal > 0f) {
                    priorBank += (dailyGoal - kcal)
                    totalEaten += kcal
                    daysCounted++
                }
            }
            val todayEaten = dailyTotals[today.toString()] ?: 0f
            totalEaten += todayEaten
            val totalDays = daysCounted + 1
            val currentBank = priorBank + (dailyGoal - todayEaten)
            return WeeklyCalorieBank(
                weeklyGoal = dailyGoal * 7f,
                weeklyEaten = totalEaten,
                bankedCalories = currentBank,
                daysCounted = totalDays,
                effectiveTodayBudget = (dailyGoal + priorBank).coerceAtLeast(0f),
            )
        }
    }
}
