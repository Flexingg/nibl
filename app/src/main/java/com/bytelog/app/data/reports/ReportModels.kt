package com.bytelog.app.data.reports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder

data class DailyNutritionTrend(
    val date: String,
    val calories: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double = 0.0,
    val sodium: Double = 0.0,
    val sugars: Double = 0.0,
    val saturatedFat: Double = 0.0,
    val potassium: Double = 0.0,
    val cholesterol: Double = 0.0,
    val vitaminA: Double = 0.0,
    val vitaminC: Double = 0.0,
    val calcium: Double = 0.0,
    val iron: Double = 0.0,
    val caffeineMg: Double = 0.0,
    val waterMl: Double = 0.0,
    val alcoholG: Double = 0.0
)

data class HydrationNutritionDay(
    val date: String,
    val waterMl: Double = 0.0,
    val waterGoalMl: Double? = null,
    val calories: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0
)

data class FastingSessionItem(
    val id: String,
    val date: String,
    val startTime: String?,
    val endTime: String?,
    val durationHours: Double,
    val completed: Boolean
)

data class ComparePoint(
    val date: String,
    val valueA: Double?,
    val valueB: Double?
)

data class CompareReportData(
    val metricA: String,
    val metricB: String,
    val points: List<ComparePoint>,
    val correlation: Double? = null
)

data class WorkoutPrItem(
    val exerciseName: String,
    val maxWeight: Double,
    val maxReps: Int,
    val estimated1Rm: Double
)

data class MuscleGroupStat(
    val muscle: String,
    val sets: Int,
    val volume: Double
)

data class DailyWorkoutPoint(
    val date: String,
    val sessions: Int,
    val volume: Double,
    val durationMinutes: Int,
    val caloriesBurned: Double
)

data class ExerciseDashboardRemote(
    val totalWorkouts: Int = 0,
    val totalVolume: Double = 0.0,
    val totalReps: Int = 0,
    val totalSets: Int = 0,
    val totalDurationMinutes: Int = 0,
    val totalCaloriesBurned: Double = 0.0,
    val muscleGroups: List<MuscleGroupStat> = emptyList(),
    val topPrs: List<WorkoutPrItem> = emptyList(),
    val dailyPoints: List<DailyWorkoutPoint> = emptyList()
)
