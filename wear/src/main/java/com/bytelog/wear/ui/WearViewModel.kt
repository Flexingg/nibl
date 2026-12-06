package com.bytelog.wear.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.wear.data.PhoneBridgeClient
import com.bytelog.wear.data.WearSummaryStore
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearLogFoodResponse
import com.bytelog.wear.shared.WearMealOption
import com.bytelog.wear.shared.WearPendingApproval
import com.bytelog.wear.shared.WearTodaySummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AskAssistantUiState(
    val prompt: String = "",
    val isLoading: Boolean = false,
    val answer: String? = null,
    val options: List<String> = emptyList(),
    val error: String? = null
)

data class FoodSearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val matches: List<WearFoodMatch> = emptyList(),
    val suggestedMealId: String = "lunch",
    val suggestedMealName: String = "Lunch",
    val meals: List<WearMealOption> = WearTodaySummary.defaultMeals(),
    val error: String? = null
)

data class PortionEditorUiState(
    val food: WearFoodMatch? = null,
    val quantity: Float = 1f,
    val unit: String = "serving",
    val meal: WearMealOption = WearMealOption("lunch", "Lunch"),
    val meals: List<WearMealOption> = WearTodaySummary.defaultMeals(),
    val isLogging: Boolean = false,
    val logResult: WearLogFoodResponse? = null,
    val isUndoing: Boolean = false,
    val undone: Boolean = false
)

class WearViewModel(application: Application) : AndroidViewModel(application) {

    val summary: StateFlow<WearTodaySummary> = WearSummaryStore.summary
    val phoneConnected: StateFlow<Boolean> = PhoneBridgeClient.phoneConnected
    val pendingApproval: StateFlow<WearPendingApproval?> = PhoneBridgeClient.pendingApproval

    private val _assistant = MutableStateFlow(AskAssistantUiState())
    val assistant: StateFlow<AskAssistantUiState> = _assistant.asStateFlow()

    private val _search = MutableStateFlow(FoodSearchUiState())
    val search: StateFlow<FoodSearchUiState> = _search.asStateFlow()

    private val _portion = MutableStateFlow(PortionEditorUiState())
    val portion: StateFlow<PortionEditorUiState> = _portion.asStateFlow()

    private val _waterJustLogged = MutableStateFlow(false)
    val waterJustLogged: StateFlow<Boolean> = _waterJustLogged.asStateFlow()

    init {
        WearSummaryStore.ensureLoaded(application)
        refreshToday()
    }

    fun refreshToday() {
        viewModelScope.launch {
            PhoneBridgeClient.syncToday(getApplication())
        }
    }

    fun askAssistant(prompt: String, web: Boolean = false) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        _assistant.value = AskAssistantUiState(prompt = clean, isLoading = true)
        viewModelScope.launch {
            val reply = PhoneBridgeClient.askAssistant(getApplication(), clean, web = web)
            _assistant.value = AskAssistantUiState(
                prompt = clean,
                isLoading = false,
                answer = reply.answer.ifBlank { null },
                options = reply.options,
                error = reply.error
            )
        }
    }

    fun resolveApproval(requestId: String, approved: Boolean) {
        viewModelScope.launch {
            PhoneBridgeClient.sendApproval(getApplication(), requestId, approved)
        }
    }

    fun searchFood(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        val currentSummary = summary.value
        _search.value = FoodSearchUiState(
            query = clean,
            isLoading = true,
            suggestedMealId = currentSummary.suggestedMealId,
            suggestedMealName = currentSummary.suggestedMealName,
            meals = currentSummary.meals
        )
        viewModelScope.launch {
            val response = PhoneBridgeClient.searchFood(getApplication(), clean)
            _search.value = FoodSearchUiState(
                query = clean,
                isLoading = false,
                matches = response.matches,
                suggestedMealId = response.suggestedMealId,
                suggestedMealName = response.suggestedMealName,
                meals = response.meals.ifEmpty { currentSummary.meals },
                error = response.error
            )
        }
    }

    fun selectFood(food: WearFoodMatch) {
        val s = _search.value
        val meals = s.meals.ifEmpty { summary.value.meals }.ifEmpty { WearTodaySummary.defaultMeals() }
        val defaultMeal = meals.firstOrNull { it.id == s.suggestedMealId }
            ?: meals.firstOrNull { it.name.equals(s.suggestedMealName, ignoreCase = true) }
            ?: meals.first()
        _portion.value = PortionEditorUiState(
            food = food,
            quantity = food.defaultQuantity,
            unit = food.defaultUnit,
            meal = defaultMeal,
            meals = meals
        )
    }

    fun stepQuantity(deltaSteps: Int) {
        _portion.update { st ->
            val food = st.food ?: return@update st
            st.copy(quantity = food.adjustQuantity(st.quantity, st.unit, deltaSteps))
        }
    }

    fun setQuickQuantity(quantity: Float) {
        _portion.update { st -> st.copy(quantity = quantity.coerceAtLeast(0.05f)) }
    }

    fun setUnit(newUnit: String) {
        _portion.update { st ->
            val food = st.food ?: return@update st
            val converted = food.convert(st.quantity, st.unit, newUnit)
            st.copy(quantity = converted, unit = newUnit)
        }
    }

    fun setMeal(meal: WearMealOption) {
        _portion.update { st -> st.copy(meal = meal) }
    }

    fun logSelectedFood(onFinished: () -> Unit) {
        val st = _portion.value
        val food = st.food ?: return
        if (st.isLogging) return
        _portion.update { it.copy(isLogging = true, logResult = null, undone = false) }
        viewModelScope.launch {
            val result = PhoneBridgeClient.logFood(
                context = getApplication(),
                food = food,
                quantity = st.quantity,
                unit = st.unit,
                mealTypeId = st.meal.id,
                mealName = st.meal.name
            )
            _portion.update { it.copy(isLogging = false, logResult = result) }
            onFinished()
        }
    }

    fun undoLastLog() {
        val entryId = _portion.value.logResult?.entryId ?: return
        if (_portion.value.isUndoing || _portion.value.undone) return
        _portion.update { it.copy(isUndoing = true) }
        viewModelScope.launch {
            val res = PhoneBridgeClient.undoLog(getApplication(), entryId)
            _portion.update { it.copy(isUndoing = false, undone = res.success) }
        }
    }

    fun addWaterBottle() {
        viewModelScope.launch {
            if (PhoneBridgeClient.addWater(getApplication())) {
                _waterJustLogged.value = true
                kotlinx.coroutines.delay(2_000)
                _waterJustLogged.value = false
            }
        }
    }
}
