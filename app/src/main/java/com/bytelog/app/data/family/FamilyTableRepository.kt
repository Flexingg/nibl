package com.bytelog.app.data.family

import android.content.Context
import com.bytelog.app.cloud.AccountManager
import com.bytelog.app.cloud.PlayFirebase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

/**
 * A dish placed on the "Family Table" for 12 hours so anyone in the household can tap once to log their portion.
 */
@Serializable
data class FamilyTableDish(
    val id: String = UUID.randomUUID().toString(),
    val recipeId: String? = null,
    val name: String,
    val cookedByUid: String = "",
    val cookedByName: String = "You",
    val caloriesPerServing: Float = 0f,
    val proteinPerServing: Float = 0f,
    val carbsPerServing: Float = 0f,
    val fatPerServing: Float = 0f,
    val imageUrl: String? = null,
    val servingsMade: Float = 1f,
    val postedAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = postedAtMs + TWELVE_HOURS_MS,
) {
    fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean = expiresAtMs > nowMs

    fun hoursLeft(nowMs: Long = System.currentTimeMillis()): Int =
        (((expiresAtMs - nowMs).coerceAtLeast(0L) + 3_599_999L) / 3_600_000L).toInt()

    companion object {
        const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
    }
}

/**
 * Manages the 12-hour "Family Table": dishes posted by you or your family members in Firestore
 * (`users/{ownerUid}/familyTable/{dishId}`), plus local persistence so it works offline too.
 */
