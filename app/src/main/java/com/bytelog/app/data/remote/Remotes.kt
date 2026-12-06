package com.bytelog.app.data.remote

import com.bytelog.app.data.caffeine.CaffeineStatus
import com.bytelog.app.data.fasting.FastingLog
import com.bytelog.app.data.fasting.FastingPreferences
import com.bytelog.app.data.fasting.FastingStats
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.local.model.TemplateIngredient
import kotlinx.coroutines.async
import kotlinx.serialization.json.JsonObject

/*
 * The server side of each area of the app, as the repositories see it. Room is always where the app's data lives;
 * a remote is where it is also sent and fetched from.
 *
 *  - The `sparky` flavor binds the Sparky* implementations below (thin wrappers over [SparkyApiClient]): the
 *    self-hosted Sparky Fitness server, exactly as before.
 *  - The `play` flavor (Salt) has no server: it binds the NoServer* objects, whose [Remote.hasServer] is false
 *    and whose calls fail with [NoServerException]. Repositories check [Remote.hasServer] where the phone has to do
 *    the work itself (commit a change locally, copy a meal, create a food). Cloud backup there is the Firestore
 *    mirror of Room (see docs/cor925.md), which repositories don't know about.
 *
 * Bound per flavor in `CloudFlavor.remotes` (src/sparky and src/play), wired up in ByteLogApplication.
 */

/** There is no server in this build (the Google Play build keeps everything on the phone). */
class NoServerException(what: String = "This needs a Sparky server, which this build doesn't use") : IllegalStateException(what)

internal fun <T> noServer(what: String? = null): Result<T> = Result.failure(if (what != null) NoServerException(what) else NoServerException())

interface Remote {
    /** False when there is no server: every change is final once it is in Room. */
    val hasServer: Boolean
}

/** Diary entries and the user's food library on the server, and the server's AI for food. */
interface DiaryRemote : Remote {
    suspend fun fetchEntriesForDate(date: String): Result<List<FoodEntry>>
    suspend fun createFoodEntry(entry: FoodEntry, foodId: String?, variantId: String?, caffeineMg: Float?): Result<String>
    suspend fun updateFoodEntry(entry: FoodEntry, caffeineMg: Float?): Result<Boolean>
    suspend fun deleteFoodEntry(entryId: String): Result<Boolean>

    suspend fun copyMealFromYesterday(mealType: String, targetDate: String): Result<Boolean>
    suspend fun copyMeal(sourceDate: String, sourceMealType: String, targetDate: String, targetMealType: String): Result<Boolean>
    suspend fun copyAllFromYesterday(targetDate: String): Result<Boolean>

    suspend fun getFoodDetails(foodId: String): Result<SparkyFood>
    suspend fun foodJson(foodId: String): Result<JsonObject>
    suspend fun listMyFoods(search: String = "", page: Int = 1, perPage: Int = 50): Result<List<SparkyFood>>
    suspend fun createFoodFull(
        name: String, brand: String?, n: SparkyNutrients, barcode: String? = null, providerType: String? = null, quickFood: Boolean = false
    ): Result<SparkyFood>
    suspend fun createCustomFood(
        name: String, brand: String? = null, servingSize: Float = 100f, servingUnit: String = "g",
        calories: Float, protein: Float, carbs: Float, fat: Float, fiber: Float? = 0f
    ): Result<FoodItem>
    suspend fun updateFood(foodId: String, name: String, brand: String?, barcode: String?): Result<Unit>
    suspend fun updateFoodVariant(variantId: String, foodId: String, n: SparkyNutrients): Result<Unit>
    suspend fun updatePastEntries(foodId: String, variantId: String?): Result<Unit>
    suspend fun deleteFood(foodId: String, hideOnly: Boolean): Result<Unit>
    suspend fun createFoodVariant(foodId: String, servingSize: Float, servingUnit: String, calories: Float, protein: Float, carbs: Float, fat: Float): Result<Unit>
    suspend fun fetchFoodVariants(foodId: String): Result<List<JsonObject>>
    suspend fun addFoodImages(foodId: String, existing: List<String>, images: List<Pair<ByteArray, String>>): Result<Unit>

    suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String? = null): Result<PhotoMealEstimate>
    suspend fun estimateFoodPhoto(base64: String, mimeType: String = "image/jpeg", description: String? = null): Result<FoodPhotoEstimateResult>
    suspend fun scanNutritionLabel(imageBase64: String, mimeType: String = "image/jpeg"): Result<LabelScan>
    suspend fun sendChatMessage(messages: List<ChatMessageInput>, toolCategories: List<String>? = null): Result<ChatMessageOutput>
}

/**
 * Food search beyond the phone: the server's foods and Open Food Facts. Sparky: its own foods and Open Food Facts
 * through Sparky. Google Play: USDA FoodData Central and Open Food Facts, asked directly.
 */
interface FoodSearchRemote {
    /** The provider's foods matching [query] (Sparky's library, or USDA FoodData Central). */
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
            Result.success(SparkyApiClient.mergeFoodResults(server.await(), off.await()))
        }
    }
}

interface WaterRemote : Remote {
    suspend fun fetchWaterIntake(date: String): Result<Float>
    suspend fun fetchWaterLog(date: String): Result<List<WaterLogDto>>
    suspend fun upsertWaterIntake(date: String, changeDrinks: Int, containerId: Int? = null): Result<Float>
    suspend fun deleteWaterLog(logId: String): Result<Unit>
    suspend fun fetchWaterContainers(): Result<List<WaterContainer>>
    suspend fun createWaterContainer(name: String, volume: Float, unit: String = "ml"): Result<WaterContainer>
}

interface WeightRemote : Remote {
    suspend fun fetchWeightForDate(date: String): Result<Float?>
    suspend fun upsertWeight(date: String, weight: Float, bodyFatPercentage: Float? = null): Result<Boolean>
    suspend fun fetchWeightRange(startDate: String, endDate: String): Result<List<Pair<String, Float>>>
}

/** Meal templates (recipes are templates with extras kept on the phone; meal prep uses the food library). */
interface MealsRemote : Remote {
    suspend fun fetchMealTemplates(): Result<List<MealTemplate>>
    suspend fun createMealFromDiary(date: String, mealType: String, mealName: String, description: String? = null, isPublic: Boolean = false): Result<String>
    suspend fun createMealTemplate(
        name: String, description: String? = null, servingSize: Float = 1f, servingUnit: String = "serving",
        totalServings: Float = 1f, foods: List<TemplateIngredient>, notes: String? = null
    ): Result<String>
    suspend fun logMealTemplate(templateId: String, mealType: String, mealTypeId: String?, date: String, quantity: Float = 1f): Result<Boolean>
    suspend fun deleteMealTemplate(templateId: String): Result<Boolean>
}

