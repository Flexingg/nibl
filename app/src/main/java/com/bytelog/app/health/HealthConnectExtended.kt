package com.bytelog.app.health

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.data.repository.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/**
 * Permission groups for the extended Health Connect integration.
 */
enum class HealthMetricGroup(
    val title: String,
    val description: String,
    val permissions: Set<String>
) {
    NUTRITION_HYDRATION(
        title = "Nutrition & Hydration",
        description = "Read and write meals and water logs",
        permissions = setOf(
            HealthPermission.getReadPermission(NutritionRecord::class),
            HealthPermission.getWritePermission(NutritionRecord::class),
            HealthPermission.getReadPermission(HydrationRecord::class),
            HealthPermission.getWritePermission(HydrationRecord::class)
        )
    ),
    WEIGHT_BODY_COMP(
        title = "Weight & Body Fat",
        description = "Bidirectional sync for weight and body fat percentage",
        permissions = setOf(
            HealthPermission.getReadPermission(WeightRecord::class),
            HealthPermission.getWritePermission(WeightRecord::class),
            HealthPermission.getReadPermission(BodyFatRecord::class),
            HealthPermission.getWritePermission(BodyFatRecord::class)
        )
    ),
    ACTIVITY_STEPS(
        title = "Steps & Activity",
        description = "Daily steps, active calories, total calories, and distance",
        permissions = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class)
        )
    ),
    SLEEP(
        title = "Sleep",
        description = "Sleep sessions, duration, and stages",
        permissions = setOf(
            HealthPermission.getReadPermission(SleepSessionRecord::class)
        )
    ),
    HEART_RATE_VITALS(
        title = "Heart Rate & Vitals",
        description = "Heart rate and resting heart rate",
        permissions = setOf(
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class)
        )
    ),
    HISTORY(
        title = "Historical Data",
        description = "Read health records older than 30 days for backfill",
        permissions = setOf(
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        )
    ),
    BACKGROUND(
        title = "Background Sync",
        description = "Read Health Connect data periodically in the background",
        permissions = setOf(
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        )
    );

    companion object {
        /**
         * The groups this build asks for: everything in the open-source build; nutrition, hydration, weight and body fat
         * in the Google Play build, whose manifest declares only those (BuildConfig.HEALTH_EXTENDED).
         */
        val AVAILABLE: List<HealthMetricGroup> =
            if (com.bytelog.app.BuildConfig.HEALTH_EXTENDED) entries else listOf(NUTRITION_HYDRATION, WEIGHT_BODY_COMP)

        val ALL_PERMISSIONS: Set<String> = AVAILABLE.flatMap { it.permissions }.toSet()

        fun permissionsFor(groups: Collection<HealthMetricGroup>): Set<String> =
            groups.flatMap { it.permissions }.toSet()
    }
}

/**
 * Aggregated daily health metrics cached locally so Salt's Diary and Reports can render
 * Steps, Active Calories, Sleep, Resting HR, and Body Comp offline.
 */
@Serializable
data class DailyHealthSnapshot(
    val date: String,
    val steps: Long = 0L,
    val activeCaloriesKcal: Double = 0.0,
    val totalCaloriesKcal: Double = 0.0,
    val distanceMeters: Double = 0.0,
    val sleepMinutes: Int = 0,
    val restingHrBpm: Int? = null,
    val avgHrBpm: Int? = null,
    val latestWeightKg: Double? = null,
    val latestBodyFatPct: Double? = null
)

/**
 * User preferences for which extended Health Connect metrics are enabled.
 */
@Serializable
data class HealthSyncConfig(
    val syncActivitySteps: Boolean = true,
    val syncWeightBodyComp: Boolean = true,
    val writeWeightToHealthConnect: Boolean = true,
    val syncSleep: Boolean = true,
    val syncHeartRateVitals: Boolean = true,
    val backgroundSyncEnabled: Boolean = false
) {
    fun enabledGroups(): Set<HealthMetricGroup> = buildSet {
        if (syncActivitySteps) add(HealthMetricGroup.ACTIVITY_STEPS)
        if (syncWeightBodyComp) add(HealthMetricGroup.WEIGHT_BODY_COMP)
        if (syncSleep) add(HealthMetricGroup.SLEEP)
        if (syncHeartRateVitals) add(HealthMetricGroup.HEART_RATE_VITALS)
        if (backgroundSyncEnabled) add(HealthMetricGroup.BACKGROUND)
    }
}

