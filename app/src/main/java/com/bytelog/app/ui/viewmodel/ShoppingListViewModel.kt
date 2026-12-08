package com.bytelog.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.IngredientAisle
import com.bytelog.app.data.repository.PlanRepository
import com.bytelog.app.data.repository.PriceRepository
import com.bytelog.app.data.repository.ShoppingItem
import com.bytelog.app.data.repository.ShoppingList
import com.bytelog.app.data.repository.ShoppingListResult
import com.bytelog.app.data.repository.StorePrice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

@Serializable
data class CustomShoppingItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val checked: Boolean = false,
    val inStock: Boolean = false,
) {
    val aisle: IngredientAisle get() = IngredientAisle.classify(name)
}

/** The shopping list for the next few days' planned food, plus random ad-hoc items, aisle grouping, In Stock, and Shopping Mode. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModel(
    private val plans: PlanRepository,
    private val prices: PriceRepository,
    private val foods: FoodRepository,
    private val today: () -> LocalDate = { LocalDate.now() },
    context: Context? = null,
) : ViewModel() {
    data class State(
        val days: Int = 7,
        val from: String = "",
        val to: String = "",
        val list: ShoppingListResult = ShoppingListResult(emptyList()),
        val checked: Set<String> = emptySet(),
        /** Items marked "In stock" / already in the pantry. */
        val removed: List<ShoppingItem> = emptyList(),
        val loading: Boolean = true,
    ) {
        val left: Int get() = list.items.count { it.key !in checked }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context?.getSharedPreferences("salt_custom_shopping", Context.MODE_PRIVATE)

    /** How the list is ordered: null = grouped by aisle (or store), or best value first by a nutrient per dollar. */
    private val _sort = MutableStateFlow<com.bytelog.app.data.repository.ValueMetric?>(null)
    val sort: StateFlow<com.bytelog.app.data.repository.ValueMetric?> = _sort.asStateFlow()
    fun setSort(m: com.bytelog.app.data.repository.ValueMetric?) { _sort.value = m }

    /** When true (default), group items cleanly by grocery aisle; when false, group by store. */
    private val _groupByAisle = MutableStateFlow(true)
    val groupByAisle: StateFlow<Boolean> = _groupByAisle.asStateFlow()
    fun setGroupByAisle(byAisle: Boolean) { _groupByAisle.value = byAisle }

    /** In-store Shopping Mode: large touch targets, progress bar, keeps screen awake, hides clutter. */
    private val _shoppingMode = MutableStateFlow(false)
    val shoppingMode: StateFlow<Boolean> = _shoppingMode.asStateFlow()
    fun toggleShoppingMode() { _shoppingMode.value = !_shoppingMode.value }

    /** Random ad-hoc household items added alongside meal-plan ingredients. */
    private val _customItems = MutableStateFlow(loadCustomItems())
    val customItems: StateFlow<List<CustomShoppingItem>> = _customItems.asStateFlow()

    private fun loadCustomItems(): List<CustomShoppingItem> {
        val raw = prefs?.getString("items", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CustomShoppingItem>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveCustomItems(list: List<CustomShoppingItem>) {
        _customItems.value = list
        prefs?.edit()?.putString("items", json.encodeToString(list))?.apply()
    }

    fun addCustomItem(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        saveCustomItems(_customItems.value + CustomShoppingItem(name = clean))
    }

    fun toggleCustomChecked(id: String) {
        saveCustomItems(_customItems.value.map { if (it.id == id) it.copy(checked = !it.checked) else it })
    }

    fun setCustomInStock(id: String, inStock: Boolean) {
        saveCustomItems(_customItems.value.map { if (it.id == id) it.copy(inStock = inStock, checked = false) else it })
    }

    fun deleteCustomItem(id: String) {
        saveCustomItems(_customItems.value.filterNot { it.id == id })
    }

    private val _days = MutableStateFlow(7)
    fun setDays(days: Int) { _days.value = days }

    private val planned = _days.flatMapLatest { n ->
        val start = today()
        plans.between(start.toString(), start.plusDays((n - 1).toLong()).toString())
    }

    /** The planned foods saved on the phone, so their servings and household measures convert. */
    private val servings = planned.mapLatest { list ->
        val ids = list.mapNotNull { it.foodId }.distinct()
        runCatching { foods.foodsByIds(ids) }.getOrDefault(emptyList()).associateBy { it.id }
    }

    val state: StateFlow<State> = combine(_days, planned, servings, prices.prices, prices.checks) { days, p, sv, pr, ch ->
        val byKey = pr.associateBy { it.key }
        val start = today()
        val all = ShoppingList.build(p, priceOf = { byKey[it] }, foodOf = { sv[it] })
        val (ticked, removed) = PriceRepository.split(ch)
        State(
            days = days, from = start.toString(), to = start.plusDays((days - 1).toLong()).toString(),
            list = ShoppingListResult(all.items.filter { it.key !in removed }),
            checked = ticked, removed = all.items.filter { it.key in removed }, loading = false
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, State())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun messageShown() { _message.value = null }

    fun toggle(item: ShoppingItem) {
        val on = item.key !in state.value.checked
        viewModelScope.launch { prices.check(item.key, on) }
    }

    /** Clears ticks and puts removed/in-stock items back. */
    fun clearChecks() {
        viewModelScope.launch { prices.clearChecks() }
        saveCustomItems(_customItems.value.map { it.copy(checked = false, inStock = false) })
    }

    /** Marks an item as "In stock" (off the list), or puts it back. */
    fun remove(item: ShoppingItem, removed: Boolean = true) { viewModelScope.launch { prices.remove(item.key, removed) } }

    fun savePrice(item: ShoppingItem, price: StorePrice) {
        viewModelScope.launch {
            val saved = runCatching { prices.save(item.foodId, item.name, item.brand, price) }
            _message.value = saved.exceptionOrNull()?.let { it.message ?: "Couldn't save the price" }
                ?: if (saved.getOrNull() == null) "Price cleared" else "Saved to ${item.name}"
        }
    }

    fun shareText(): String {
        val s = state.value
        val base = ShoppingList.asText(s.list, s.checked, "Shopping list · next ${s.days} days")
        val extras = _customItems.value.filter { !it.inStock }
        if (extras.isEmpty()) return base
        return base + "\n\nExtra items:\n" + extras.joinToString("\n") { (if (it.checked) "☑ " else "☐ ") + it.name }
    }
}
