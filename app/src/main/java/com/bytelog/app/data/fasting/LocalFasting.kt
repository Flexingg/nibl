package com.bytelog.app.data.fasting

import com.bytelog.app.data.local.db.FastDao
import com.bytelog.app.data.local.db.UserPrefDao
import com.bytelog.app.data.local.model.FastEntity
import com.bytelog.app.data.local.model.UserPref
import com.bytelog.app.data.remote.FastingRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Fasting kept in Room (Google Play build): the same operations Sparky's `/api/fasting` offers, so
 * [FastingRepository] works unchanged. Fasts sync to the cloud as the `fasts` collection, preferences as the
 * "fasting" settings group.
 */
class LocalFasting(
    private val fasts: FastDao,
    private val prefs: UserPrefDao,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : FastingRemote {
    /** The phone is the server: every call succeeds without a network. */
    override val hasServer = true

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun FastEntity.toLog(): FastingLog {
        val log = FastingLog(id = id, startTime = startTime, endTime = endTime, targetEndTime = targetEndTime, fastingType = fastingType, status = status)
        val minutes = if (endTime != null) (log.elapsedMillis() / 60_000L).toInt() else null
        return log.copy(durationMinutes = minutes)
    }

    private suspend fun <T> io(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) { runCatching { block() } }

    override suspend fun getCurrentFast() = io { fasts.current()?.toLog() }

    override suspend fun startFast(startTimeIso: String, targetEndTimeIso: String?, fastingType: String) = io {
        // One fast at a time: an older active one is closed where the new one starts.
        fasts.current()?.let { fasts.upsert(it.copy(endTime = startTimeIso, status = "completed", updatedAt = System.currentTimeMillis())) }
        val fast = FastEntity(UUID.randomUUID().toString(), startTimeIso, null, targetEndTimeIso, fastingType, "active")
        fasts.upsert(fast)
        fast.toLog()
    }

    override suspend fun endFast(id: String, endTimeIso: String, startTimeIso: String?, targetEndTimeIso: String?, fastingType: String?) = io {
        val f = fasts.get(id) ?: FastEntity(id, startTimeIso ?: endTimeIso, targetEndTime = targetEndTimeIso, fastingType = fastingType ?: "16-8")
        val ended = f.copy(
            startTime = startTimeIso ?: f.startTime, endTime = endTimeIso, targetEndTime = targetEndTimeIso ?: f.targetEndTime,
            fastingType = fastingType ?: f.fastingType, status = "completed", updatedAt = System.currentTimeMillis(),
        )
        fasts.upsert(ended)
        ended.toLog()
    }

    override suspend fun updateFast(id: String, startTimeIso: String?, endTimeIso: String?, targetEndTimeIso: String?, fastingType: String?) = io {
        val f = fasts.get(id) ?: error("No fast $id")
        val updated = f.copy(
            startTime = startTimeIso ?: f.startTime, endTime = endTimeIso ?: f.endTime, targetEndTime = targetEndTimeIso ?: f.targetEndTime,
            fastingType = fastingType ?: f.fastingType,
            status = if ((endTimeIso ?: f.endTime) != null && f.status == "active") "completed" else f.status,
            updatedAt = System.currentTimeMillis(),
        )
        fasts.upsert(updated)
        updated.toLog()
    }

    override suspend fun deleteFast(id: String) = io { fasts.delete(id) }

    override suspend fun getHistory(limit: Int) = io { fasts.history(limit).map { it.toLog() } }

    override suspend fun getHistoryRange(startDate: String, endDate: String) = io {
        val from = LocalDate.parse(startDate)
        val to = LocalDate.parse(endDate)
        fasts.all().map { it.toLog() }.filter { log ->
            val day = log.startInstant()?.atZone(zone())?.toLocalDate() ?: return@filter false
            !day.isBefore(from) && !day.isAfter(to)
        }
    }

    override suspend fun getStats() = io {
        val done = fasts.all().filter { it.status == "completed" && it.endTime != null }.map { it.toLog() }
        val minutes = done.sumOf { (it.elapsedMillis() / 60_000L).toInt() }
        FastingStats(totalCompletedFasts = done.size, totalMinutesFasted = minutes, averageDurationMinutes = if (done.isEmpty()) 0 else minutes / done.size)
    }

    override suspend fun getPreferences() = io {
        prefs.get(PREFS_KEY)?.let { runCatching { json.decodeFromString(FastingPreferences.serializer(), it.json) }.getOrNull() } ?: FastingPreferences()
    }

    override suspend fun updatePreferences(prefs: FastingPreferences) = io {
        this.prefs.put(UserPref(PREFS_KEY, json.encodeToString(FastingPreferences.serializer(), prefs)))
        prefs
    }

    companion object {
        const val PREFS_KEY = "fasting"
    }
}
