package com.bytelog.app.data.repository

import com.bytelog.app.data.local.db.WaterLogDao
import com.bytelog.app.data.local.model.WaterLogEntry
import com.bytelog.app.data.remote.SparkyApiClient
import com.bytelog.app.data.remote.WaterContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

const val ML_PER_FL_OZ = 29.5735f

fun Float.toOz(): Float = this / ML_PER_FL_OZ
fun Float.toMl(): Float = this * ML_PER_FL_OZ
fun WaterLogEntry.waterOz(): Float = this.waterMl / ML_PER_FL_OZ

class WaterRepository(
    private val waterLogDao: WaterLogDao,
    private val remote: com.bytelog.app.data.remote.WaterRemote,
    private val settingsRepository: SettingsRepository,
    private val appScope: CoroutineScope
) {
    constructor(waterLogDao: WaterLogDao, api: SparkyApiClient, settingsRepository: SettingsRepository, appScope: CoroutineScope) :
        this(waterLogDao, com.bytelog.app.data.remote.SparkyWaterRemote(api), settingsRepository, appScope)

    /** No server (Google Play build): a drink logged or removed on the phone is done once it is in Room. */
    private val local get() = !remote.hasServer

    private suspend fun commitLocally() {
        waterLogDao.getPendingInsertLogs().forEach { waterLogDao.updateSyncStatus(it.id, WaterLogEntry.SYNC_STATUS_SYNCED) }
        waterLogDao.getPendingDeleteLogs().forEach { waterLogDao.deleteLogById(it.id) }
    }

    private val _containers = MutableStateFlow<List<WaterContainer>>(emptyList())
    val containers: StateFlow<List<WaterContainer>> = _containers.asStateFlow()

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

    /** Downloads the drinks of [dates] that this phone hasn't seen yet, for the water tile's history. Quiet on failure. */
    suspend fun fetchDays(dates: List<String>) = withContext(Dispatchers.IO) {
        dates.forEach { runCatching { syncWaterLogs(it) } }
    }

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

    /**
     * Instantly log water intake in oz locally (0ms optimistic latency)
     * and asynchronously sync with Sparky Fitness Server.
     */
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
            syncStatus = WaterLogEntry.SYNC_STATUS_PENDING_INSERT
        )

        appScope.launch(Dispatchers.IO) {
            waterLogDao.insertLog(entry)
            // Send it (with any other drinks Sparky hasn't received yet), then reconcile the day
            try {
                pushPendingWater()
                syncWaterLogs(cleanDate)
            } catch (_: Exception) {}
        }
    }

    /**
     * One lock for sending drinks and for rebuilding a day from Sparky. Without it a download that lands while a
     * drink is half-sent (Sparky has it, the phone hasn't marked it sent yet) shows that drink twice.
     */
    private val pushLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Sends drinks logged and removed on the phone that Sparky hasn't accepted yet, for any date. A drink only
     * stops being pending once Sparky has it (so it is never counted twice), and anything refused is kept and
     * tried again on the next sync. Returns how many changes are still waiting.
     */
    suspend fun pushPendingWater(): Int = withContext(Dispatchers.IO) {
        pushLock.withLock {
            if (local) { commitLocally(); return@withLock 0 }
            var failed = 0
            for (log in waterLogDao.getPendingInsertLogs()) {
                val oz = log.waterMl / ML_PER_FL_OZ
                val ok = try { pushDrink(log.entryDate, oz, log.containerId, log.containerName ?: "${oz.roundToInt()} oz") } catch (_: Exception) { false }
                if (ok) waterLogDao.updateSyncStatus(log.id, WaterLogEntry.SYNC_STATUS_SYNCED) else failed++
            }
            for (log in waterLogDao.getPendingDeleteLogs()) {
                // Only ever by id. The old "-1 drink" fallback ran whenever the delete merely timed out, and as the
                // delete had often gone through anyway, one tap on "-" took off two drinks.
                val ok = try { remote.deleteWaterLog(log.id).isSuccess } catch (_: Exception) { false }
                if (ok) waterLogDao.deleteLogById(log.id) else failed++
            }
            failed
        }
    }

    suspend fun countPending(): Int = withContext(Dispatchers.IO) { waterLogDao.countPendingSync() }

    /** Removes a drink: straight away if Sparky never got it, otherwise once Sparky confirms. */
    private suspend fun removeLog(log: WaterLogEntry) {
        if (log.syncStatus == WaterLogEntry.SYNC_STATUS_PENDING_INSERT || local) {
            waterLogDao.deleteLogById(log.id)
            return
        }
        val target = asSparkyHasIt(log) ?: return
        waterLogDao.updateSyncStatus(target.id, WaterLogEntry.SYNC_STATUS_PENDING_DELETE)
        try {
            pushPendingWater()
            syncWaterLogs(target.entryDate)
        } catch (_: Exception) {}
    }

    /**
     * [log] under the id Sparky knows it by. Sparky gives each drink its own id and doesn't send it back, so a drink
     * sent moments ago still has the phone's id until the day is next downloaded; removing it by that id would fail
     * every time and the drink would keep coming back. So the day is brought in first and the drink found in it
     * (by id, else the same amount logged closest in time). Offline, it stays as it is. Null: Sparky no longer has it.
     */
    private suspend fun asSparkyHasIt(log: WaterLogEntry): WaterLogEntry? {
        try { syncWaterLogs(log.entryDate) } catch (_: Exception) { return log }
        val day = waterLogDao.getLogsForDate(log.entryDate).first()
        day.firstOrNull { it.id == log.id }?.let { return it }
        return day.filter { it.syncStatus == WaterLogEntry.SYNC_STATUS_SYNCED && abs(it.waterMl - log.waterMl) < 5f }
            .minByOrNull { gapMillis(it.loggedAt, log.loggedAt) }
    }

    private fun gapMillis(a: String?, b: String?): Long {
        fun at(t: String?) = t?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() ?: runCatching { java.time.Instant.parse(it) }.getOrNull() }
        val x = at(a) ?: return Long.MAX_VALUE
        val y = at(b) ?: return Long.MAX_VALUE
        return kotlin.math.abs(x.toEpochMilli() - y.toEpochMilli())
    }

    /** Sends one drink to Sparky, creating a matching container if needed. True when Sparky accepted it. */
    private suspend fun pushDrink(cleanDate: String, amountOz: Float, containerId: Int?, displayName: String): Boolean {
        if (containerId != null) {
            return remote.upsertWaterIntake(cleanDate, 1, containerId).isSuccess
        }
        val amountMl = amountOz * ML_PER_FL_OZ
        // Know Sparky's containers before deciding one is missing. Logging from a widget, tile, the watch or
        // straight after launch used to see an empty list here and make a new "20 oz" container for every drink.
        if (_containers.value.isEmpty()) {
            remote.fetchWaterContainers().getOrNull()?.let { _containers.value = it }
        }
        // Check if matching container already exists on Sparky.
        // Container volumes are always in ml on Sparky, whatever their unit label says.
        val existingContainer = matchingContainer(amountMl)
        if (existingContainer != null) {
            return remote.upsertWaterIntake(cleanDate, 1, existingContainer.id).isSuccess
        }
        // Sparky might have one we haven't seen yet (made on the web, or by another device): look again before making one
        remote.fetchWaterContainers().getOrNull()?.let { fresh ->
            _containers.value = fresh
            matchingContainer(amountMl)?.let { return remote.upsertWaterIntake(cleanDate, 1, it.id).isSuccess }
        }
        // Create a container for this amount (volume in ml, as Sparky stores it)
        val created = remote.createWaterContainer(name = displayName, volume = amountMl, unit = "ml").getOrNull()
        if (created != null) {
            _containers.value = _containers.value + created
            return remote.upsertWaterIntake(cleanDate, 1, created.id).isSuccess
        }
        val changeDrinks = (amountMl / 250f).coerceAtLeast(1f).roundToInt()
        return remote.upsertWaterIntake(cleanDate, changeDrinks, null).isSuccess
    }

    /** Sparky's container holding [amountMl] (within 5 ml: Sparky keeps whole ml), the primary one first. */
    private fun matchingContainer(amountMl: Float): WaterContainer? =
        _containers.value.filter { abs(it.volumeMl / it.servingsPerContainer.coerceAtLeast(1) - amountMl) < 5f }
            .minByOrNull { if (it.isPrimary) 0 else 1 }

    /**
     * Remove the most recent water log entry (undo function).
     */
    fun undoLastDrink(date: String) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        appScope.launch(Dispatchers.IO) {
            waterLogDao.getLatestLogForDate(cleanDate)?.let { removeLog(it) }
        }
    }

    /**
     * Delete a specific water entry.
     */
    fun deleteWaterLog(entry: WaterLogEntry) {
        appScope.launch(Dispatchers.IO) { removeLog(entry) }
    }

    /**
     * Fully sync water logs and intake totals for a date from Sparky Fitness Server.
     */
    suspend fun syncWaterForDate(date: String): Result<Float> = withContext(Dispatchers.IO) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date

        // 0. Send the phone's unsent drinks and removals first, so the download below can't drop them
        try { pushPendingWater() } catch (_: Exception) {}
        if (local) return@withContext Result.success(waterLogDao.getTotalWaterForDate(cleanDate).first() / ML_PER_FL_OZ)

        // 1. Fetch user water containers if empty
        try {
            val containersRes = remote.fetchWaterContainers()
            if (containersRes.isSuccess) {
                val list = containersRes.getOrNull().orEmpty()
                _containers.value = list

                // If primary container exists, adopt its name and volume if user hasn't set custom
                val primary = list.find { it.isPrimary }
                if (primary != null) {
                    val name = primary.name
                        .replace("591 ml", "20 oz", ignoreCase = true)
                        .replace("591ml", "20 oz", ignoreCase = true)
                    // 591 ml is 19.98 oz: keep it 20 so the button, the drinks and the totals stay whole numbers
                    val oz = primary.volumeOz.let { v -> if (abs(v - v.roundToInt()) < 0.1f) v.roundToInt().toFloat() else v }
                    settingsRepository.saveDefaultContainer(oz, name)
                }
            }
        } catch (_: Exception) {}

        // 2. Fetch and reconcile itemized logs
        syncWaterLogs(cleanDate)

        // 3. Fetch authoritative total
        val intakeRes = remote.fetchWaterIntake(cleanDate)
        if (intakeRes.isSuccess) {
            val totalMl = intakeRes.getOrNull() ?: 0f
            Result.success(totalMl / ML_PER_FL_OZ)
        } else {
            Result.failure(intakeRes.exceptionOrNull() ?: Exception("Failed to sync water intake"))
        }
    }

    private suspend fun syncWaterLogs(cleanDate: String) = pushLock.withLock {
        if (local) return@withLock
        try {
            val logsRes = remote.fetchWaterLog(cleanDate)
            if (logsRes.isSuccess) {
                val serverDtos = logsRes.getOrNull().orEmpty()
                val serverEntries = serverDtos.map { dto ->
                    val oz = if (abs(dto.waterMl - 591f) < 5f) 20f else dto.waterMl / ML_PER_FL_OZ
                    val rawName = dto.containerName ?: "${oz.roundToInt()} oz"
                    val name = rawName
                        .replace("591 ml", "20 oz", ignoreCase = true)
                        .replace("591ml", "20 oz", ignoreCase = true)
                    WaterLogEntry(
                        id = dto.id,
                        entryDate = dto.entryDate,
                        waterMl = dto.waterMl,
                        containerId = dto.containerId,
                        containerName = name,
                        loggedAt = dto.createdAt,
                        syncStatus = WaterLogEntry.SYNC_STATUS_SYNCED,
                        source = dto.source,
                        sourceId = dto.sourceId
                    )
                }
                    // A drink Nibl wrote to Health Connect, imported back into Sparky by its phone app: not a new drink
                    .let { list -> com.bytelog.app.health.HealthConnectEcho.dropWaterEchoes(list, waterLogDao.getLogsForDate(cleanDate).first()) }

                // Delete only synced entries for this date, preserve any pending ones, and don't bring back
                // drinks removed on the phone whose removal Sparky hasn't confirmed yet
                val removing = waterLogDao.getPendingDeleteLogs().map { it.id }.toSet()
                waterLogDao.deleteSyncedLogsForDate(cleanDate)
                val incoming = serverEntries.filter { it.id !in removing }
                if (incoming.isNotEmpty()) {
                    waterLogDao.insertLogs(incoming)
                }
            }
        } catch (_: Exception) {}
    }
}
