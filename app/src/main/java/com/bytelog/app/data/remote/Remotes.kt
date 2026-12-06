package com.bytelog.app.data.remote

import com.bytelog.app.data.caffeine.CaffeineStatus
import com.bytelog.app.data.fasting.FastingLog
import com.bytelog.app.data.fasting.FastingPreferences
import com.bytelog.app.data.fasting.FastingStats
import com.bytelog.app.data.local.model.FoodItem
import kotlinx.coroutines.async

/*
 * The parts of the app that reach beyond Room, or that are worked out rather than stored. Everything the user logs is
 * in Room on the phone; the Google Play build also mirrors Room to the Cor925 account (see docs/cor925.md), which the
 * repositories don't know about. Wired up in ByteLogApplication.
 */

/**
 * The AI features, with the user's own model and key (Settings > Research assistant): meal and food photos, label
 * scans and plain questions. See [com.bytelog.app.research.ByokDiaryAi].
 */
interface DiaryAi {
    suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String? = null): Result<PhotoMealEstimate>
    suspend fun estimateFoodPhoto(base64: String, mimeType: String = "image/jpeg", description: String? = null): Result<FoodPhotoEstimateResult>
    suspend fun scanNutritionLabel(imageBase64: String, mimeType: String = "image/jpeg"): Result<LabelScan>
    suspend fun sendChatMessage(messages: List<ChatMessageInput>): Result<ChatMessageOutput>
}

/** Food search beyond the phone: USDA FoodData Central and Open Food Facts, asked directly ([DirectFoodSearch]). */
interface FoodSearchRemote {
    /** USDA FoodData Central foods matching [query]. */
    suspend fun searchServerFoods(query: String): Result<List<FoodItem>>
    suspend fun searchOpenFoodFacts(query: String, page: Int = 1): Result<List<FoodItem>>
    suspend fun getFoodByBarcode(barcode: String): Result<FoodItem?>

    /** Both searches at the same time, the provider's foods first and a food found in both listed once. */
    suspend fun searchFoods(query: String): Result<List<FoodItem>> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return Result.success(emptyList())
        return kotlinx.coroutines.coroutineScope {
            val server = async(kotlinx.coroutines.Dispatchers.IO) { searchServerFoods(trimmed).getOrNull().orEmpty() }
            val off = async(kotlinx.coroutines.Dispatchers.IO) { searchOpenFoodFacts(trimmed, page = 1).getOrNull().orEmpty() }
            Result.success(FoodJson.mergeFoodResults(server.await(), off.await()))
        }
    }
}

/** Fasting, kept in Room ([com.bytelog.app.data.fasting.LocalFasting]). */
interface FastingRemote {
    suspend fun getCurrentFast(): Result<FastingLog?>
    suspend fun startFast(startTimeIso: String, targetEndTimeIso: String?, fastingType: String): Result<FastingLog>
    suspend fun endFast(id: String, endTimeIso: String, startTimeIso: String? = null, targetEndTimeIso: String? = null, fastingType: String? = null): Result<FastingLog>
    suspend fun updateFast(id: String, startTimeIso: String? = null, endTimeIso: String? = null, targetEndTimeIso: String? = null, fastingType: String? = null): Result<FastingLog>
    suspend fun deleteFast(id: String): Result<Unit>
    suspend fun getHistory(limit: Int = 50): Result<List<FastingLog>>
    suspend fun getHistoryRange(startDate: String, endDate: String): Result<List<FastingLog>>
    suspend fun getStats(): Result<FastingStats>
    suspend fun getPreferences(): Result<FastingPreferences>
    suspend fun updatePreferences(prefs: FastingPreferences): Result<FastingPreferences>
}

/** Caffeine, worked out from the diary ([com.bytelog.app.data.caffeine.LocalCaffeine]). */
interface CaffeineRemote {
    suspend fun getActiveCaffeine(date: String, doseMg: Float = 200f): Result<CaffeineStatus>
    suspend fun getCaffeineSettings(): Result<Pair<Float, String>>
    suspend fun updateCaffeineSettings(halfLifeHours: Float, targetBedtime: String): Result<Unit>
    suspend fun logCaffeineQuickEntry(date: String, timeHHmm: String, name: String, mg: Float, mealTypeId: String = ""): Result<Unit>
}

/** Every area's remote. */
class Remotes(
    val ai: DiaryAi,
    val search: FoodSearchRemote,
    val fasting: FastingRemote,
    val caffeine: CaffeineRemote,
)

/** Finds nothing beyond the phone (tests). */
object NoFoodSearch : FoodSearchRemote {
    override suspend fun searchServerFoods(query: String) = Result.success(emptyList<FoodItem>())
    override suspend fun searchOpenFoodFacts(query: String, page: Int) = Result.success(emptyList<FoodItem>())
    override suspend fun getFoodByBarcode(barcode: String) = Result.success<FoodItem?>(null)
}
