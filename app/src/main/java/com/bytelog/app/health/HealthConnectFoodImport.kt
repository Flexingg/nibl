package com.bytelog.app.health

import com.bytelog.app.data.local.db.FoodDao
import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs

/** A food record in Health Connect, from any app, with what it says about the food. */
data class HealthFood(
    /** Health Connect's id for the record. */
    val id: String,
    val clientRecordId: String?,
    val packageName: String,
    val name: String?,
    /** Health Connect's meal type: 1 breakfast, 2 lunch, 3 dinner, 4 snack, 0 not given. */
    val mealType: Int,
    val start: Instant,
    val offset: ZoneOffset?,
    val kcal: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val fiber: Double?,
)

/** Reads every food record in Health Connect over a time range. */
fun interface HealthFoodSource {
    suspend fun readFoods(from: Instant, to: Instant): List<HealthFood>
}

/**
 * Brings the food other apps (and earlier installs) wrote to Health Connect into the diary: one diary entry per record,
 * and one food in My Foods per name, with the nutrition the record gives (calories, protein, carbs, fat, fiber) for one
 * serving. Records this app wrote are skipped, as are records already imported or already in the diary that day.
 * Imported entries are marked as coming from Health Connect, so they are never written back there.
 */
class HealthConnectFoodImport(
    private val source: HealthFoodSource,
    private val foodDao: FoodDao,
    private val entryDao: FoodEntryDao,
    /** This app's package: its own records are never imported. */
    private val ownPackage: String,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Instant = { Instant.now() },
) {
    data class Result(val read: Int, val imported: Int, val foodsCreated: Int, val skipped: Int)

    sealed interface State {
        data object Idle : State
        data object Running : State
        data class Done(val result: Result) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val lock = Mutex()

    companion object {
        const val SOURCE = "Health Connect"
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

        /** How far back to look: Health Connect keeps what other apps wrote, and history needs its own permission. */
        const val YEARS_BACK = 20L

        /** The diary meal for a record: its own meal type, else the time it was eaten. */
        fun meal(mealType: Int, time: LocalTime): Pair<String, String> = when (mealType) {
            1 -> "breakfast" to "Breakfast"
            2 -> "lunch" to "Lunch"
            3 -> "dinner" to "Dinner"
            4 -> "snacks" to "Snacks"
            else -> when {
                time < LocalTime.of(10, 30) -> "breakfast" to "Breakfast"
                time < LocalTime.of(14, 30) -> "lunch" to "Lunch"
                time < LocalTime.of(17, 0) -> "snacks" to "Snacks"
                time < LocalTime.of(21, 30) -> "dinner" to "Dinner"
                else -> "snacks" to "Snacks"
            }
        }

        /** True for a record this app wrote: its record id, a Health Connect id it remembers, or its package. */
        fun isOwn(r: HealthFood, ownPackage: String) =
            HealthConnectPlan.isOwn(r.clientRecordId) || HealthConnectEcho.wrote(r.id) || r.packageName == ownPackage

        private fun Double?.f() = (this ?: 0.0).toFloat().let { if (it.isFinite() && it > 0f) it else 0f }
        private fun Float.r1() = Math.round(this * 10f) / 10f
    }

    suspend fun run(): Result = lock.withLock {
        _state.value = State.Running
        runCatching { withContext(Dispatchers.IO) { import() } }
            .onSuccess { _state.value = State.Done(it) }
            .onFailure { _state.value = State.Failed(it.message ?: it.javaClass.simpleName) }
            .getOrThrow()
    }

    private suspend fun import(): Result {
        val now = clock()
        val records = source.readFoods(now.minus(YEARS_BACK * 366, ChronoUnit.DAYS), now)
        val done = entryDao.sourceIds(SOURCE).toHashSet()
        val z = zone()

        val dayCache = HashMap<String, MutableList<FoodEntry>>()
        suspend fun day(date: String) = dayCache.getOrPut(date) { entryDao.getEntriesForDateOnce(date).toMutableList() }

        val foodsByName = HashMap<String, FoodItem>()
        val newFoods = mutableListOf<FoodItem>()
        val newEntries = mutableListOf<FoodEntry>()
        var skipped = 0
        var created = System.currentTimeMillis()

        // Oldest first, so each name's food ends up with its latest nutrition
        for (r in records.sortedBy { it.start }) {
            if (isOwn(r, ownPackage) || r.id in done) { skipped++; continue }
            val kcal = r.kcal.f()
            val name = r.name?.trim()?.takeIf { it.isNotEmpty() }
            if (name == null && kcal <= 0f) { skipped++; continue }

            val at = r.start.atZone(r.offset ?: z.rules.getOffset(r.start))
            val date = at.toLocalDate().toString()
            val (mealId, mealName) = meal(r.mealType, at.toLocalTime())
            val label = name ?: "$mealName (Health Connect)"
            // Already in the diary that day (logged here, or another app's copy of the same food): not added twice
            if (day(date).any { it.foodName.equals(label, ignoreCase = true) && abs(it.calories - kcal) < 1.5f && it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }) {
                skipped++; continue
            }

            val food = name?.let { n ->
                val key = n.lowercase()
                val known = foodsByName[key] ?: foodDao.getFoodsNamed(n).firstOrNull()
                // A food already in the library is linked and left as it is; a new one takes this record's nutrition
                if (known != null && newFoods.none { it.id == known.id }) known
                else FoodItem(
                    id = known?.id ?: UUID.randomUUID().toString(),
                    name = n, servingSize = 1f, servingUnit = "serving",
                    calories = kcal.r1(), protein = r.protein.f().r1(), carbs = r.carbs.f().r1(), fat = r.fat.f().r1(),
                    fiber = r.fiber.f().r1(), lastUsedAt = r.start.toEpochMilli()
                ).also { fresh -> newFoods.removeAll { it.id == fresh.id }; newFoods += fresh }
            }?.also { foodsByName[it.name.lowercase()] = it }

            val entry = FoodEntry(
                id = UUID.randomUUID().toString(), foodId = food?.id, foodName = label,
                mealTypeId = mealId, mealName = mealName, quantity = 1f, unit = "serving",
                calories = kcal.r1(), protein = r.protein.f().r1(), carbs = r.carbs.f().r1(), fat = r.fat.f().r1(),
                entryDate = date, entryTime = at.toLocalTime().format(TIME),
                syncStatus = FoodEntry.SYNC_STATUS_SYNCED, createdAt = created++,
                source = SOURCE, sourceId = r.id
            )
            newEntries += entry
            day(date) += entry
            done += r.id
        }

        // The foods first, so every entry's food is there; then the entries a chunk at a time
        newFoods.chunked(500).forEach { foodDao.insertFoods(it) }
        newEntries.chunked(500).forEach { entryDao.insertEntries(it) }
        return Result(read = records.size, imported = newEntries.size, foodsCreated = newFoods.size, skipped = skipped)
    }
}
