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
 * A dish cooked at home. For its first 12 hours it sits on the "Family Table", where anyone in the household can tap
 * once to log a plate; after that the leftovers move to the kitchen fridge, where they stay for 10 more days or until
 * someone says they're gone.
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
    /** When the dish leaves the table for the fridge. */
    val expiresAtMs: Long = postedAtMs + TWELVE_HOURS_MS,
    /** When the leftovers leave the fridge by themselves. */
    val fridgeUntilMs: Long = expiresAtMs + FRIDGE_MS,
) {
    enum class Stage { TABLE, FRIDGE, GONE }

    fun stage(nowMs: Long = System.currentTimeMillis()): Stage = when {
        nowMs < expiresAtMs -> Stage.TABLE
        nowMs < fridgeUntilMs -> Stage.FRIDGE
        else -> Stage.GONE
    }

    /** Still in the kitchen: on the table or in the fridge. */
    fun isActive(nowMs: Long = System.currentTimeMillis()): Boolean = stage(nowMs) != Stage.GONE

    fun onTable(nowMs: Long = System.currentTimeMillis()): Boolean = stage(nowMs) == Stage.TABLE
    fun inFridge(nowMs: Long = System.currentTimeMillis()): Boolean = stage(nowMs) == Stage.FRIDGE

    /** Hours left on the table, rounded up. */
    fun hoursLeft(nowMs: Long = System.currentTimeMillis()): Int =
        (((expiresAtMs - nowMs).coerceAtLeast(0L) + 3_599_999L) / 3_600_000L).toInt()

    /** Days left in the fridge, rounded up. */
    fun fridgeDaysLeft(nowMs: Long = System.currentTimeMillis()): Int =
        (((fridgeUntilMs - nowMs).coerceAtLeast(0L) + DAY_MS - 1) / DAY_MS).toInt()

    /** "5h left on the table" or "In the fridge · 8 days left". */
    fun whereLabel(nowMs: Long = System.currentTimeMillis()): String = when (stage(nowMs)) {
        Stage.TABLE -> "${hoursLeft(nowMs)}h left on the table"
        Stage.FRIDGE -> fridgeDaysLeft(nowMs).let { "In the fridge · $it day${if (it == 1) "" else "s"} left" }
        Stage.GONE -> "Gone"
    }

    companion object {
        const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
        const val DAY_MS = 24L * 60L * 60L * 1000L
        const val FRIDGE_DAYS = 10
        const val FRIDGE_MS = FRIDGE_DAYS * DAY_MS
        /** Oldest a dish can be and still be in the kitchen. */
        const val KITCHEN_MS = TWELVE_HOURS_MS + FRIDGE_MS
    }
}

/**
 * Manages the kitchen: the 12-hour "Family Table" and the fridge the leftovers move to for 10 days. Dishes are posted
 * by you or your family members in Firestore (`users/{ownerUid}/apps/salt/familyTable/{dishId}`), and kept on the
 * phone too so it all works offline (and without an account, where only your own dishes show).
 */