@Serializable
data class ExtendedSyncStatus(
    val lastSyncEpochMs: Long = 0L,
    val lastRecordsRead: Int = 0,
    val lastWeightsImported: Int = 0,
    val lastDaysRead: Int = 0,
    val isSyncing: Boolean = false,
    val error: String? = null
)

data class RangeSyncResult(
    val daysRead: Int,
    val recordsRead: Int,
    val weightsImported: Int,
    val error: String? = null
)

/**
 * Extended Health Connect reader, local 90-day snapshot cache and two-way weight sync.
 */
class HealthConnectExtendedSync(
    private val context: Context,
    private val weightRepository: WeightRepository,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() }
) {
    companion object {
        private const val SNAPSHOT_FILE_NAME = "hc_snapshots.json"
        private const val MAX_CACHED_DAYS = 90
        private const val NIBL_WEIGHT_ID_PREFIX = "nibl-weight-"
        private const val NIBL_BODY_FAT_ID_PREFIX = "nibl-bodyfat-"
        private val KEY_HC_EXTENDED_CONFIG = stringPreferencesKey("hc_extended_config")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val prefs = context.getSharedPreferences("health_connect_extended", Context.MODE_PRIVATE)
    private val snapshotFile = File(context.filesDir, SNAPSHOT_FILE_NAME)
    private val syncMutex = Mutex()
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    private val _snapshots = MutableStateFlow(loadCachedSnapshots())
    val snapshots: StateFlow<Map<String, DailyHealthSnapshot>> = _snapshots.asStateFlow()

    private val _config = MutableStateFlow(loadInitialConfig())
    val config: StateFlow<HealthSyncConfig> = _config.asStateFlow()

    private val _status = MutableStateFlow(loadPersistedStatus())
    val status: StateFlow<ExtendedSyncStatus> = _status.asStateFlow()

    fun isAvailable(): Boolean =
        runCatching { HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE }
            .getOrDefault(false)

    suspend fun getGrantedPermissions(): Set<String> {
        if (!isAvailable()) return emptySet()
        return runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
    }

    suspend fun loadConfig(): HealthSyncConfig {
        val raw = runCatching {
            context.dataStore.data.map { it[KEY_HC_EXTENDED_CONFIG] }.first()
        }.getOrNull()
        val parsed = raw?.let { runCatching { json.decodeFromString<HealthSyncConfig>(it) }.getOrNull() }
            ?: HealthSyncConfig()
        _config.value = parsed
        return parsed
    }

    suspend fun updateConfig(transform: (HealthSyncConfig) -> HealthSyncConfig): HealthSyncConfig {
        val current = _config.value
        val updated = transform(current)
        _config.value = updated
        val encoded = json.encodeToString(updated)
        prefs.edit().putString("config_cache", encoded).apply()
        runCatching {
            context.dataStore.edit { it[KEY_HC_EXTENDED_CONFIG] = encoded }
        }
        return updated
    }

    /**
     * Convenience wrapper to sync the most recent [days] (inclusive of today).
     */
    suspend fun syncRecent(days: Int = 7): RangeSyncResult {
        val today = LocalDate.now(zone())
        val start = today.minusDays((days - 1).coerceAtLeast(0).toLong())
        return syncRange(start, today)
    }

    /**
     * Reads all enabled & permitted Health Connect metrics for [startDate]..[endDate] inclusive,
     * updates the local 90-day [DailyHealthSnapshot] cache, imports new external weight entries
     * into [WeightRepository].
     */
    suspend fun syncRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): RangeSyncResult = syncMutex.withLock {
        if (!isAvailable()) {
            val err = "Health Connect is not available on this device"
            _status.value = _status.value.copy(isSyncing = false, error = err)
            return@withLock RangeSyncResult(0, 0, 0, err)
        }

        _status.value = _status.value.copy(isSyncing = true, error = null)

        val result = withContext(Dispatchers.IO) {
            try {
                val cfg = loadConfig()
                val granted = getGrantedPermissions()
                val z = zone()
                val from = startDate.atStartOfDay(z).toInstant()
                val to = endDate.plusDays(1).atStartOfDay(z).toInstant()

                val allDates = mutableListOf<String>()
                var cursor = startDate
                while (!cursor.isAfter(endDate)) {
                    allDates += cursor.toString()
                    cursor = cursor.plusDays(1)
                }

                // Per-day accumulators
                val stepsByDay = mutableMapOf<String, Long>()
                val activeCalByDay = mutableMapOf<String, Double>()
                val totalCalByDay = mutableMapOf<String, Double>()
                val distanceByDay = mutableMapOf<String, Double>()
                val sleepMinByDay = mutableMapOf<String, Int>()
                val restingHrByDay = mutableMapOf<String, MutableList<Int>>()
                val hrSamplesByDay = mutableMapOf<String, MutableList<Long>>()
                val latestWeightByDay = mutableMapOf<String, Pair<Instant, Double>>()
                val latestBodyFatByDay = mutableMapOf<String, Pair<Instant, Double>>()
                val externalWeightsToImport = mutableMapOf<String, Pair<Instant, Double>>()
                val externalBodyFatToImport = mutableMapOf<String, Pair<Instant, Double>>()

                var recordsRead = 0

                // 1. Steps & Activity
                if (cfg.syncActivitySteps) {
                    if (HealthPermission.getReadPermission(StepsRecord::class) in granted) {
                        val records = readAll(StepsRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val d = r.startTime.atZone(z).toLocalDate().toString()
                            stepsByDay[d] = (stepsByDay[d] ?: 0L) + r.count
                        }
                    }

                    if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted) {
                        val records = readAll(ActiveCaloriesBurnedRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val kcal = r.energy.inKilocalories
                            val d = r.startTime.atZone(z).toLocalDate().toString()
                            activeCalByDay[d] = (activeCalByDay[d] ?: 0.0) + kcal
                        }
                    }

                    if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in granted) {
                        val records = readAll(TotalCaloriesBurnedRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val kcal = r.energy.inKilocalories
                            val d = r.startTime.atZone(z).toLocalDate().toString()
                            totalCalByDay[d] = (totalCalByDay[d] ?: 0.0) + kcal
                        }
                    }

                    if (HealthPermission.getReadPermission(DistanceRecord::class) in granted) {
                        val records = readAll(DistanceRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val meters = r.distance.inMeters
                            val d = r.startTime.atZone(z).toLocalDate().toString()
                            distanceByDay[d] = (distanceByDay[d] ?: 0.0) + meters
                        }
                    }
                }

                // 2. Weight & Body Composition
                if (cfg.syncWeightBodyComp) {
                    if (HealthPermission.getReadPermission(WeightRecord::class) in granted) {
                        val records = readAll(WeightRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val kg = r.weight.inKilograms
                            if (kg <= 0.0) continue
                            val d = r.time.atZone(z).toLocalDate().toString()
                            val prev = latestWeightByDay[d]
                            if (prev == null || r.time.isAfter(prev.first)) {
                                latestWeightByDay[d] = r.time to kg
                            }

                            val isOwnEcho = r.metadata.dataOrigin.packageName == context.packageName
                            if (!isOwnEcho) {
                                val prevExt = externalWeightsToImport[d]
                                if (prevExt == null || r.time.isAfter(prevExt.first)) {
                                    externalWeightsToImport[d] = r.time to kg
                                }
                            }
                        }
                    }

                    if (HealthPermission.getReadPermission(BodyFatRecord::class) in granted) {
                        val records = readAll(BodyFatRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val pct = r.percentage.value
                            if (pct <= 0.0 || pct >= 100.0) continue
                            val d = r.time.atZone(z).toLocalDate().toString()
                            val prev = latestBodyFatByDay[d]
                            if (prev == null || r.time.isAfter(prev.first)) {
                                latestBodyFatByDay[d] = r.time to pct
                            }
                            val isOwnEcho = r.metadata.dataOrigin.packageName == context.packageName
                            if (!isOwnEcho) {
                                val prevExt = externalBodyFatToImport[d]
                                if (prevExt == null || r.time.isAfter(prevExt.first)) {
                                    externalBodyFatToImport[d] = r.time to pct
                                }
                            }
                        }
                    }
                }

                // 3. Sleep
                if (cfg.syncSleep && HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) {
                    val records = readAll(SleepSessionRecord::class, from, to)
                    recordsRead += records.size
                    for (r in records) {
                        val minutes = Duration.between(r.startTime, r.endTime).toMinutes().toInt().coerceAtLeast(0)
                        // Attribute sleep session to wake-up day
                        val d = r.endTime.atZone(z).toLocalDate().toString()
                        sleepMinByDay[d] = (sleepMinByDay[d] ?: 0) + minutes
                    }
                }

                // 4. Heart Rate & Vitals
                if (cfg.syncHeartRateVitals) {
                    if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted) {
                        val records = readAll(RestingHeartRateRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            val bpm = r.beatsPerMinute.toInt()
                            val d = r.time.atZone(z).toLocalDate().toString()
                            restingHrByDay.getOrPut(d) { mutableListOf() }.add(bpm)
                        }
                    }

                    if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
                        val records = readAll(HeartRateRecord::class, from, to)
                        recordsRead += records.size
                        for (r in records) {
                            for (sample in r.samples) {
                                val d = sample.time.atZone(z).toLocalDate().toString()
                                hrSamplesByDay.getOrPut(d) { mutableListOf() }.add(sample.beatsPerMinute)
                            }
                        }
                    }
                }

                // 5. Build DailyHealthSnapshot for every date in range and merge into 90-day local cache
                val updatedMap = _snapshots.value.toMutableMap()
                for (d in allDates) {
                    val existing = updatedMap[d]
                    val hrList = hrSamplesByDay[d]
                    val rhrList = restingHrByDay[d]
                    val snapshot = DailyHealthSnapshot(
                        date = d,
                        steps = stepsByDay[d] ?: existing?.steps ?: 0L,
                        activeCaloriesKcal = activeCalByDay[d] ?: existing?.activeCaloriesKcal ?: 0.0,
                        totalCaloriesKcal = totalCalByDay[d] ?: existing?.totalCaloriesKcal ?: 0.0,
                        distanceMeters = distanceByDay[d] ?: existing?.distanceMeters ?: 0.0,
                        sleepMinutes = sleepMinByDay[d] ?: existing?.sleepMinutes ?: 0,
                        restingHrBpm = rhrList?.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
                            ?: existing?.restingHrBpm,
                        avgHrBpm = hrList?.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
                            ?: existing?.avgHrBpm,
                        latestWeightKg = latestWeightByDay[d]?.second ?: existing?.latestWeightKg,
                        latestBodyFatPct = latestBodyFatByDay[d]?.second ?: existing?.latestBodyFatPct
                    )
                    val hasAnyData = snapshot.steps > 0L ||
                        snapshot.activeCaloriesKcal > 0.0 ||
                        snapshot.totalCaloriesKcal > 0.0 ||
                        snapshot.distanceMeters > 0.0 ||
                        snapshot.sleepMinutes > 0 ||
                        snapshot.restingHrBpm != null ||
                        snapshot.avgHrBpm != null ||
                        snapshot.latestWeightKg != null ||
                        snapshot.latestBodyFatPct != null
                    if (hasAnyData) {
                        updatedMap[d] = snapshot
                    }
                }

                // Trim to recent 90 days
                val cutoffDate = LocalDate.now(z).minusDays(MAX_CACHED_DAYS.toLong()).toString()
                val trimmed = updatedMap.filterKeys { it >= cutoffDate }.toSortedMap()
                _snapshots.value = trimmed
                saveCachedSnapshots(trimmed)

                // 6. Import new external weight readings into WeightRepository (avoiding echo loops)
                var weightsImported = 0
                if (cfg.syncWeightBodyComp && externalWeightsToImport.isNotEmpty()) {
                    val preferredUnit = weightRepository.weightUnit.first()
                    val isLbs = preferredUnit.equals("lbs", ignoreCase = true)
                    for ((dateStr, pair) in externalWeightsToImport) {
                        val kg = pair.second
                        val existingWeight = weightRepository.getWeightForDate(dateStr).first()
                        val displayWeight = if (isLbs) {
                            ((kg * WeightRepository.KG_TO_LBS) * 10.0).roundToInt() / 10f
                        } else {
                            (kg * 10.0).roundToInt() / 10f
                        }
                        val bfPct = externalBodyFatToImport[dateStr]?.second?.toFloat()
                        val alreadyMatches = existingWeight != null &&
                            kotlin.math.abs(existingWeight.weight - displayWeight) < 0.15f &&
                            (bfPct == null || existingWeight.bodyFatPercentage != null)
                        if (!alreadyMatches) {
                            weightRepository.logWeight(
                                date = dateStr,
                                weight = displayWeight,
                                unit = preferredUnit,
                                bodyFatPercentage = bfPct ?: existingWeight?.bodyFatPercentage,
                                fromHealthConnect = true
                            )
                            weightsImported++
                        }
                    }
                }

                // 6b. Push local Salt weights in this range that aren't yet in Health Connect
                if (cfg.writeWeightToHealthConnect && HealthPermission.getWritePermission(WeightRecord::class) in granted) {
                    val startDate = from.atZone(z).toLocalDate()
                    val endDate = to.atZone(z).toLocalDate()
                    var d = startDate
                    while (!d.isAfter(endDate)) {
                        val dateStr = d.toString()
                        if (dateStr !in latestWeightByDay) {
                            val local = weightRepository.getWeightForDate(dateStr).first()
                            if (local != null && local.weight > 0f) {
                                val kg: Double = if (local.unit.equals("lbs", ignoreCase = true)) {
                                    (local.weight / WeightRepository.KG_TO_LBS).toDouble()
                                } else {
                                    local.weight.toDouble()
                                }
                                writeWeightToHealthConnect(dateStr, kg, local.bodyFatPercentage?.toDouble())
                            }
                        }
                        d = d.plusDays(1)
                    }
                }

                RangeSyncResult(
                    daysRead = allDates.size,
                    recordsRead = recordsRead,
                    weightsImported = weightsImported,
                    error = null
                )
            } catch (e: Exception) {
                RangeSyncResult(0, 0, 0, e.message ?: e.javaClass.simpleName)
            }
        }

        val nowMs = System.currentTimeMillis()
        val newStatus = ExtendedSyncStatus(
            lastSyncEpochMs = nowMs,
            lastRecordsRead = result.recordsRead,
            lastWeightsImported = result.weightsImported,
            lastDaysRead = result.daysRead,
            isSyncing = false,
            error = result.error
        )
        _status.value = newStatus
        persistStatus(newStatus)
        result
    }

    /**
     * Writes a Salt weight (and optional body fat %) entry to Health Connect using a deterministic
     * clientRecordId so subsequent reads skip it and avoid echo loops.
     */
    suspend fun writeWeightToHealthConnect(
        date: String,
        weightKg: Double,
        bodyFatPct: Double? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isAvailable() || weightKg <= 0.0) return@withContext false
        if (!_config.value.writeWeightToHealthConnect) return@withContext false
        val granted = getGrantedPermissions()
        val z = zone()
        val day = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now(z) }
        val instant = day.atTime(8, 0).atZone(z).toInstant()
        val offset = z.rules.getOffset(instant)
        val version = System.currentTimeMillis()

        val recordsToInsert = mutableListOf<Record>()
        if (HealthPermission.getWritePermission(WeightRecord::class) in granted) {
            recordsToInsert += WeightRecord(
                time = instant,
                zoneOffset = offset,
                weight = Mass.kilograms(weightKg),
                metadata = Metadata.manualEntry(
                    clientRecordId = "$NIBL_WEIGHT_ID_PREFIX$date",
                    clientRecordVersion = version
                )
            )
        }
        if (bodyFatPct != null && bodyFatPct > 0.0 && bodyFatPct < 100.0 &&
            HealthPermission.getWritePermission(BodyFatRecord::class) in granted
        ) {
            recordsToInsert += BodyFatRecord(
                time = instant,
                zoneOffset = offset,
                percentage = Percentage(bodyFatPct),
                metadata = Metadata.manualEntry(
                    clientRecordId = "$NIBL_BODY_FAT_ID_PREFIX$date",
                    clientRecordVersion = version
                )
            )
        }
        if (recordsToInsert.isEmpty()) return@withContext false
        runCatching {
            client.insertRecords(recordsToInsert)
            true
        }.getOrDefault(false)
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, from: Instant, to: Instant): List<T> {
        if (!from.isBefore(to)) return emptyList()
        return try {
            val out = mutableListOf<T>()
            var token: String? = null
            do {
                val res = client.readRecords(
                    ReadRecordsRequest(
                        recordType = type,
                        timeRangeFilter = TimeRangeFilter.between(from, to),
                        pageToken = token
                    )
                )
                out += res.records
                token = res.pageToken
            } while (token != null)
            out
        } catch (e: IllegalArgumentException) {
            // Some third-party apps write malformed Health Connect records (e.g. StepsRecord with count = 0),
            // which make Jetpack's SDK throw "count must not be less than 1, currently 0".
            // Bisect the window to recover every valid day and skip only the corrupted slice.
            val spanMs = to.toEpochMilli() - from.toEpochMilli()
            if (spanMs > 86_400_000L) {
                val mid = Instant.ofEpochMilli(from.toEpochMilli() + spanMs / 2L)
                readAll(type, from, mid) + readAll(type, mid, to)
            } else {
                android.util.Log.w("HealthConnectExtended", "Skipping malformed ${type.simpleName} slice $from..$to: ${e.message}")
                emptyList()
            }
        } catch (e: SecurityException) {
            android.util.Log.w("HealthConnectExtended", "Permission denied reading ${type.simpleName}: ${e.message}")
            emptyList()
        }
    }

    private fun loadCachedSnapshots(): Map<String, DailyHealthSnapshot> {
        if (!snapshotFile.exists()) return emptyMap()
        return runCatching {
            val list = json.decodeFromString<List<DailyHealthSnapshot>>(snapshotFile.readText())
            list.associateBy { it.date }
        }.getOrDefault(emptyMap())
    }

    private fun saveCachedSnapshots(map: Map<String, DailyHealthSnapshot>) {
        runCatching {
            val tmp = File(context.filesDir, "$SNAPSHOT_FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(map.values.sortedBy { it.date }))
            tmp.renameTo(snapshotFile)
        }
    }

    private fun loadInitialConfig(): HealthSyncConfig {
        val raw = prefs.getString("config_cache", null) ?: return HealthSyncConfig()
        return runCatching { json.decodeFromString<HealthSyncConfig>(raw) }.getOrDefault(HealthSyncConfig())
    }

    private fun loadPersistedStatus(): ExtendedSyncStatus {
        return ExtendedSyncStatus(
            lastSyncEpochMs = prefs.getLong("last_sync_ms", 0L),
            lastRecordsRead = prefs.getInt("last_uploaded", 0),
            lastWeightsImported = prefs.getInt("last_weights_imported", 0),
            lastDaysRead = prefs.getInt("last_days_read", 0),
            isSyncing = false,
            error = prefs.getString("last_error", null)
        )
    }

    private fun persistStatus(s: ExtendedSyncStatus) {
        prefs.edit()
            .putLong("last_sync_ms", s.lastSyncEpochMs)
            .putInt("last_uploaded", s.lastRecordsRead)
            .putInt("last_weights_imported", s.lastWeightsImported)
            .putInt("last_days_read", s.lastDaysRead)
            .putString("last_error", s.error)
            .apply()
    }
}
