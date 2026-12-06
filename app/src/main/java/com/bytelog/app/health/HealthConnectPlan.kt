package com.bytelog.app.health

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.WaterLogEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** A nutrition or hydration record already in Health Connect (from any app). */
data class ExistingRecord(
    val clientRecordId: String?,
    val packageName: String,
    val name: String? = null,
    val kcal: Double? = null,
    val ml: Double? = null,
    val start: Instant
)

/** What the app writes for one food entry. */
data class FoodRecord(val entry: FoodEntry, val start: Instant, val clientRecordId: String)

/** What the app writes for one drink. */
data class WaterRecord(val log: WaterLogEntry, val start: Instant, val clientRecordId: String)

/** Deciding what the app writes to Health Connect, and when each food and drink was had. */
object HealthConnectPlan {
    /** Prefix of the record ids the app writes (kept from its first name, so records written then still update in place). */
    const val RECORD_PREFIX = "nibl-"

    /** Usual times for a meal logged without one. */
    private fun mealTime(mealName: String): LocalTime = when (mealName.trim().lowercase()) {
        "breakfast" -> LocalTime.of(8, 0)
        "lunch" -> LocalTime.of(12, 30)
        "dinner" -> LocalTime.of(19, 0)
        else -> LocalTime.of(15, 0)
    }

    /** When the food was eaten: its logged time on its day, else the meal's usual time. Null while still ahead. */
    fun foodTime(e: FoodEntry, zone: ZoneId, now: Instant): Instant? {
        val day = runCatching { LocalDate.parse(e.entryDate.take(10)) }.getOrNull() ?: return null
        val time = e.entryTime?.let { t -> runCatching { LocalTime.parse(if (t.length == 5) "$t:00" else t.take(8)) }.getOrNull() }
            ?: mealTime(e.mealName)
        val at = day.atTime(time).atZone(zone).toInstant()
        return at.takeIf { !it.isAfter(now) }
    }

    fun waterTime(w: WaterLogEntry, zone: ZoneId, now: Instant): Instant? {
        val logged = w.loggedAt?.let { s ->
            runCatching { Instant.parse(s) }.getOrNull() ?: runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()
        }
        val at = logged ?: runCatching { LocalDate.parse(w.entryDate.take(10)).atTime(12, 0).atZone(zone).toInstant() }.getOrNull() ?: return null
        return at.takeIf { !it.isAfter(now) }
    }

    /**
     * The day's food to write: logged by hand (not something read from Health Connect, which is there already), not
     * being deleted, and eaten by now.
     */
    fun foodToWrite(entries: List<FoodEntry>, zone: ZoneId, now: Instant): List<FoodRecord> = entries.mapNotNull { e ->
        if (e.syncStatus == FoodEntry.SYNC_STATUS_PENDING_DELETE || e.source != null) return@mapNotNull null
        val at = foodTime(e, zone, now) ?: return@mapNotNull null
        FoodRecord(e, at, foodRecordId(e.id))
    }

    /** The day's drinks to write: logged by hand, not being deleted, and had by now. */
    fun waterToWrite(logs: List<WaterLogEntry>, zone: ZoneId, now: Instant): List<WaterRecord> = logs.mapNotNull { w ->
        if (w.syncStatus == WaterLogEntry.SYNC_STATUS_PENDING_DELETE || (w.source != null && !w.source.equals("manual", ignoreCase = true))) return@mapNotNull null
        val at = waterTime(w, zone, now) ?: return@mapNotNull null
        WaterRecord(w, at, waterRecordId(w.id))
    }

    /**
     * A food's record id, the same every time it's written, so Health Connect updates the record in place (keeping
     * its id) instead of the app replacing it with a new one.
     */
    fun foodRecordId(entryId: String) = "${RECORD_PREFIX}nutrition-$entryId"

    fun waterRecordId(logId: String) = "${RECORD_PREFIX}water-$logId"

    /** True for a record this app wrote. */
    fun isOwn(clientRecordId: String?) = clientRecordId?.startsWith(RECORD_PREFIX) == true

    /** Content of what would be written, so an unchanged day isn't rewritten (Health Connect limits writes). */
    fun signature(food: List<FoodRecord>, water: List<WaterRecord>): String =
        (food.map { "f:${it.entry.id}:${it.entry.foodName}:${it.entry.calories}:${it.entry.protein}:${it.entry.carbs}:${it.entry.fat}:${it.start.epochSecond}" } +
            water.map { "w:${it.log.id}:${it.log.waterMl}:${it.start.epochSecond}" }).sorted().joinToString("|").hashCode().toString()
}
