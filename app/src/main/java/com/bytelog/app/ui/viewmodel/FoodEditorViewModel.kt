package com.bytelog.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.LibraryFood
import com.bytelog.app.data.remote.FoodNutrients
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Another way to measure the food: one [unit] ("slice", "cup", "scoop") weighs [amount] of the food's serving unit
 * ("1 slice = 28 g"), and [usual] of them is the amount logging starts at.
 */
data class ServingRow(val unit: String = "", val amount: String = "", val usual: String = "1")

/** The editor's fields as typed. Numbers stay text until saved so a half-typed "1." isn't fought. */
data class FoodForm(
    val name: String = "",
    val brand: String = "",
    val barcode: String = "",
    val servingSize: String = "",
    val servingUnit: String = "g",
    val calories: String = "",
    val protein: String = "",
    val carbs: String = "",
    val fat: String = "",
    val fiber: String = "",
    val sugars: String = "",
    val saturatedFat: String = "",
    val sodium: String = "",
    val cholesterol: String = "",
    val potassium: String = "",
    val servings: List<ServingRow> = emptyList(),
    val extraBarcodes: List<String> = emptyList(),
    val notes: String = "",
    /** The food's photo on the phone. */
    val imagePath: String? = null
) {
    private fun f(s: String) = s.replace(',', '.').trim().toFloatOrNull()

    /** Calories in one of [row], for showing beside it. */
    fun caloriesPer(row: ServingRow): Float? {
        val size = f(servingSize)?.takeIf { it > 0f } ?: return null
        val amount = f(row.amount)?.takeIf { it > 0f } ?: return null
        return (f(calories) ?: return null) * amount / size
    }

    /** The other servings, notes, barcodes and photo, as the repository stores them. */
    fun details(): com.bytelog.app.data.repository.FoodRepository.FoodDetails {
        val size = f(servingSize)?.takeIf { it > 0f } ?: 1f
        return com.bytelog.app.data.repository.FoodRepository.FoodDetails(
            households = servings.mapNotNull { r ->
                val amount = f(r.amount)?.takeIf { it > 0f } ?: return@mapNotNull null
                r.unit.trim().takeIf { it.isNotEmpty() }?.let {
                    com.bytelog.app.recipes.HouseholdServing(it, amount / size, f(r.usual)?.takeIf { q -> q > 0f } ?: 1f)
                }
            },
            extraBarcodes = extraBarcodes.map { it.trim() }.filter { it.isNotEmpty() },
            notes = notes.trim().ifBlank { null },
            imagePath = imagePath
        )
    }

    /** What's wrong with the form, or null when it can be saved. */
    val problem: String?
        get() = when {
            name.isBlank() -> "Give the food a name"
            (f(servingSize) ?: 0f) <= 0f -> "Serving size must be more than 0"
            servingUnit.isBlank() -> "Pick a serving unit"
            f(calories) == null -> "Enter the calories"
            listOf(calories, protein, carbs, fat, fiber, sugars, saturatedFat, sodium, cholesterol, potassium)
                .any { it.isNotBlank() && (f(it) == null || f(it)!! < 0f) } -> "Numbers can't be negative or blank-ish"
            servings.any { it.unit.isBlank() || (f(it.amount) ?: 0f) <= 0f } -> "Each extra serving needs a name and an amount"
            servings.map { it.unit.trim().lowercase() }.let { u -> u.size != u.toSet().size || servingUnit.trim().lowercase() in u } ->
                "Two servings have the same name"
            else -> null
        }

    /** Calories implied by the macros (4/4/9), to flag a likely typo. */
    val macroCalories: Float get() = 4f * (f(protein) ?: 0f) + 4f * (f(carbs) ?: 0f) + 9f * (f(fat) ?: 0f)

    /** True when the stated calories and the macros disagree by more than 20% (and 25 kcal). */
    val macrosDisagree: Boolean
        get() {
            val c = f(calories) ?: return false
            val m = macroCalories
            return m > 0f && abs(c - m) > 25f && abs(c - m) > 0.2f * maxOf(c, m)
        }

    fun nutrients() = FoodNutrients(
        servingSize = f(servingSize) ?: 100f,
        servingUnit = servingUnit.trim(),
        calories = f(calories) ?: 0f,
        protein = f(protein) ?: 0f,
        carbs = f(carbs) ?: 0f,
        fat = f(fat) ?: 0f,
        fiber = f(fiber), sugars = f(sugars), saturatedFat = f(saturatedFat),
        sodium = f(sodium), cholesterol = f(cholesterol), potassium = f(potassium)
    )

    companion object {
        fun num(v: Float?): String {
            if (v == null) return ""
            val r = Math.round(v * 100f) / 100f
            return if (r == r.toLong().toFloat()) r.toLong().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
        }

        fun from(food: LibraryFood) = FoodForm(
            name = food.name, brand = food.brand.orEmpty(), barcode = food.barcode.orEmpty(),
            servingSize = num(food.nutrients.servingSize), servingUnit = food.nutrients.servingUnit,
            calories = num(food.nutrients.calories), protein = num(food.nutrients.protein),
            carbs = num(food.nutrients.carbs), fat = num(food.nutrients.fat),
            fiber = num(food.nutrients.fiber), sugars = num(food.nutrients.sugars),
            saturatedFat = num(food.nutrients.saturatedFat), sodium = num(food.nutrients.sodium),
            cholesterol = num(food.nutrients.cholesterol), potassium = num(food.nutrients.potassium),
            servings = food.households.map { ServingRow(it.unit, num(it.perUnit * food.nutrients.servingSize), num(it.quantity)) },
            extraBarcodes = food.extraBarcodes, notes = food.notes.orEmpty(), imagePath = food.imagePath
        )

        fun from(food: FoodItem) = FoodForm(
            name = food.name, brand = food.brand.orEmpty(), barcode = food.barcode.orEmpty(),
            servingSize = num(food.servingSize), servingUnit = food.servingUnit,
            calories = num(food.calories), protein = num(food.protein), carbs = num(food.carbs), fat = num(food.fat),
            fiber = num(food.fiber?.takeIf { it > 0f }), sugars = num(food.sugars), saturatedFat = num(food.saturatedFat),
            sodium = num(food.sodium), cholesterol = num(food.cholesterol), potassium = num(food.potassium),
            servings = com.bytelog.app.recipes.HouseholdServings.decode(food.householdServings)
                .map { ServingRow(it.unit, num(it.perUnit * food.servingSize), num(it.quantity)) },
            extraBarcodes = food.allBarcodes.drop(if (food.barcode.isNullOrBlank()) 0 else 1),
            notes = food.notes.orEmpty(), imagePath = food.imagePath
        )
    }
}

