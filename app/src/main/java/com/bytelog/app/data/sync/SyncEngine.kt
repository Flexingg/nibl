package com.bytelog.app.data.sync

import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope

/**
 * The one way the phone and Sparky are brought in step, for food, water and weight alike. Each kind follows the
 * same rule, kept in its repository behind its own lock: a change is saved on the phone as pending, sent, and only
 * marked sent once Sparky has it; a download never drops anything still pending. This class runs the three side
 * by side (they don't depend on each other), so a day takes as long as its slowest part instead of all of them.
 */
class SyncEngine(
    private val food: FoodRepository,
    private val water: WaterRepository,
    private val weight: WeightRepository
) {
    /** How a day's sync went. [food] is how many foods Sparky has that day; [waterOz] its water total. */
    data class DayResult(
        val food: Result<Int>,
        val waterOz: Result<Float>,
        /** Changes still on the phone that Sparky hasn't accepted (sent again next time). */
        val waiting: Int,
        /** What Sparky said when it last refused a food change, if it did. */
        val pushError: String?
    )

    /** Sends every pending change of every kind. Returns how many are still waiting. */
    suspend fun pushAll(): Int = supervisorScope {
        val f = async { quietly(0) { food.pushPendingEntries().failed } }
        val w = async { quietly(0) { water.pushPendingWater() } }
        val k = async { quietly(0) { weight.pushPendingWeights() } }
        f.await() + w.await() + k.await()
    }

    /**
     * Sends what's pending, then brings [date]'s food, water and weight back from Sparky, all three at once.
     * One part failing (or timing out) doesn't hold up or undo the others.
     */
    suspend fun syncDay(date: String): DayResult = supervisorScope {
        val f = async { quietly(Result.failure<Int>(Exception("Food sync failed"))) { food.syncDateWithServer(date) } }
        val w = async { quietly(Result.failure<Float>(Exception("Water sync failed"))) { water.syncWaterForDate(date) } }
        val k = async { quietly(Unit) { weight.syncWeightForDate(date) } }
        val foodResult = f.await(); val waterResult = w.await(); k.await()
        DayResult(foodResult, waterResult, waiting(), food.lastPushError)
    }

    /** Changes of any kind still waiting for Sparky. */
    suspend fun waiting(): Int = quietly(0) { food.countPendingSync() + water.countPending() + weight.countPending() }

    private inline fun <T> quietly(fallback: T, block: () -> T): T =
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { fallback }
}
