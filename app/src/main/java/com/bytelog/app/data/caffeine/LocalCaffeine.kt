package com.bytelog.app.data.caffeine

import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.db.UserPrefDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.UserPref
import com.bytelog.app.data.remote.CaffeineRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Caffeine derived from the diary on the phone (Google Play build): every entry with [FoodEntry.caffeineMg] is a
 * dose at its time; settings are the "caffeine" settings group. Answers the caffeine questions
 * so [CaffeineRepository] works unchanged.
 */
class LocalCaffeine(
    private val entries: FoodEntryDao,
    private val prefs: UserPrefDao,
    /** The diary's meals, so an entry's meal id and meal name always agree. */
    private val mealTypes: com.bytelog.app.data.local.db.MealTypeDao? = null,
) : CaffeineRemote {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private suspend fun settings(): CaffeineSettings =
        prefs.get(PREFS_KEY)?.let { runCatching { json.decodeFromString(CaffeineSettings.serializer(), it.json) }.getOrNull() } ?: CaffeineSettings()

    /** The day's doses, from diary entries that carry caffeine. */
    suspend fun doses(date: String): List<CaffeineDose> = entries.getEntriesForDateOnce(date)
        .filter { (it.caffeineMg ?: 0f) > 0f && it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }
        .map { e ->
            val at = e.entryTime?.takeIf { it.isNotBlank() }?.let { "${date}T${if (it.length == 5) "$it:00" else it}" }
                ?: java.time.Instant.ofEpochMilli(e.createdAt).toString()
            CaffeineDose(at = at, mg = e.caffeineMg!!, name = e.foodName)
        }

    override suspend fun getActiveCaffeine(date: String, doseMg: Float) = withContext(Dispatchers.IO) {
        runCatching {
            val s = settings()
            CaffeineMath.buildLocalStatus(date, doses(date), s.halfLifeHours, s.targetBedtime, nextDoseMg = doseMg)
        }
    }

    override suspend fun getCaffeineSettings() = withContext(Dispatchers.IO) { runCatching { settings().let { it.halfLifeHours to it.targetBedtime } } }

    override suspend fun updateCaffeineSettings(halfLifeHours: Float, targetBedtime: String) = withContext(Dispatchers.IO) {
        runCatching {
            prefs.put(UserPref(PREFS_KEY, json.encodeToString(CaffeineSettings.serializer(), CaffeineSettings(halfLifeHours, targetBedtime))))
        }
    }

    /** A 0 kcal diary entry carrying the caffeine. */
    override suspend fun logCaffeineQuickEntry(date: String, timeHHmm: String, name: String, mg: Float, mealTypeId: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val time = timeHHmm.trim().take(5).takeIf { Regex("\\d{2}:\\d{2}").matches(it) }
                // The meal asked for, by id, with its own name; Snacks when none (or an unknown one) is given
                val meal = mealTypeId.takeIf { it.isNotBlank() }?.let { id ->
                    runCatching { mealTypes?.getAllMealTypesList() }.getOrNull()?.firstOrNull { it.id == id }
                }
                entries.insertEntry(
                    FoodEntry(
                        id = UUID.randomUUID().toString(), foodName = name.ifBlank { "Caffeine" },
                        mealTypeId = meal?.id ?: "snacks", mealName = meal?.name?.trim()?.ifBlank { null } ?: "Snacks", quantity = 1f, unit = "serving",
                        calories = 0f, protein = 0f, carbs = 0f, fat = 0f, entryDate = date.take(10),
                        entryTime = time?.let { "$it:00" }, syncStatus = FoodEntry.SYNC_STATUS_SYNCED, caffeineMg = mg,
                    )
                )
            }
        }

    companion object {
        const val PREFS_KEY = "caffeine"
    }
}
