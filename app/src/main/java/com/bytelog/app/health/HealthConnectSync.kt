package com.bytelog.app.health

import android.content.Context
import android.content.SharedPreferences
import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.db.WaterLogDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.WaterLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Health Connect records this app has written, remembered by their Health Connect id. */
object HealthConnectEcho {
    @Volatile private var prefs: SharedPreferences? = null
    private const val KEY = "written_uuids"

    fun init(context: Context) { prefs = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE) }

    fun remember(uuids: Collection<String>) {
        val p = prefs ?: return
        if (uuids.isEmpty()) return
        // Newest last; kept to a few thousand (weeks of meals and drinks)
        val all = (p.getString(KEY, "").orEmpty().split(',').filter { it.isNotBlank() } + uuids).distinct().takeLast(4000)
        p.edit().putString(KEY, all.joinToString(",")).apply()
    }

    /** True when this app wrote the record with Health Connect id [uuid]. */
    fun wrote(uuid: String?): Boolean {
        if (uuid == null) return false
        val p = prefs ?: return false
        return p.getString(KEY, "").orEmpty().split(',').contains(uuid)
    }
}

/**
 * Writes the diary (food and drinks) to Health Connect, a day at a time. Each record keeps its id, so a changed
 * food is updated in place and one that is gone is deleted. Runs only while the app is open.
 */
class HealthConnectSync(
    context: Context,
    private val store: HealthStore,
    private val foodEntryDao: FoodEntryDao,
    private val waterLogDao: WaterLogDao,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Instant = { Instant.now() }
) {
    private val prefs = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE)
    private val lock = Mutex()

    data class Status(val lastRun: Long = 0L, val written: Int = 0, val error: String? = null)

    private val _status = MutableStateFlow(Status(lastRun = prefs.getLong("last_run", 0L)))
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Today and the days before it (edits are usually recent; older days were written when they were current). */
    fun recentDays(days: Int = 7): List<String> {
        val today = clock().atZone(zone()).toLocalDate()
        return (days - 1 downTo 0).map { today.minusDays(it.toLong()).toString() }
    }

    suspend fun syncDays(dates: List<String> = recentDays()): Status = lock.withLock {
        var written = 0; var error: String? = null
        for (date in dates) {
            runCatching { syncDay(date) }
                .onSuccess { written += it }
                .onFailure { error = it.message ?: it.javaClass.simpleName }
        }
        val s = Status(clock().toEpochMilli(), written, error)
        prefs.edit().putLong("last_run", s.lastRun).apply()
        _status.value = s
        s
    }

    /** One day: returns how many records the app now has there. */
    private suspend fun syncDay(date: String): Int {
        val z = zone()
        val now = clock()

        val entries = foodEntryDao.getEntriesForDate(date).first()
        val logs = waterLogDao.getLogsForDate(date).first()
        val version = now.toEpochMilli()
        val food = HealthConnectPlan.foodToWrite(entries, z, now)
        val water = HealthConnectPlan.waterToWrite(logs, z, now)

        val sig = HealthConnectPlan.signature(food, water)
        if (prefs.getString("sig:$date", null) == sig) return food.size + water.size

        // Only records whose food or drink is gone are deleted; the rest are updated in place (same id, newer version)
        store.deleteFood(ids("food:$date") - food.map { it.clientRecordId }.toSet())
        store.deleteWater(ids("water:$date") - water.map { it.clientRecordId }.toSet())
        val foodUuids = store.writeFood(food, version, z)
        val waterUuids = store.writeWater(water, version, z)
        HealthConnectEcho.remember(foodUuids + waterUuids)
        prefs.edit()
            .putString("food:$date", food.joinToString(",") { it.clientRecordId })
            .putString("water:$date", water.joinToString(",") { it.clientRecordId })
            .putString("sig:$date", sig)
            .apply()
        return food.size + water.size
    }

    private fun ids(key: String) = prefs.getString(key, "").orEmpty().split(',').filter { it.isNotBlank() }

    /** Takes back everything the app wrote (when writing is turned off). */
    suspend fun removeAll() = lock.withLock {
        prefs.all.keys.filter { it.startsWith("food:") }.forEach { k -> runCatching { store.deleteFood(ids(k)) } }
        prefs.all.keys.filter { it.startsWith("water:") }.forEach { k -> runCatching { store.deleteWater(ids(k)) } }
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith("food:") || it.startsWith("water:") || it.startsWith("sig:") }.forEach { e.remove(it) }
        e.apply()
    }
}