class FamilyTableRepository(
    private val context: Context,
    private val accountManager: AccountManager,
    private val foodRepository: FoodRepository,
    private val familyRepository: FamilyRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context.getSharedPreferences("salt_family_table", Context.MODE_PRIVATE)

    private val _dishes = MutableStateFlow<List<FamilyTableDish>>(loadLocal())
    val dishes: StateFlow<List<FamilyTableDish>> = _dishes.asStateFlow()

    private fun loadLocal(): List<FamilyTableDish> {
        val raw = prefs.getString("dishes", null) ?: return emptyList()
        val now = System.currentTimeMillis()
        return runCatching { json.decodeFromString<List<FamilyTableDish>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.isActive(now) }
            .sortedByDescending { it.postedAtMs }
    }

    private fun saveLocal(list: List<FamilyTableDish>) {
        val now = System.currentTimeMillis()
        val active = list.filter { it.isActive(now) }.sortedByDescending { it.postedAtMs }
        _dishes.value = active
        prefs.edit().putString("dishes", json.encodeToString(active)).apply()
    }

    /** Refreshes active (< 12h) dishes from your own Firestore doc + every family member's `familyTable`. */
    suspend fun refresh(): Result<List<FamilyTableDish>> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val me = accountManager.account.value
            val merged = LinkedHashMap<String, FamilyTableDish>()
            loadLocal().forEach { merged[it.id] = it }

            if (me != null) {
                runCatching { PlayFirebase.init(context) }
                val fs = runCatching { PlayFirebase.firestore }.getOrNull()
                if (fs != null) {
                    val uids = buildSet {
                        add(me.uid)
                        familyRepository.members().getOrDefault(emptyList()).forEach { add(it.userId) }
                    }
                    for (uid in uids) {
                        runCatching {
                            val snap = fs.collection("users").document(uid)
                                .collection("apps").document("salt").collection("familyTable")
                                .whereGreaterThan("expiresAtMs", now)
                                .get()
                                .await()
                            for (doc in snap.documents) {
                                val data = doc.data ?: continue
                                val dish = FamilyTableDish(
                                    id = doc.id,
                                    recipeId = data["recipeId"] as? String,
                                    name = (data["name"] as? String).orEmpty().ifBlank { "Family Meal" },
                                    cookedByUid = (data["cookedByUid"] as? String) ?: uid,
                                    cookedByName = (data["cookedByName"] as? String).orEmpty().ifBlank { "Family" },
                                    caloriesPerServing = (data["caloriesPerServing"] as? Number)?.toFloat() ?: 0f,
                                    proteinPerServing = (data["proteinPerServing"] as? Number)?.toFloat() ?: 0f,
                                    carbsPerServing = (data["carbsPerServing"] as? Number)?.toFloat() ?: 0f,
                                    fatPerServing = (data["fatPerServing"] as? Number)?.toFloat() ?: 0f,
                                    imageUrl = data["imageUrl"] as? String,
                                    servingsMade = (data["servingsMade"] as? Number)?.toFloat() ?: 1f,
                                    postedAtMs = (data["postedAtMs"] as? Number)?.toLong() ?: now,
                                    expiresAtMs = (data["expiresAtMs"] as? Number)?.toLong() ?: (now + FamilyTableDish.TWELVE_HOURS_MS),
                                )
                                if (dish.isActive(now)) merged[dish.id] = dish
                            }
                        }
                    }
                }
            }
            val result = merged.values.filter { it.isActive(now) }.sortedByDescending { it.postedAtMs }
            saveLocal(result)
            result
        }
    }

    /** Posts a recipe to the Family Table for the next 12 hours. */
    suspend fun postRecipe(template: MealTemplate, imageUrl: String? = null): Result<FamilyTableDish> = withContext(Dispatchers.IO) {
        runCatching {
            val me = accountManager.account.value
            val now = System.currentTimeMillis()
            val servings = template.totalServings.coerceAtLeast(1f)
            val dish = FamilyTableDish(
                id = UUID.randomUUID().toString(),
                recipeId = template.id,
                name = template.name,
                cookedByUid = me?.uid.orEmpty(),
                cookedByName = me?.displayName?.takeIf { it.isNotBlank() } ?: me?.email?.substringBefore('@') ?: "You",
                caloriesPerServing = template.calories / servings,
                proteinPerServing = template.protein / servings,
                carbsPerServing = template.carbs / servings,
                fatPerServing = template.fat / servings,
                imageUrl = imageUrl,
                servingsMade = servings,
                postedAtMs = now,
                expiresAtMs = now + FamilyTableDish.TWELVE_HOURS_MS,
            )
            saveLocal(_dishes.value + dish)

            if (me != null) {
                runCatching {
                    PlayFirebase.init(context)
                    PlayFirebase.firestore.collection("users").document(me.uid)
                        .collection("apps").document("salt").collection("familyTable").document(dish.id)
                        .set(
                            mapOf(
                                "recipeId" to dish.recipeId,
                                "name" to dish.name,
                                "cookedByUid" to dish.cookedByUid,
                                "cookedByName" to dish.cookedByName,
                                "caloriesPerServing" to dish.caloriesPerServing,
                                "proteinPerServing" to dish.proteinPerServing,
                                "carbsPerServing" to dish.carbsPerServing,
                                "fatPerServing" to dish.fatPerServing,
                                "imageUrl" to dish.imageUrl,
                                "servingsMade" to dish.servingsMade,
                                "postedAtMs" to dish.postedAtMs,
                                "expiresAtMs" to dish.expiresAtMs,
                            )
                        ).await()
                }
            }
            dish
        }
    }

    suspend fun removeDish(dish: FamilyTableDish) = withContext(Dispatchers.IO) {
        saveLocal(_dishes.value.filterNot { it.id == dish.id })
        val me = accountManager.account.value ?: return@withContext
        if (dish.cookedByUid.isBlank() || dish.cookedByUid == me.uid) {
            runCatching {
                PlayFirebase.init(context)
                PlayFirebase.firestore.collection("users").document(me.uid)
                    .collection("apps").document("salt").collection("familyTable").document(dish.id)
                    .delete().await()
            }
        }
    }

    /** Logs [servings] of a Family Table dish straight into the current user's diary. */
    suspend fun logFromTable(
        dish: FamilyTableDish,
        servings: Float,
        mealName: String = defaultMealForNow(),
        date: String = LocalDate.now().toString(),
    ): FoodEntry = withContext(Dispatchers.IO) {
        val cleanMeal = mealName.replaceFirstChar { it.titlecase() }
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(),
            foodId = dish.recipeId,
            foodName = dish.name,
            brandName = "Family Table · ${dish.cookedByName}",
            mealTypeId = cleanMeal.lowercase(),
            mealName = cleanMeal,
            quantity = servings,
            unit = "serving",
            calories = dish.caloriesPerServing * servings,
            protein = dish.proteinPerServing * servings,
            carbs = dish.carbsPerServing * servings,
            fat = dish.fatPerServing * servings,
            entryDate = date,
        )
        foodRepository.commitMultiAdd(listOf(entry))
        entry
    }

    private fun defaultMealForNow(): String {
        val hour = java.time.LocalTime.now().hour
        return when {
            hour < 11 -> "Breakfast"
            hour < 15 -> "Lunch"
            hour < 17 -> "Snacks"
            else -> "Dinner"
        }
    }
}