interface FastingRemote : Remote {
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

interface CaffeineRemote : Remote {
    suspend fun getActiveCaffeine(date: String, doseMg: Float = 200f): Result<CaffeineStatus>
    suspend fun getCaffeineSettings(): Result<Pair<Float, String>>
    suspend fun updateCaffeineSettings(halfLifeHours: Float, targetBedtime: String): Result<Unit>
    suspend fun logCaffeineQuickEntry(date: String, timeHHmm: String, name: String, mg: Float, mealTypeId: String = ""): Result<Unit>
}

/** Goals, meal types and signing in to the server. */
interface SettingsRemote : Remote {
    suspend fun fetchGoalsForDate(date: String): Result<UserMacroGoals>
    suspend fun fetchMealTypes(): Result<List<MealType>>
    suspend fun testConnection(): ConnectionTestResult
    suspend fun signInEmail(email: String, password: String): Result<String>
}

/** Every area's remote, as one flavor binds them. */
class Remotes(
    val diary: DiaryRemote,
    val search: FoodSearchRemote,
    val water: WaterRemote,
    val weight: WeightRemote,
    val meals: MealsRemote,
    val fasting: FastingRemote,
    val caffeine: CaffeineRemote,
    val settings: SettingsRemote,
) {
    val hasServer: Boolean get() = diary.hasServer

    companion object {
        /** The self-hosted Sparky server, through [api]. */
        fun sparky(api: SparkyApiClient) = Remotes(
            diary = SparkyDiaryRemote(api), search = SparkyFoodSearchRemote(api), water = SparkyWaterRemote(api),
            weight = SparkyWeightRemote(api), meals = SparkyMealsRemote(api),
            fasting = com.bytelog.app.data.fasting.FastingApi(api), caffeine = com.bytelog.app.data.caffeine.CaffeineApi(api),
            settings = SparkySettingsRemote(api),
        )

        /**
         * No server: everything stays on the phone. [search] finds foods beyond the phone (none by default);
         * [fasting] and [caffeine] are kept in Room by the Google Play build (LocalFasting, LocalCaffeine).
         */
        fun none(
            search: FoodSearchRemote = NoServerFoodSearch,
            diary: DiaryRemote = NoServerDiary,
            fasting: FastingRemote = NoServerFasting,
            caffeine: CaffeineRemote = NoServerCaffeine,
        ) = Remotes(
            diary = diary, search = search, water = NoServerWater, weight = NoServerWeight, meals = NoServerMeals,
            fasting = fasting, caffeine = caffeine, settings = NoServerSettings,
        )
    }
}

// ----- Sparky ------------------------------------------------------------------------------------------------------

class SparkyDiaryRemote(private val api: SparkyApiClient) : DiaryRemote {
    override val hasServer = true
    override suspend fun fetchEntriesForDate(date: String) = api.fetchEntriesForDate(date)
    override suspend fun createFoodEntry(entry: FoodEntry, foodId: String?, variantId: String?, caffeineMg: Float?) =
        api.createFoodEntry(entry, foodId, variantId, caffeineMg = caffeineMg)
    override suspend fun updateFoodEntry(entry: FoodEntry, caffeineMg: Float?) = api.updateFoodEntry(entry, caffeineMg)
    override suspend fun deleteFoodEntry(entryId: String) = api.deleteFoodEntry(entryId)
    override suspend fun copyMealFromYesterday(mealType: String, targetDate: String) = api.copyMealFromYesterday(mealType, targetDate)
    override suspend fun copyMeal(sourceDate: String, sourceMealType: String, targetDate: String, targetMealType: String) =
        api.copyMeal(sourceDate, sourceMealType, targetDate, targetMealType)
    override suspend fun copyAllFromYesterday(targetDate: String) = api.copyAllFromYesterday(targetDate)
    override suspend fun getFoodDetails(foodId: String) = api.getFoodDetails(foodId)
    override suspend fun foodJson(foodId: String) = api.foodJson(foodId)
    override suspend fun listMyFoods(search: String, page: Int, perPage: Int) = api.listMyFoods(search, page, perPage)
    override suspend fun createFoodFull(name: String, brand: String?, n: SparkyNutrients, barcode: String?, providerType: String?, quickFood: Boolean) =
        api.createFoodFull(name, brand, n, barcode, providerType, quickFood)
    override suspend fun createCustomFood(
        name: String, brand: String?, servingSize: Float, servingUnit: String, calories: Float, protein: Float, carbs: Float, fat: Float, fiber: Float?
    ) = api.createCustomFood(name, brand, servingSize, servingUnit, calories, protein, carbs, fat, fiber)
    override suspend fun updateFood(foodId: String, name: String, brand: String?, barcode: String?) = api.updateFood(foodId, name, brand, barcode)
    override suspend fun updateFoodVariant(variantId: String, foodId: String, n: SparkyNutrients) = api.updateFoodVariant(variantId, foodId, n)
    override suspend fun updatePastEntries(foodId: String, variantId: String?) = api.updatePastEntries(foodId, variantId)
    override suspend fun deleteFood(foodId: String, hideOnly: Boolean) = api.deleteFood(foodId, hideOnly)
    override suspend fun createFoodVariant(foodId: String, servingSize: Float, servingUnit: String, calories: Float, protein: Float, carbs: Float, fat: Float) =
        api.createFoodVariant(foodId, servingSize, servingUnit, calories, protein, carbs, fat)
    override suspend fun fetchFoodVariants(foodId: String) = api.fetchFoodVariants(foodId)
    override suspend fun addFoodImages(foodId: String, existing: List<String>, images: List<Pair<ByteArray, String>>) = api.addFoodImages(foodId, existing, images)
    override suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String?) = api.estimateMealPhoto(images, note)
    override suspend fun estimateFoodPhoto(base64: String, mimeType: String, description: String?) = api.estimateFoodPhoto(base64, mimeType, description)
    override suspend fun scanNutritionLabel(imageBase64: String, mimeType: String) = api.scanNutritionLabel(imageBase64, mimeType)
    override suspend fun sendChatMessage(messages: List<ChatMessageInput>, toolCategories: List<String>?) = api.sendChatMessage(messages, toolCategories)
}

