package com.bytelog.app.wear

import com.bytelog.app.ByteLogApplication
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.quick.QuickFoodActions
import com.bytelog.app.widget.WidgetDataLoader
import com.bytelog.wear.shared.WearMealOption
import com.bytelog.wear.shared.WearPaths
import com.bytelog.wear.shared.WearTodaySummary
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

/**
 * Publishes today's nutrition summary from the phone to connected Wear OS watches via the Data Layer.
 * Safe no-op when Google Play Services / Wear OS isn't installed on the phone.
 */
object WearSync {

    suspend fun buildSummary(app: ByteLogApplication): WearTodaySummary {
        val data = WidgetDataLoader.load(app)
        val meals = app.foodRepository.getAllMealTypes().first().ifEmpty { MealType.DEFAULT_MEAL_TYPES }
        val suggested = QuickFoodActions.mealNow(app.foodRepository)
        val nudgeConfig = app.settingsRepository.wearNudgeConfig.first()
        val discipline = app.settingsRepository.disciplineConfig.first()
        return WearTodaySummary(
            date = data.date,
            eaten = data.eaten,
            goal = data.goal,
            protein = data.protein,
            proteinGoal = data.proteinGoal,
            carbs = data.carbs,
            carbsGoal = data.carbsGoal,
            fat = data.fat,
            fatGoal = data.fatGoal,
            waterOz = data.waterOz,
            waterGoalOz = data.waterGoalOz,
            bottleOz = data.bottleOz,
            suggestedMealId = suggested.id,
            suggestedMealName = suggested.name,
            meals = meals.map { WearMealOption(id = it.id, name = it.name) },
            updatedAt = System.currentTimeMillis(),
            nudgeConfig = nudgeConfig,
            kitchenClosed = discipline.isKitchenClosed(eatenTodayCalories = data.eaten.toFloat()),
        )
    }

    suspend fun pushToday(app: ByteLogApplication): WearTodaySummary? {
        val summary = runCatching { buildSummary(app) }.getOrNull() ?: return null
        runCatching {
            val request = PutDataMapRequest.create(WearPaths.DATA_TODAY).apply {
                dataMap.putString(WearPaths.DATA_KEY_JSON, WearTodaySummary.encode(summary))
                dataMap.putLong(WearPaths.DATA_KEY_UPDATED_AT, summary.updatedAt)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(app).putDataItem(request).await()
        }
        return summary
    }
}