class FamilyTableRepository(
    private val context: Context,
    private val accountManager: AccountManager?,
    private val foodRepository: FoodRepository,
    private val familyRepository: FamilyRepository?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context.getSharedPreferences("salt_family_table", Context.MODE_PRIVATE)

    private val _dishes = MutableStateFlow<List<FamilyTableDish>>(loadLocal())
    val dishes: StateFlow<List<FamilyTableDish>> = _dishes.asStateFlow()

    /** Dishes someone marked as gone from the fridge (others' dishes can't be deleted from here), with when. */
    private fun hidden(): Map<String, Long> = runCatching {
        json.decodeFromString<Map<String, Long>>(prefs.getString("gone", null) ?: "{}")
    }.getOrDefault(emptyMap())

    private fun loadLocal(): List<FamilyTableDish> {
        val raw = prefs.getString("dishes", null) ?: return emptyList()
        val now = clock()
        val gone = hidden()
        return runCatching { json.decodeFromString<List<FamilyTableDish>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.isActive(now) && it.id !in gone }
            .sortedByDescending { it.postedAtMs }
    }

    private fun saveLocal(list: List<FamilyTableDish>) {
        val now = clock()
        val gone = hidden()
        val active = list.filter { it.isActive(now) && it.id !in gone }.distinctBy { it.id }.sortedByDescending { it.postedAtMs }
        _dishes.value = active
        prefs.edit().putString("dishes", json.encodeToString(active)).apply()
    }

    /** Dishes on the table right now, newest first. */
    fun onTable(nowMs: Long = clock()): List<FamilyTableDish> = _dishes.value.filter { it.onTable(nowMs) }

    /** Leftovers in the fridge right now, the ones to eat soonest first. */
    fun inFridge(nowMs: Long = clock()): List<FamilyTableDish> = _dishes.value.filter { it.inFridge(nowMs) }.sortedBy { it.fridgeUntilMs }

    /** Refreshes the kitchen (table and fridge) from your own Firestore doc + every family member's `familyTable`. */
    suspend fun refresh(): Result<List<FamilyTableDish>> = withContext(Dispatchers.IO) {
        runCatching {
            val now = clock()
            val me = accountManager?.account?.value
            val merged = LinkedHashMap<String, FamilyTableDish>()
            loadLocal().forEach { merged[it.id] = it }

            if (me != null) {
                runCatching { PlayFirebase.init(context) }
                val fs = runCatching { PlayFirebase.firestore }.getOrNull()
                if (fs != null) {
                    val uids = buildSet {
                        add(me.uid)
                        familyRepository?.members()?.getOrDefault(emptyList())?.forEach { add(it.userId) }
                    }
                    for (uid in uids) {
                        runCatching {
                            val snap = fs.collection("users").document(uid)
                                .collection("apps").document("salt").collection("familyTable")
                                // Table and fridge: anything posted within the last 12 hours + 10 days
                                .whereGreaterThan("postedAtMs", now - FamilyTableDish.KITCHEN_MS)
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
                                ).let { d -> d.copy(fridgeUntilMs = (data["fridgeUntilMs"] as? Number)?.toLong() ?: (d.expiresAtMs + FamilyTableDish.FRIDGE_MS)) }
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

    /** Posts a recipe to the Family Table for the next 12 hours (then its leftovers go in the fridge). */
    suspend fun postRecipe(template: MealTemplate, imageUrl: String? = null): Result<FamilyTableDish> = withContext(Dispatchers.IO) {
        runCatching {
            val me = accountManager?.account?.value
            val now = clock()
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
                fridgeUntilMs = now + FamilyTableDish.KITCHEN_MS,
            )
            saveLocal(_dishes.value + dish)
            upload(dish)
            dish
        }
    }

    /**
     * Takes a dish out of the kitchen ("no longer in the fridge", or cleared off the table). Your own dishes are
     * removed for the whole family; someone else's only disappear from your kitchen.
     */
    suspend fun removeDish(dish: FamilyTableDish) = withContext(Dispatchers.IO) {
        val now = clock()
        val gone = hidden().filterValues { now - it < FamilyTableDish.KITCHEN_MS + FamilyTableDish.DAY_MS } + (dish.id to now)
        prefs.edit().putString("gone", json.encodeToString(gone)).apply()
        saveLocal(_dishes.value.filterNot { it.id == dish.id })
        val me = accountManager?.account?.value ?: return@withContext
        if (dish.cookedByUid.isBlank() || dish.cookedByUid == me.uid) {
            runCatching {
                PlayFirebase.init(context)
                PlayFirebase.firestore.collection("users").document(me.uid)
                    .collection("apps").document("salt").collection("familyTable").document(dish.id)
                    .delete().await()
            }
        }
    }

    /** Puts a dish you removed by mistake back. */
    suspend fun restoreDish(dish: FamilyTableDish) = withContext(Dispatchers.IO) {
        prefs.edit().putString("gone", json.encodeToString(hidden() - dish.id)).apply()
        saveLocal(_dishes.value + dish)
        upload(dish)
    }

    /**
     * Puts food you logged on the Family Table for the next 12 hours (then the fridge), so the family can log a plate
     * of it in one tap. One food goes on as itself; several go on as one plate named after them. A serving is what
     * you logged: the same amount and nutrition.
     */
    suspend fun postEntries(entries: List<FoodEntry>): Result<FamilyTableDish> = withContext(Dispatchers.IO) {
        runCatching {
            val dish = dishFromEntries(entries, me = accountManager?.account?.value, now = clock())
            saveLocal(_dishes.value + dish)
            upload(dish)
            dish
        }
    }

    /** Saves [dish] to your Firestore kitchen so the family sees it; nothing without an account. */
    private suspend fun upload(dish: FamilyTableDish) {
        val me = accountManager?.account?.value ?: return
        if (dish.cookedByUid.isNotBlank() && dish.cookedByUid != me.uid) return
        runCatching {
            PlayFirebase.init(context)
            PlayFirebase.firestore.collection("users").document(me.uid)
                .collection("apps").document("salt").collection("familyTable").document(dish.id)
                .set(
                    mapOf(
                        "recipeId" to dish.recipeId, "name" to dish.name, "cookedByUid" to dish.cookedByUid, "cookedByName" to dish.cookedByName,
                        "caloriesPerServing" to dish.caloriesPerServing, "proteinPerServing" to dish.proteinPerServing,
                        "carbsPerServing" to dish.carbsPerServing, "fatPerServing" to dish.fatPerServing, "imageUrl" to dish.imageUrl,
                        "servingsMade" to dish.servingsMade, "postedAtMs" to dish.postedAtMs, "expiresAtMs" to dish.expiresAtMs,
                        "fridgeUntilMs" to dish.fridgeUntilMs,
                    )
                ).await()
        }
    }

    companion object {
        /** The dish [entries] make: one serving is everything logged in them, added up. */
        internal fun dishFromEntries(entries: List<FoodEntry>, me: com.bytelog.app.cloud.Account?, now: Long): FamilyTableDish {
            require(entries.isNotEmpty()) { "Nothing to put on the table" }
            return FamilyTableDish(
                id = UUID.randomUUID().toString(),
                // Not a recipe: the kitchen opens recipeId as one, so a logged food leaves it empty
                recipeId = null,
                name = plateName(entries.map { it.foodName }),
                cookedByUid = me?.uid.orEmpty(),
                cookedByName = me?.displayName?.takeIf { it.isNotBlank() } ?: me?.email?.substringBefore('@') ?: "You",
                caloriesPerServing = entries.sumOf { it.calories.toDouble() }.toFloat(),
                proteinPerServing = entries.sumOf { it.protein.toDouble() }.toFloat(),
                carbsPerServing = entries.sumOf { it.carbs.toDouble() }.toFloat(),
                fatPerServing = entries.sumOf { it.fat.toDouble() }.toFloat(),
                servingsMade = 1f,
                postedAtMs = now,
                expiresAtMs = now + FamilyTableDish.TWELVE_HOURS_MS,
                fridgeUntilMs = now + FamilyTableDish.KITCHEN_MS,
            )
        }

        /** "Chili", "Chili & cornbread", "Chili, cornbread & salad", or the first three and "+2 more". */
        internal fun plateName(names: List<String>): String {
            val clean = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            return when {
                clean.isEmpty() -> "Family Meal"
                clean.size == 1 -> clean[0]
                clean.size <= 3 -> clean.dropLast(1).joinToString(", ") + " & " + clean.last()
                else -> clean.take(3).joinToString(", ") + " +${clean.size - 3} more"
            }
        }
    }

    /** Logs [servings] of a dish from the table or the fridge straight into the current user's diary. */
    suspend fun logFromTable(
        dish: FamilyTableDish,
        servings: Float,
        mealName: String = defaultMealForNow(),
        date: String = LocalDate.now().toString(),
        mealTypeId: String? = null,
    ): FoodEntry = withContext(Dispatchers.IO) {
        val cleanMeal = mealName.replaceFirstChar { it.titlecase() }
        val where = if (dish.inFridge(clock())) "Fridge" else "Family Table"
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(),
            foodId = dish.recipeId,
            foodName = dish.name,
            brandName = "$where · ${dish.cookedByName}",
            mealTypeId = mealTypeId ?: cleanMeal.lowercase(),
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