class SparkyFoodSearchRemote(private val api: SparkyApiClient) : FoodSearchRemote {
    override suspend fun searchServerFoods(query: String) = api.searchSparkyFoods(query)
    override suspend fun searchOpenFoodFacts(query: String, page: Int) = api.searchOpenFoodFacts(query, page)
    override suspend fun getFoodByBarcode(barcode: String) = api.getFoodByBarcode(barcode)
    override suspend fun searchFoods(query: String) = api.searchFoods(query)
}

class SparkyWaterRemote(private val api: SparkyApiClient) : WaterRemote {
    override val hasServer = true
    override suspend fun fetchWaterIntake(date: String) = api.fetchWaterIntake(date)
    override suspend fun fetchWaterLog(date: String) = api.fetchWaterLog(date)
    override suspend fun upsertWaterIntake(date: String, changeDrinks: Int, containerId: Int?) = api.upsertWaterIntake(date, changeDrinks, containerId)
    override suspend fun deleteWaterLog(logId: String) = api.deleteWaterLog(logId)
    override suspend fun fetchWaterContainers() = api.fetchWaterContainers()
    override suspend fun createWaterContainer(name: String, volume: Float, unit: String) = api.createWaterContainer(name, volume, unit)
}

class SparkyWeightRemote(private val api: SparkyApiClient) : WeightRemote {
    override val hasServer = true
    override suspend fun fetchWeightForDate(date: String) = api.fetchWeightForDate(date)
    override suspend fun upsertWeight(date: String, weight: Float, bodyFatPercentage: Float?) = api.upsertWeight(date, weight, bodyFatPercentage)
    override suspend fun fetchWeightRange(startDate: String, endDate: String) = api.fetchWeightRange(startDate, endDate)
}

class SparkyMealsRemote(private val api: SparkyApiClient) : MealsRemote {
    override val hasServer = true
    override suspend fun fetchMealTemplates() = api.fetchMealTemplates()
    override suspend fun createMealFromDiary(date: String, mealType: String, mealName: String, description: String?, isPublic: Boolean) =
        api.createMealFromDiary(date, mealType, mealName, description, isPublic)
    override suspend fun createMealTemplate(
        name: String, description: String?, servingSize: Float, servingUnit: String, totalServings: Float, foods: List<TemplateIngredient>, notes: String?
    ) = api.createMealTemplate(name, description, servingSize, servingUnit, totalServings, foods, notes)
    override suspend fun logMealTemplate(templateId: String, mealType: String, mealTypeId: String?, date: String, quantity: Float) =
        api.logMealTemplate(templateId = templateId, mealType = mealType, mealTypeId = mealTypeId, date = date, quantity = quantity)
    override suspend fun deleteMealTemplate(templateId: String) = api.deleteMealTemplate(templateId)
}

