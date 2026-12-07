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

/** Health Connect record ids this phone has brought into the diary, so a deleted entry isn't brought back. */
interface ImportedRecords {
    fun all(): Set<String>
    fun add(ids: Collection<String>)
}

/** [ImportedRecords] kept in the app's preferences. */
class PrefsImportedRecords(context: android.content.Context) : ImportedRecords {
    private val prefs = context.getSharedPreferences("health_connect_import", android.content.Context.MODE_PRIVATE)
    @Synchronized override fun all(): Set<String> = prefs.getStringSet("ids", emptySet()).orEmpty()
    @Synchronized override fun add(ids: Collection<String>) {
        if (ids.isEmpty()) return
        prefs.edit().putStringSet("ids", HashSet(all()) + ids).apply()
    }
}

/** [ImportedRecords] in memory (tests). */
class MemoryImportedRecords : ImportedRecords {
    private val ids = HashSet<String>()
    @Synchronized override fun all(): Set<String> = HashSet(ids)
    @Synchronized override fun add(ids: Collection<String>) { this.ids += ids }
}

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
    /** Records already brought in on this phone. */
    private val imported: ImportedRecords = MemoryImportedRecords(),
    /** The name of the app with this package ("MyFitnessPal"), for records that give no food name. */
    private val appName: (String) -> String? = { null },
    /** Removes diary entries (through the repository, so a synced build sends the delete on). */
    private val deleteEntries: suspend (List<FoodEntry>) -> Unit = { list -> entryDao.deleteEntriesByIds(list.map { it.id }) },
) {
    data class Result(
        val read: Int, val imported: Int, val foodsCreated: Int, val skipped: Int,
        val updated: Int = 0, val removed: Int = 0,
        /** Apps the new meals came from, by name. */
        val apps: Set<String> = emptySet(),
    )

    /** What the last check of recent days did, and when. */
    data class Recent(val at: Long, val result: Result? = null, val error: String? = null)

    private val _recent = MutableStateFlow<Recent?>(null)
    val recent: StateFlow<Recent?> = _recent.asStateFlow()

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

        /** Names of apps that commonly log food to Health Connect (other apps' names need package visibility). */
        val KNOWN_APPS = mapOf(
            "com.myfitnesspal.android" to "MyFitnessPal", "com.fitnow.loseit" to "Lose It!",
            "com.cronometer.android" to "Cronometer", "com.cronometer.android.gold" to "Cronometer",
            "com.sbs.diet" to "MacroFactor", "com.yazio.android" to "YAZIO", "com.sec.android.app.shealth" to "Samsung Health",
            "com.google.android.apps.fitness" to "Google Fit", "com.fitbit.FitbitMobile" to "Fitbit",
            "com.lifesum.android" to "Lifesum", "com.fatsecret.android" to "FatSecret", "com.noom.android" to "Noom",
            "com.bytelog.app" to "Salt", "com.cor925.salt" to "Salt",
        )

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

        private val SALT_PACKAGES = setOf("com.bytelog.app", "com.cor925.salt")

        /**
         * True for a record this exact installed app wrote: same package name, or a Health Connect id this
         * install remembers writing. Records written by the *other* Salt build (FOSS <-> Play) have the sibling
         * Salt package name and ARE imported so switching builds picks up your Health Connect history.
         */
        fun isOwn(r: HealthFood, ownPackage: String): Boolean {
            if (r.packageName == ownPackage || HealthConnectEcho.wrote(r.id)) return true
            if (r.packageName in SALT_PACKAGES) return false
            return HealthConnectPlan.isOwn(r.clientRecordId)
        }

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

    /**
     * Keeps the diary up to date with what other apps log, over today and the [days] before it: new meals are
     * added; a meal another app changed is updated (unless it was edited here); a meal another app deleted is removed.
     * Only entries brought in on this phone are changed or removed, never ones synced from another device.
     */
    suspend fun syncRecent(days: Int = 7): Result = lock.withLock {
        runCatching { withContext(Dispatchers.IO) { recentNow(days) } }
            .onSuccess { _recent.value = Recent(clock().toEpochMilli(), it) }
            .onFailure { _recent.value = Recent(clock().toEpochMilli(), error = it.message ?: it.javaClass.simpleName) }
            .getOrThrow()
    }

    private suspend fun recentNow(days: Int): Result {
        val z = zone()
        val now = clock()
        val firstDay = now.atZone(z).toLocalDate().minusDays((days - 1).coerceAtLeast(0).toLong())
        val records = source.readFoods(firstDay.atStartOfDay(z).toInstant(), now)
        val added = import(records)

        // Meals brought in here that another app has since changed or deleted
        val others = records.filter { !isOwn(it, ownPackage) }.associateBy { it.id }
        val mine = imported.all()
        var updated = 0
        val gone = mutableListOf<FoodEntry>()
        var date = firstDay
        val today = now.atZone(z).toLocalDate()
        while (!date.isAfter(today)) {
            for (e in entryDao.getEntriesForDateOnce(date.toString())) {
                val id = e.sourceId ?: continue
                if (e.source != SOURCE || id !in mine || e.syncStatus == FoodEntry.SYNC_STATUS_PENDING_DELETE) continue
                val r = others[id]
                if (r == null) { gone += e; continue }
                // Edited here (a new amount): the user's version stays
                if (e.quantity != 1f || !e.unit.equals("serving", ignoreCase = true)) continue
                val kcal = r.kcal.f().r1(); val p = r.protein.f().r1(); val c = r.carbs.f().r1(); val f = r.fat.f().r1()
                val name = r.name?.trim()?.takeIf { it.isNotEmpty() } ?: e.foodName
                if (e.calories != kcal || e.protein != p || e.carbs != c || e.fat != f || e.foodName != name) {
                    entryDao.updateEntry(e.copy(foodName = name, calories = kcal, protein = p, carbs = c, fat = f))
                    updated++
                }
            }
            date = date.plusDays(1)
        }
        if (gone.isNotEmpty()) deleteEntries(gone)
        return added.copy(updated = updated, removed = gone.size)
    }

    private suspend fun import(): Result {
        val now = clock()
        return import(source.readFoods(now.minus(YEARS_BACK * 366, ChronoUnit.DAYS), now))
    }

    private suspend fun import(records: List<HealthFood>): Result {
        val done = (entryDao.sourceIds(SOURCE) + imported.all()).toHashSet()
        val z = zone()
        val apps = HashSet<String>()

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
            val app = appName(r.packageName)
            val label = name ?: "$mealName · ${app ?: "Health Connect"}"
            // Already in the same meal that day (logged locally, or the same HC record): not added twice
            if (day(date).any {
                    it.foodName.equals(label, ignoreCase = true) &&
                        abs(it.calories - kcal) < 1.5f &&
                        it.mealTypeId.equals(mealId, ignoreCase = true) &&
                        (it.sourceId == null || it.sourceId == r.id) &&
                        it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE
                }
            ) {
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
                id = "hc-" + r.id, foodId = food?.id, foodName = label,
                mealTypeId = mealId, mealName = mealName, quantity = 1f, unit = "serving",
                calories = kcal.r1(), protein = r.protein.f().r1(), carbs = r.carbs.f().r1(), fat = r.fat.f().r1(),
                entryDate = date, entryTime = at.toLocalTime().format(TIME),
                syncStatus = FoodEntry.SYNC_STATUS_SYNCED, createdAt = created++,
                source = SOURCE, sourceId = r.id
            )
            newEntries += entry
            day(date) += entry
            done += r.id
            app?.let { apps += it }
        }

        // The foods first, so every entry's food is there; then the entries a chunk at a time
        newFoods.chunked(500).forEach { foodDao.insertFoods(it) }
        newEntries.chunked(500).forEach { entryDao.insertEntries(it) }
        imported.add(newEntries.mapNotNull { it.sourceId })
        return Result(read = records.size, imported = newEntries.size, foodsCreated = newFoods.size, skipped = skipped, apps = apps)
    }
}
