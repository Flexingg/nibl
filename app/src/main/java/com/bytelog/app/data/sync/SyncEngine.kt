package com.bytelog.app.data.sync

import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope

/**
 * Settles food, water and weight together. Everything is saved in Room as it is logged; older versions (which sent
 * changes to a server) could leave changes marked as waiting, and this keeps them on the phone for good.
 */
class SyncEngine(
    private val food: FoodRepository,
    private val water: WaterRepository,
    private val weight: WeightRepository
) {
    /** How a day went: [food] is how many foods it has, [waterOz] its water total. */
    data class DayResult(val food: Result<Int>, val waterOz: Result<Float>)

    /** Settles every waiting change of every kind. */
    suspend fun pushAll(): Int = supervisorScope {
        val f = async { quietly(0) { food.pushPendingEntries().failed } }
        val w = async { quietly(0) { water.pushPendingWater() } }
        val k = async { quietly(0) { weight.pushPendingWeights() } }
        f.await() + w.await() + k.await()
    }

    /** Settles [date]'s food, water and weight. */
    suspend fun syncDay(date: String): DayResult = supervisorScope {
        val f = async { quietly(Result.failure<Int>(Exception("Food sync failed"))) { food.syncDateWithServer(date) } }
        val w = async { quietly(Result.failure<Float>(Exception("Water sync failed"))) { water.syncWaterForDate(date) } }
        val k = async { quietly(Unit) { weight.syncWeightForDate(date) } }
        val foodResult = f.await(); val waterResult = w.await(); k.await()
        DayResult(foodResult, waterResult)
    }

    private inline fun <T> quietly(fallback: T, block: () -> T): T =
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { fallback }
}
