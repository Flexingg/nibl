package com.bytelog.app.data.repository

import kotlin.math.roundToInt
import com.bytelog.app.data.local.db.WeightDao
import com.bytelog.app.data.local.model.WeightEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Weigh-ins, kept in Room. */
class WeightRepository(
    private val weightDao: WeightDao,
    private val settingsRepository: SettingsRepository,
    private val appScope: CoroutineScope
) {
    companion object {
        const val LBS_TO_KG = 0.45359237f
        const val KG_TO_LBS = 2.20462262f
    }

    val weightUnit: Flow<String> = settingsRepository.weightUnit

    fun getWeightForDate(date: String): Flow<WeightEntry?> {
        return weightDao.getWeightForDate(date)
    }

    fun getLatestWeightOnOrBefore(date: String): Flow<WeightEntry?> {
        return weightDao.getLatestWeightOnOrBefore(date)
    }

    fun getWeightsInRange(startDate: String, endDate: String): Flow<List<WeightEntry>> {
        return weightDao.getWeightsInRange(startDate, endDate)
    }

    fun getAllWeights(): Flow<List<WeightEntry>> {
        return weightDao.getAllWeights()
    }

    suspend fun saveWeightUnit(newUnit: String) = withContext(Dispatchers.IO) {
        val oldUnit = settingsRepository.weightUnit.first()
        if (!oldUnit.equals(newUnit, ignoreCase = true)) {
            val allWeights = weightDao.getAllWeightsList()
            if (allWeights.isNotEmpty()) {
                val converted = allWeights.map { entry ->
                    val newWeight = if (newUnit.equals("lbs", ignoreCase = true)) {
                        entry.weight * KG_TO_LBS
                    } else {
                        entry.weight * LBS_TO_KG
                    }
                    entry.copy(
                        weight = (newWeight * 10).roundToInt() / 10f,
                        unit = newUnit,
                        updatedAt = System.currentTimeMillis()
                    )
                }
                weightDao.insertOrUpdateAll(converted)
            }
            settingsRepository.saveWeightUnit(newUnit)
        }
    }

    /** Called with each weigh-in logged here (date, kg, body fat %): writes it to Health Connect when that's on. */
    @Volatile var afterLog: (suspend (date: String, kg: Double, bodyFat: Double?) -> Unit)? = null

    fun logWeight(date: String, weight: Float, unit: String? = null, bodyFatPercentage: Float? = null, fromHealthConnect: Boolean = false) {
        appScope.launch(Dispatchers.IO) {
            val resolvedUnit = unit ?: settingsRepository.weightUnit.first()
            val entry = WeightEntry(
                entryDate = date,
                weight = weight,
                unit = resolvedUnit,
                bodyFatPercentage = bodyFatPercentage,
                syncStatus = WeightEntry.SYNC_STATUS_SYNCED,
                updatedAt = System.currentTimeMillis()
            )
            weightDao.insertOrUpdate(entry)

            // Not one read from Health Connect: it's there already (Health Connect takes kg, whatever the phone shows)
            val weightInKg = if (resolvedUnit.equals("lbs", ignoreCase = true)) weight * LBS_TO_KG else weight
            if (!fromHealthConnect) runCatching { afterLog?.invoke(date, weightInKg.toDouble(), bodyFatPercentage?.toDouble()) }
        }
    }

    /** Settles weigh-ins older versions left waiting for a server. Always 0: nothing waits now. */
    suspend fun pushPendingWeights(): Int = withContext(Dispatchers.IO) {
        weightDao.getPendingWeights().forEach { weightDao.insertOrUpdate(it.copy(syncStatus = WeightEntry.SYNC_STATUS_SYNCED)) }
        0
    }

    suspend fun countPending(): Int = withContext(Dispatchers.IO) { weightDao.getPendingWeights().size }

    suspend fun syncWeightForDate(date: String) { pushPendingWeights() }

    suspend fun repairKgStoredAsLbs() = withContext(Dispatchers.IO) {
        val currentUnit = settingsRepository.weightUnit.first()
        if (currentUnit.equals("lbs", ignoreCase = true)) {
            val allWeights = weightDao.getAllWeightsList()
            val needFix = allWeights.filter { it.unit.equals("lbs", ignoreCase = true) && it.weight in 35f..120f }
            if (needFix.isNotEmpty()) {
                val fixed = needFix.map { entry ->
                    entry.copy(
                        weight = ((entry.weight * KG_TO_LBS) * 10).roundToInt() / 10f,
                        updatedAt = System.currentTimeMillis()
                    )
                }
                weightDao.insertOrUpdateAll(fixed)
            }
        }
    }
}
