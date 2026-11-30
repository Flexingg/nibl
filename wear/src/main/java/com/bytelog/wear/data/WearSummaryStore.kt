package com.bytelog.wear.data

import android.content.Context
import com.bytelog.wear.shared.WearTodaySummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * Local cache of today's nutrition summary on the watch so the app, Tile, and watch face
 * complication render immediately even when the phone is momentarily unreachable.
 */
object WearSummaryStore {
    private const val PREFS = "nibl_wear_summary"
    private const val KEY_JSON = "today_json"

    private val _summary = MutableStateFlow(WearTodaySummary())
    val summary: StateFlow<WearTodaySummary> = _summary.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): WearTodaySummary {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_JSON, null)
        val parsed = raw?.let { WearTodaySummary.decode(it) }
        val today = LocalDate.now().toString()
        val effective = when {
            parsed == null -> WearTodaySummary(date = today)
            parsed.date.isNotBlank() && parsed.date != today -> parsed.copy(
                date = today,
                eaten = 0,
                protein = 0,
                carbs = 0,
                fat = 0,
                waterOz = 0f
            )
            else -> parsed
        }
        _summary.value = effective
        loaded = true
        return effective
    }

    fun ensureLoaded(context: Context): WearTodaySummary =
        if (loaded) _summary.value else load(context)

    fun save(context: Context, summary: WearTodaySummary) {
        _summary.value = summary
        loaded = true
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, WearTodaySummary.encode(summary))
            .apply()
    }
}