class SparkySettingsRemote(private val api: SparkyApiClient) : SettingsRemote {
    override val hasServer = true
    override suspend fun fetchGoalsForDate(date: String) = api.fetchGoalsForDate(date)
    override suspend fun fetchMealTypes() = api.fetchMealTypes()
    override suspend fun testConnection() = api.testConnection()
    override suspend fun signInEmail(email: String, password: String) = api.signInEmail(email, password)
}

// ----- No server (Google Play) ---------------------------------------------------------------------------------------

object NoServerDiary : DiaryRemote {
    private const val AI = "Sparky's AI isn't part of this build. Set up your own AI in Settings > Research assistant."
    override val hasServer = false
    override suspend fun fetchEntriesForDate(date: String) = noServer<List<FoodEntry>>()
    override suspend fun createFoodEntry(entry: FoodEntry, foodId: String?, variantId: String?, caffeineMg: Float?) = noServer<String>()
    override suspend fun updateFoodEntry(entry: FoodEntry, caffeineMg: Float?) = noServer<Boolean>()
    override suspend fun deleteFoodEntry(entryId: String) = noServer<Boolean>()
    override suspend fun copyMealFromYesterday(mealType: String, targetDate: String) = noServer<Boolean>()
    override suspend fun copyMeal(sourceDate: String, sourceMealType: String, targetDate: String, targetMealType: String) = noServer<Boolean>()
    override suspend fun copyAllFromYesterday(targetDate: String) = noServer<Boolean>()
    override suspend fun getFoodDetails(foodId: String) = noServer<SparkyFood>()
    override suspend fun foodJson(foodId: String) = noServer<JsonObject>()
    override suspend fun listMyFoods(search: String, page: Int, perPage: Int) = noServer<List<SparkyFood>>()
    override suspend fun createFoodFull(name: String, brand: String?, n: SparkyNutrients, barcode: String?, providerType: String?, quickFood: Boolean) = noServer<SparkyFood>()
    override suspend fun createCustomFood(
        name: String, brand: String?, servingSize: Float, servingUnit: String, calories: Float, protein: Float, carbs: Float, fat: Float, fiber: Float?
    ) = noServer<FoodItem>()
    override suspend fun updateFood(foodId: String, name: String, brand: String?, barcode: String?) = noServer<Unit>()
    override suspend fun updateFoodVariant(variantId: String, foodId: String, n: SparkyNutrients) = noServer<Unit>()
    override suspend fun updatePastEntries(foodId: String, variantId: String?) = noServer<Unit>()
    override suspend fun deleteFood(foodId: String, hideOnly: Boolean) = noServer<Unit>()
    override suspend fun createFoodVariant(foodId: String, servingSize: Float, servingUnit: String, calories: Float, protein: Float, carbs: Float, fat: Float) = noServer<Unit>()
    override suspend fun fetchFoodVariants(foodId: String) = noServer<List<JsonObject>>()
    override suspend fun addFoodImages(foodId: String, existing: List<String>, images: List<Pair<ByteArray, String>>) = noServer<Unit>()
    override suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String?) = noServer<PhotoMealEstimate>(AI)
    override suspend fun estimateFoodPhoto(base64: String, mimeType: String, description: String?) = noServer<FoodPhotoEstimateResult>(AI)
    override suspend fun scanNutritionLabel(imageBase64: String, mimeType: String) = noServer<LabelScan>(AI)
    override suspend fun sendChatMessage(messages: List<ChatMessageInput>, toolCategories: List<String>?) = noServer<ChatMessageOutput>(AI)
}

/** Finds nothing beyond the phone. */
object NoServerFoodSearch : FoodSearchRemote {
    override suspend fun searchServerFoods(query: String) = Result.success(emptyList<FoodItem>())
    override suspend fun searchOpenFoodFacts(query: String, page: Int) = Result.success(emptyList<FoodItem>())
    override suspend fun getFoodByBarcode(barcode: String) = Result.success<FoodItem?>(null)
}

