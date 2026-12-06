package com.bytelog.app.data.repository

import com.bytelog.app.data.local.db.FoodPriceDao
import com.bytelog.app.data.local.model.FoodPrice
import com.bytelog.app.data.local.model.ShoppingCheck
import kotlinx.coroutines.flow.Flow

/** Where a food is bought and its price for an amount. Every field can be null. */
data class StorePrice(
    val store: String? = null,
    val price: Float? = null,
    val quantity: Float? = null,
    val unit: String? = null,
    /** What it comes in ("tub"), when that isn't one of the food's units; [quantity] [unit] is one package. */
    val packageName: String? = null
) {
    val isEmpty get() = store == null && price == null && quantity == null && unit == null && packageName == null
}

/** Where foods are bought and what they cost, saved on the phone for the shopping list. */
class PriceRepository(private val dao: FoodPriceDao) {
    val prices: Flow<List<FoodPrice>> = dao.all()
    val checks: Flow<List<ShoppingCheck>> = dao.checks()

    suspend fun get(foodId: String?, name: String, brand: String?): FoodPrice? =
        dao.get(ShoppingList.keyOf(foodId, name, brand)) ?: dao.get(ShoppingList.keyOf(null, name, brand))

    /** Saves a food's store and price; all empty clears them. Returns what is stored now. */
    suspend fun save(foodId: String?, name: String, brand: String?, price: StorePrice): FoodPrice? {
        val key = ShoppingList.keyOf(foodId, name, brand)
        val local = FoodPrice(key, foodId, name, brand, price.store?.trim()?.ifBlank { null }, price.price, price.quantity, price.unit?.trim()?.ifBlank { null }, price.packageName?.trim()?.ifBlank { null })
        if (local.isEmpty && local.quantity == null) dao.delete(key) else dao.upsert(local)
        return local.takeUnless { it.isEmpty && it.quantity == null }
    }

    suspend fun check(key: String, on: Boolean) = if (on) dao.check(ShoppingCheck(key)) else dao.uncheck(key)

    /** Takes an item off the shopping list (bought, or already in the cupboard), or puts it back. */
    suspend fun remove(key: String, removed: Boolean) = if (removed) dao.check(ShoppingCheck(REMOVED + key)) else dao.uncheck(REMOVED + key)
    suspend fun clearChecks() = dao.clearChecks()

    companion object {
        /** Removed items are kept as ticks under this prefix. */
        const val REMOVED = "x:"

        /** Ticked and removed keys from the stored ticks. */
        fun split(checks: List<ShoppingCheck>): Pair<Set<String>, Set<String>> {
            val (removed, ticked) = checks.map { it.key }.partition { it.startsWith(REMOVED) }
            return ticked.toSet() to removed.map { it.removePrefix(REMOVED) }.toSet()
        }
    }
}
