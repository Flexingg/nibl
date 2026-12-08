package com.bytelog.wear.data

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.bytelog.wear.shared.WearNudgeConfig
import com.bytelog.wear.shared.WearTodaySummary
import java.time.LocalDate
import java.time.LocalTime

/**
 * Evaluates configurable micro-friction haptic nudges on the watch whenever
 * a fresh [WearTodaySummary] arrives from the phone.
 */
object WearNudgeEvaluator {

    private const val PREFS = "salt_wear_nudges"
    private const val KEY_LAST_WATER_OZ = "last_water_oz"
    private const val KEY_LAST_WATER_DATE = "last_water_date"
    private const val KEY_LAST_WATER_CHANGE_MS = "last_water_change_ms"
    private const val KEY_LAST_WATER_NUDGE_MS = "last_water_nudge_ms"
    private const val KEY_LAST_MEAL_NUDGE_DATE = "last_meal_nudge_date"
    private const val KEY_LAST_KITCHEN_NUDGE_DATE = "last_kitchen_nudge_date"

    fun isQuietHour(hour: Int, config: WearNudgeConfig): Boolean {
        val start = config.quietStartHour.coerceIn(0, 23)
        val end = config.quietEndHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start < end) hour in start until end else (hour >= start || hour < end)
    }

    fun evaluate(
        context: Context,
        summary: WearTodaySummary,
        nowMs: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        nowTime: LocalTime = LocalTime.now(),
    ) {
        val cfg = summary.nudgeConfig
        if (!cfg.enabled) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val todayStr = today.toString()

        // Track water progression so we only nudge when water hasn't moved
        val savedDate = prefs.getString(KEY_LAST_WATER_DATE, null)
        val savedWater = prefs.getFloat(KEY_LAST_WATER_OZ, -1f)
        if (savedDate != todayStr || summary.waterOz > savedWater + 0.1f) {
            prefs.edit()
                .putString(KEY_LAST_WATER_DATE, todayStr)
                .putFloat(KEY_LAST_WATER_OZ, summary.waterOz)
                .putLong(KEY_LAST_WATER_CHANGE_MS, nowMs)
                .apply()
        }

        if (isQuietHour(nowTime.hour, cfg)) return

        // 1. Kitchen closed transition (gentle double-tap once per day)
        if (summary.kitchenClosed && prefs.getString(KEY_LAST_KITCHEN_NUDGE_DATE, null) != todayStr) {
            prefs.edit().putString(KEY_LAST_KITCHEN_NUDGE_DATE, todayStr).apply()
            vibratePattern(context, longArrayOf(0, 80, 90, 80))
            return
        }

        // 2. Meal check-in nudge if nothing logged yet past the configured hour
        if (cfg.mealCheckinHour in 1..23 &&
            nowTime.hour >= cfg.mealCheckinHour &&
            summary.eaten <= 0 &&
            prefs.getString(KEY_LAST_MEAL_NUDGE_DATE, null) != todayStr
        ) {
            prefs.edit().putString(KEY_LAST_MEAL_NUDGE_DATE, todayStr).apply()
            vibrateSingle(context, 100L)
            return
        }

        // 3. Water interval nudge if below goal and stagnant for waterIntervalHours
        if (cfg.waterIntervalHours > 0 && summary.waterOz < summary.waterGoalOz) {
            val intervalMs = cfg.waterIntervalHours * 3_600_000L
            val lastChange = prefs.getLong(KEY_LAST_WATER_CHANGE_MS, nowMs)
            val lastNudge = prefs.getLong(KEY_LAST_WATER_NUDGE_MS, 0L)
            if (nowMs - lastChange >= intervalMs && nowMs - lastNudge >= intervalMs) {
                prefs.edit().putLong(KEY_LAST_WATER_NUDGE_MS, nowMs).apply()
                vibrateSingle(context, 90L)
            }
        }
    }

    private fun vibrateSingle(context: Context, durationMs: Long) {
        val vib = vibrator(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    private fun vibratePattern(context: Context, timings: LongArray) {
        val vib = vibrator(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        }
    }

    private fun vibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