object NoServerWater : WaterRemote {
    override val hasServer = false
    override suspend fun fetchWaterIntake(date: String) = noServer<Float>()
    override suspend fun fetchWaterLog(date: String) = noServer<List<WaterLogDto>>()
    override suspend fun upsertWaterIntake(date: String, changeDrinks: Int, containerId: Int?) = noServer<Float>()
    override suspend fun deleteWaterLog(logId: String) = noServer<Unit>()
    override suspend fun fetchWaterContainers() = noServer<List<WaterContainer>>()
    override suspend fun createWaterContainer(name: String, volume: Float, unit: String) = noServer<WaterContainer>()
}

object NoServerWeight : WeightRemote {
    override val hasServer = false
    override suspend fun fetchWeightForDate(date: String) = noServer<Float?>()
    override suspend fun upsertWeight(date: String, weight: Float, bodyFatPercentage: Float?) = noServer<Boolean>()
    override suspend fun fetchWeightRange(startDate: String, endDate: String) = noServer<List<Pair<String, Float>>>()
}

object NoServerMeals : MealsRemote {
    override val hasServer = false
    override suspend fun fetchMealTemplates() = noServer<List<MealTemplate>>()
    override suspend fun createMealFromDiary(date: String, mealType: String, mealName: String, description: String?, isPublic: Boolean) = noServer<String>()
    override suspend fun createMealTemplate(
        name: String, description: String?, servingSize: Float, servingUnit: String, totalServings: Float, foods: List<TemplateIngredient>, notes: String?
    ) = noServer<String>()
    override suspend fun logMealTemplate(templateId: String, mealType: String, mealTypeId: String?, date: String, quantity: Float) = noServer<Boolean>()
    override suspend fun deleteMealTemplate(templateId: String) = noServer<Boolean>()
}

object NoServerFasting : FastingRemote {
    override val hasServer = false
    override suspend fun getCurrentFast() = noServer<FastingLog?>()
    override suspend fun startFast(startTimeIso: String, targetEndTimeIso: String?, fastingType: String) = noServer<FastingLog>()
    override suspend fun endFast(id: String, endTimeIso: String, startTimeIso: String?, targetEndTimeIso: String?, fastingType: String?) = noServer<FastingLog>()
    override suspend fun updateFast(id: String, startTimeIso: String?, endTimeIso: String?, targetEndTimeIso: String?, fastingType: String?) = noServer<FastingLog>()
    override suspend fun deleteFast(id: String) = noServer<Unit>()
    override suspend fun getHistory(limit: Int) = noServer<List<FastingLog>>()
    override suspend fun getHistoryRange(startDate: String, endDate: String) = noServer<List<FastingLog>>()
    override suspend fun getStats() = noServer<FastingStats>()
    override suspend fun getPreferences() = noServer<FastingPreferences>()
    override suspend fun updatePreferences(prefs: FastingPreferences) = noServer<FastingPreferences>()
}

object NoServerCaffeine : CaffeineRemote {
    override val hasServer = false
    override suspend fun getActiveCaffeine(date: String, doseMg: Float) = noServer<CaffeineStatus>()
    override suspend fun getCaffeineSettings() = noServer<Pair<Float, String>>()
    override suspend fun updateCaffeineSettings(halfLifeHours: Float, targetBedtime: String) = noServer<Unit>()
    override suspend fun logCaffeineQuickEntry(date: String, timeHHmm: String, name: String, mg: Float, mealTypeId: String) = noServer<Unit>()
}

object NoServerSettings : SettingsRemote {
    override val hasServer = false
    override suspend fun fetchGoalsForDate(date: String) = noServer<UserMacroGoals>()
    override suspend fun fetchMealTypes() = noServer<List<MealType>>()
    override suspend fun testConnection() = ConnectionTestResult(isSuccess = false, message = "This build doesn't use a Sparky server")
    override suspend fun signInEmail(email: String, password: String) = noServer<String>()
}
