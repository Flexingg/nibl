package com.bytelog.app.data.repository

import com.bytelog.app.data.local.db.WaterLogDao
import com.bytelog.app.data.local.model.WaterLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

const val ML_PER_FL_OZ = 29.5735f

fun Float.toOz(): Float = this / ML_PER_FL_OZ
fun Float.toMl(): Float = this * ML_PER_FL_OZ
fun WaterLogEntry.waterOz(): Float = this.waterMl / ML_PER_FL_OZ

/** Drinks logged on the phone. Room holds them; nothing waits to be sent anywhere. */
class WaterRepository(
    private val waterLogDao: WaterLogDao,
    private val settingsRepository: SettingsRepository,
    private val appScope: CoroutineScope
) {
    /**
     * Older versions marked drinks as waiting for a server: they are simply kept (or, if removed, deleted).
     */
    private suspend fun commitLocally() {
        waterLogDao.getPendingInsertLogs().forEach { waterLogDao.updateSyncStatus(it.id, WaterLogEntry.SYNC_STATUS_SYNCED) }
        waterLogDao.getPendingDeleteLogs().forEach { waterLogDao.deleteLogById(it.id) }
    }

    val targetWaterOz: Flow<Float> = settingsRepository.targetWaterOz
    val defaultContainerOz: Flow<Float> = settingsRepository.defaultContainerOz
    val defaultContainerName: Flow<String> = settingsRepository.defaultContainerName

    fun getLogsForDate(date: String): Flow<List<WaterLogEntry>> {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        return waterLogDao.getLogsForDate(cleanDate)
    }

    /** Ounces drunk each day from [from] to [to] ("yyyy-MM-dd"), by date; days with none are missing. */
    fun dailyTotalsOz(from: String, to: String): Flow<Map<String, Float>> =
        waterLogDao.getDailyTotals(from, to).map { days -> days.associate { it.entryDate to it.ml / ML_PER_FL_OZ } }

    fun getTotalWaterOzForDate(date: String): Flow<Float> {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        return waterLogDao.getTotalWaterForDate(cleanDate).map { ml -> ml / ML_PER_FL_OZ }
    }

    suspend fun setDefaultContainer(oz: Float, name: String) {
        settingsRepository.saveDefaultContainer(oz, name)
    }

    suspend fun setTargetWaterOz(targetOz: Float) {
        settingsRepository.saveWaterTargetOz(targetOz)
    }

    /** Logs [amountOz] of water on [date] straight away. */
    fun quickAddWaterOz(
        date: String,
        amountOz: Float,
        containerId: Int? = null,
        containerName: String? = null
    ) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        val amountMl = amountOz * ML_PER_FL_OZ
        val nowIso = try {
            Instant.now().toString()
        } catch (_: Exception) {
            null
        }

        val rawDisplayName = containerName ?: "${amountOz.roundToInt()} oz"
        val displayName = rawDisplayName
            .replace("591 ml", "20 oz", ignoreCase = true)
            .replace("591ml", "20 oz", ignoreCase = true)

        val entry = WaterLogEntry(
            id = UUID.randomUUID().toString(),
            entryDate = cleanDate,
            waterMl = amountMl,
            containerId = containerId,
            containerName = displayName,
            loggedAt = nowIso,
            syncStatus = WaterLogEntry.SYNC_STATUS_SYNCED
        )

        appScope.launch(Dispatchers.IO) { waterLogDao.insertLog(entry) }
    }

    /** Settles changes older versions left waiting for a server. Always 0: nothing waits now. */
    suspend fun pushPendingWater(): Int = withContext(Dispatchers.IO) { commitLocally(); 0 }

    suspend fun countPending(): Int = withContext(Dispatchers.IO) { waterLogDao.countPendingSync() }

    /** Remove the most recent water log entry (undo function). */
    fun undoLastDrink(date: String) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        appScope.launch(Dispatchers.IO) {
            waterLogDao.getLatestLogForDate(cleanDate)?.let { waterLogDao.deleteLogById(it.id) }
        }
    }

    /** Delete a specific water entry. */
    fun deleteWaterLog(entry: WaterLogEntry) {
        appScope.launch(Dispatchers.IO) { waterLogDao.deleteLogById(entry.id) }
    }

    /** The day's total in ounces, once any changes older versions left waiting are settled. */
    suspend fun syncWaterForDate(date: String): Result<Float> = withContext(Dispatchers.IO) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        runCatching { commitLocally() }
        Result.success(waterLogDao.getTotalWaterForDate(cleanDate).first() / ML_PER_FL_OZ)
    }
}