data class FoodEditorState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val food: FoodRepository.EditableFood? = null,
    val form: FoodForm = FoodForm(),
    val original: FoodForm = FoodForm(),
    /** Edits reach every diary entry of the food unless turned off. */
    val updatePastEntries: Boolean = true,
    val saving: Boolean = false,
    val saveError: String? = null,
    /** Set once saved or deleted: the food as stored now (null after a delete). */
    val finished: Boolean = false,
    val savedFood: FoodItem? = null
) {
    val owned get() = food?.owned == true
    val dirty get() = form != original
    /** Editing someone else's food saves a copy, so it's worth saving even unchanged. */
    val canSave get() = !loading && !saving && food != null && form.problem == null && (dirty || !owned)
}

/** Loads a food, edits it and saves it back (or, for a product kept from search, as the user's own copy). */
class FoodEditorViewModel(
    private val foodRepository: FoodRepository,
    private val foodId: String,
    /** Where store and price are kept; null hides that section. */
    private val prices: com.bytelog.app.data.repository.PriceRepository? = null
) : ViewModel() {
    private val _state = MutableStateFlow(FoodEditorState())
    val state: StateFlow<FoodEditorState> = _state.asStateFlow()

    /** Store and price, edited and saved on their own (they don't change the food's nutrition). */
    data class PriceState(
        val draft: com.bytelog.app.ui.components.PriceDraft = com.bytelog.app.ui.components.PriceDraft(),
        val saved: com.bytelog.app.ui.components.PriceDraft = com.bytelog.app.ui.components.PriceDraft(),
        val saving: Boolean = false,
        val status: String? = null
    ) { val dirty get() = draft != saved }

    private val _price = MutableStateFlow(PriceState())
    val price: StateFlow<PriceState> = _price.asStateFlow()
    val hasPrices: Boolean get() = prices != null

    fun editPrice(d: com.bytelog.app.ui.components.PriceDraft) = _price.update { it.copy(draft = d, status = null) }

    /** The units a price can use: the food's own, as saved. */
    val priceUnits: List<String> get() {
        val f = _state.value.food ?: return emptyList()
        val item = f.food?.toFoodItem(f.local) ?: f.local ?: return emptyList()
        return com.bytelog.app.data.repository.ShoppingList.priceUnits(item)
    }

    private fun priceTarget(): Triple<String?, String, String?>? {
        val f = _state.value.food ?: return null
        return f.local?.let { Triple(it.id, it.name, it.brand) }
    }

    private fun loadPrice() {
        val repo = prices ?: return
        val (id, name, brand) = priceTarget() ?: return
        viewModelScope.launch {
            val p = runCatching { repo.get(id, name, brand) }.getOrNull()
            val d = com.bytelog.app.ui.components.PriceDraft.from(p?.toStorePrice())
            _price.update { it.copy(draft = d, saved = d) }
        }
    }

    fun savePrice() {
        val repo = prices ?: return
        val (id, name, brand) = priceTarget() ?: return
        val d = _price.value.draft
        if (d.problem(priceUnits) != null) return
        _price.update { it.copy(saving = true, status = null) }
        viewModelScope.launch {
            val r = runCatching { repo.save(id, name, brand, d.toPrice()) }
            _price.update { it.copy(saving = false, saved = d, status = r.exceptionOrNull()?.let { e -> e.message ?: "Couldn't save the price" } ?: if (r.getOrNull() == null) "Price cleared" else "Saved") }
        }
    }

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            foodRepository.loadFoodForEditing(foodId)
                .onSuccess { f ->
                    val form = f.food?.let { FoodForm.from(it) } ?: f.local?.let { FoodForm.from(it) } ?: FoodForm()
                    _state.update { it.copy(loading = false, food = f, form = form, original = form) }
                    loadPrice()
                }
                .onFailure { e ->
                    _state.update { it.copy(loading = false, loadError = e.message ?: "Couldn't load the food") }
                }
        }
    }

    fun edit(change: (FoodForm) -> FoodForm) = _state.update { it.copy(form = change(it.form), saveError = null) }

    /** A photo picked or taken for the food: kept on the phone, shown now, stored with the food on save. */
    fun setPhoto(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val path = com.bytelog.app.ui.foods.FoodPhotos.keep(context, uri)
            if (path == null) _state.update { it.copy(saveError = "Couldn't read that photo") }
            else edit { it.copy(imagePath = path) }
        }
    }

    fun removePhoto() = edit { it.copy(imagePath = null) }

    /** A scanned or typed barcode: the main one if there's none yet, else one more. */
    fun addBarcode(code: String) {
        val c = code.filter(Char::isDigit)
        if (c.isEmpty()) return
        edit { f ->
            when {
                f.barcode.isBlank() -> f.copy(barcode = c)
                c == f.barcode || c in f.extraBarcodes -> f
                else -> f.copy(extraBarcodes = f.extraBarcodes + c)
            }
        }
    }

    fun setUpdatePastEntries(on: Boolean) = _state.update { it.copy(updatePastEntries = on) }

    fun save() {
        val s = _state.value
        val food = s.food ?: return
        if (!s.canSave) return
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            val f = s.form
            foodRepository.saveFoodEdit(
                original = food,
                name = f.name.trim(),
                brand = f.brand.trim().ifBlank { null },
                barcode = f.barcode.trim().ifBlank { null },
                nutrients = f.nutrients(),
                updatePastEntries = s.updatePastEntries,
                details = f.details()
            ).onSuccess { saved ->
                _state.update { it.copy(saving = false, finished = true, savedFood = saved) }
            }.onFailure { e ->
                _state.update { it.copy(saving = false, saveError = e.message ?: "Couldn't save") }
            }
        }
    }

    fun delete(hideOnly: Boolean) {
        val id = _state.value.food?.local?.id ?: return
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            foodRepository.deleteFood(id, hideOnly)
                .onSuccess { _state.update { it.copy(saving = false, finished = true, savedFood = null) } }
                .onFailure { e -> _state.update { it.copy(saving = false, saveError = e.message ?: "Couldn't delete") } }
        }
    }
}

/** The user's own foods, searchable. */
class MyFoodsViewModel(private val foodRepository: FoodRepository) : ViewModel() {
    data class State(val loading: Boolean = true, val error: String? = null, val foods: List<LibraryFood> = emptyList(), val query: String = "")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: kotlinx.coroutines.Job? = null

    init { refresh() }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        refresh(debounceMs = 250)
    }

    fun refresh(debounceMs: Long = 0) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounceMs > 0) kotlinx.coroutines.delay(debounceMs)
            _state.update { it.copy(loading = true, error = null) }
            foodRepository.myFoods(_state.value.query)
                .onSuccess { list -> _state.update { it.copy(loading = false, foods = list) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load the food") } }
        }
    }
}
