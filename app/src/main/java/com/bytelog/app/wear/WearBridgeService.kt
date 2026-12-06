package com.bytelog.app.wear

import com.bytelog.app.ByteLogApplication
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.repository.FoodSearch
import com.bytelog.app.quick.QuickFoodActions
import com.bytelog.app.quick.QuickNotifications
import com.bytelog.app.recipes.UnitConverter
import com.bytelog.app.ui.logging.Portion
import com.bytelog.app.ui.logging.Portions
import com.bytelog.app.widget.WidgetUpdater
import com.bytelog.wear.shared.WearApprovalDecision
import com.bytelog.wear.shared.WearAskReply
import com.bytelog.wear.shared.WearAskRequest
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearJson
import com.bytelog.wear.shared.WearLogFoodRequest
import com.bytelog.wear.shared.WearLogFoodResponse
import com.bytelog.wear.shared.WearMealOption
import com.bytelog.wear.shared.WearPaths
import com.bytelog.wear.shared.WearPendingApproval
import com.bytelog.wear.shared.WearSearchRequest
import com.bytelog.wear.shared.WearSearchResponse
import com.bytelog.wear.shared.WearUndoRequest
import com.bytelog.wear.shared.WearUndoResponse
import com.bytelog.wear.shared.WearUnitOption
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Handles requests sent from the Nibl Wear OS companion app (Ask Sparky, voice food search,
 * portion-accurate food logging, undo, water logging, and nutrition sync).
 */
class WearBridgeService : WearableListenerService() {

    companion object {
        private const val MAX_WEAR_RESULTS = 8
        private const val REMOTE_SEARCH_TIMEOUT_MS = 8_000L
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val app = applicationContext as? ByteLogApplication ?: return
        val nodeId = messageEvent.sourceNodeId
        val payload = messageEvent.data.decodeToString()

        app.applicationScope.launch(Dispatchers.IO) {
            when (messageEvent.path) {
                WearPaths.MSG_REQUEST_SYNC -> WearSync.pushToday(app)
                WearPaths.MSG_ASK_SPARKY -> handleAskSparky(app, nodeId, payload)
                WearPaths.MSG_SPARKY_APPROVAL -> handleApproval(app, payload)
                WearPaths.MSG_SEARCH_FOOD -> handleSearchFood(app, nodeId, payload)
                WearPaths.MSG_LOG_FOOD -> handleLogFood(app, nodeId, payload)
                WearPaths.MSG_UNDO_LOG -> handleUndoLog(app, nodeId, payload)
                WearPaths.MSG_ADD_WATER -> handleAddWater(app)
            }
        }
    }

    private suspend fun handleAskSparky(app: ByteLogApplication, nodeId: String, payload: String) {
        val req = runCatching { WearJson.decodeFromString<WearAskRequest>(payload) }.getOrNull() ?: return
        val repo = app.chatRepository

        if (repo.isLoading.value) {
            reply(
                nodeId, WearPaths.MSG_SPARKY_REPLY,
                WearJson.encodeToString(
                    WearAskReply(
                        requestId = req.requestId,
                        answer = "",
                        error = "${com.bytelog.app.Brand.ASSISTANT} is still answering another question. Try again in a moment."
                    )
                )
            )
            return
        }

        // Wait briefly for initial chat history if the app just woke up in the background
        withTimeoutOrNull(8_000) { repo.messages.first { it.isNotEmpty() } }
        val before = repo.messages.value.map { it.id }.toSet()

        // Forward any pending web-research approvals to the watch so the user can approve/deny from the wrist
        val approvalJob = app.applicationScope.launch(Dispatchers.IO) {
            repo.pendingAction.collect { action ->
                if (action != null) {
                    val pending = WearPendingApproval(
                        requestId = req.requestId,
                        summary = action.summary,
                        items = action.items
                    )
                    reply(nodeId, WearPaths.MSG_SPARKY_PENDING_APPROVAL, WearJson.encodeToString(pending))
                }
            }
        }

        try {
            repo.sendMessage(req.prompt, imageBase64 = null, webResearch = req.web)
        } catch (e: Exception) {
            reply(
                nodeId, WearPaths.MSG_SPARKY_REPLY,
                WearJson.encodeToString(
                    WearAskReply(
                        requestId = req.requestId,
                        answer = "",
                        error = e.message ?: com.bytelog.app.Brand.pick("Couldn't reach Sparky.", "Couldn't get an answer.")
                    )
                )
            )
            return
        } finally {
            approvalJob.cancel()
        }

        val answerMsg = repo.messages.value.lastOrNull { it.role == "assistant" && it.id !in before }
        val plain = answerMsg?.content?.let { QuickNotifications.plain(it) }?.ifBlank { null }
        val askPrompt = answerMsg?.askUserPrompt
        val body = plain
            ?: askPrompt?.question?.ifBlank { null }
            ?: com.bytelog.app.Brand.pick("Sparky didn't return an answer. Try again on your phone.", "No answer came back. Try again on your phone.")
        val options = askPrompt?.options.orEmpty()

        // Refresh phone widgets & watch summary in case Sparky logged food, water, or weight
        runCatching { WidgetUpdater.updateAll(app) }
        val summary = WearSync.pushToday(app)

        reply(
            nodeId, WearPaths.MSG_SPARKY_REPLY,
            WearJson.encodeToString(
                WearAskReply(
                    requestId = req.requestId,
                    answer = body,
                    options = options,
                    summary = summary
                )
            )
        )
    }

    private fun handleApproval(app: ByteLogApplication, payload: String) {
        val decision = runCatching { WearJson.decodeFromString<WearApprovalDecision>(payload) }.getOrNull() ?: return
        app.chatRepository.resolvePendingAction(decision.approved)
    }

    private suspend fun handleSearchFood(app: ByteLogApplication, nodeId: String, payload: String) {
        val req = runCatching { WearJson.decodeFromString<WearSearchRequest>(payload) }.getOrNull() ?: return
        try {
            val repo = app.foodRepository
            val meals = repo.getAllMealTypes().first().ifEmpty { MealType.DEFAULT_MEAL_TYPES }
            val suggested = QuickFoodActions.mealNow(repo)
            val tokens = FoodSearch.tokens(req.query)

            val (logged, saved) = repo.searchOnDevice(req.query).first()
            var remote: List<FoodItem> = emptyList()
            if (logged.size + saved.size < MAX_WEAR_RESULTS) {
                withTimeoutOrNull(REMOTE_SEARCH_TIMEOUT_MS) {
                    repo.searchRemote(req.query).collect { remote = it }
                }
            }

            val foods = FoodSearch.combine(logged, saved, remote, tokens)
                .all
                .map { it.food }
                .take(MAX_WEAR_RESULTS)
            val lastPortions = runCatching { repo.lastPortions(foods.map { it.id }) }.getOrDefault(emptyMap())

            val matches = foods.map { food ->
                val last = lastPortions[food.id]?.let { Portion(it.first, it.second) }
                val defaultPortion = Portions.repeatOrDefault(food, last)
                val unitOptions = Portions.unitOptions(food)
                    .ifEmpty { listOf(defaultPortion.unit) }
                    .let { opts ->
                        if (opts.any { it.equals(defaultPortion.unit, ignoreCase = true) }) opts
                        else listOf(defaultPortion.unit) + opts
                    }
                    .map { unit ->
                        val canon = UnitConverter.canonical(unit)
                        val isFine = canon in setOf("g", "ml", "mg")
                        val ratio = food.servingRatio(1f, unit).takeIf { it > 0f } ?: 1f
                        WearUnitOption(
                            unit = unit,
                            ratioPerUnit = ratio,
                            stepSmall = Portions.step(unit, 10f),
                            stepLarge = Portions.step(unit, 100f),
                            quickAmounts = Portions.quickAmounts(food, unit),
                            isFine = isFine
                        )
                    }

                WearFoodMatch(
                    id = food.id,
                    name = food.name,
                    brand = food.brand,
                    servingSize = food.servingSize,
                    servingUnit = food.servingUnit,
                    baseCalories = food.calories,
                    baseProtein = food.protein,
                    baseCarbs = food.carbs,
                    baseFat = food.fat,
                    householdServings = food.householdServings,
                    defaultQuantity = defaultPortion.quantity,
                    defaultUnit = defaultPortion.unit,
                    units = unitOptions
                )
            }

            reply(
                nodeId, WearPaths.MSG_SEARCH_RESULTS,
                WearJson.encodeToString(
                    WearSearchResponse(
                        requestId = req.requestId,
                        query = req.query,
                        suggestedMealId = suggested.id,
                        suggestedMealName = suggested.name,
                        meals = meals.map { WearMealOption(it.id, it.name) },
                        matches = matches
                    )
                )
            )
        } catch (e: Exception) {
            reply(
                nodeId, WearPaths.MSG_SEARCH_RESULTS,
                WearJson.encodeToString(
                    WearSearchResponse(
                        requestId = req.requestId,
                        query = req.query,
                        error = e.message ?: "Search failed"
                    )
                )
            )
        }
    }

    private suspend fun handleLogFood(app: ByteLogApplication, nodeId: String, payload: String) {
        val req = runCatching { WearJson.decodeFromString<WearLogFoodRequest>(payload) }.getOrNull() ?: return
        try {
            val repo = app.foodRepository
            val m = req.food
            val food = FoodItem(
                id = m.id,
                name = m.name,
                brand = m.brand,
                servingSize = m.servingSize,
                servingUnit = m.servingUnit,
                calories = m.baseCalories,
                protein = m.baseProtein,
                carbs = m.baseCarbs,
                fat = m.baseFat,
                householdServings = m.householdServings
            )
            withTimeoutOrNull(4_000) { runCatching { repo.rememberFood(food) } }

            val portion = Portion(req.quantity, req.unit)
            val macros = Portions.macros(food, portion)
            val entry = FoodEntry(
                id = UUID.randomUUID().toString(),
                foodId = food.id,
                foodName = food.name,
                brandName = food.brand,
                mealTypeId = req.mealTypeId,
                mealName = req.mealName,
                quantity = portion.quantity,
                unit = portion.unit,
                calories = macros.calories,
                protein = macros.protein,
                carbs = macros.carbs,
                fat = macros.fat,
                entryDate = LocalDate.now().toString(),
                syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
            )
            repo.commitMultiAdd(listOf(entry))
            runCatching { WidgetUpdater.updateAll(app) }
            val summary = WearSync.pushToday(app)

            reply(
                nodeId, WearPaths.MSG_LOG_RESULT,
                WearJson.encodeToString(
                    WearLogFoodResponse(
                        requestId = req.requestId,
                        success = true,
                        entryId = entry.id,
                        foodName = entry.foodName,
                        portionLabel = Portions.describe(food, portion),
                        calories = entry.calories.roundToInt(),
                        mealName = entry.mealName,
                        summary = summary
                    )
                )
            )
        } catch (e: Exception) {
            reply(
                nodeId, WearPaths.MSG_LOG_RESULT,
                WearJson.encodeToString(
                    WearLogFoodResponse(
                        requestId = req.requestId,
                        success = false,
                        error = e.message ?: "Couldn't log food"
                    )
                )
            )
        }
    }

    private suspend fun handleUndoLog(app: ByteLogApplication, nodeId: String, payload: String) {
        val req = runCatching { WearJson.decodeFromString<WearUndoRequest>(payload) }.getOrNull() ?: return
        val entry = app.database.foodEntryDao().getEntryById(req.entryId)
        val ok = if (entry != null) {
            runCatching { app.foodRepository.undoLogged(listOf(entry)) }.isSuccess
        } else {
            false
        }
        runCatching { WidgetUpdater.updateAll(app) }
        val summary = WearSync.pushToday(app)
        reply(
            nodeId, WearPaths.MSG_UNDO_RESULT,
            WearJson.encodeToString(
                WearUndoResponse(
                    requestId = req.requestId,
                    success = ok,
                    foodName = entry?.foodName.orEmpty(),
                    summary = summary
                )
            )
        )
    }

    private suspend fun handleAddWater(app: ByteLogApplication) {
        val bottleOz = app.settingsRepository.defaultContainerOz.first()
        val bottleName = app.settingsRepository.defaultContainerName.first()
        app.waterRepository.quickAddWaterOz(
            date = LocalDate.now().toString(),
            amountOz = bottleOz,
            containerName = bottleName
        )
        runCatching { WidgetUpdater.updateAll(app) }
        WearSync.pushToday(app)
    }

    private suspend fun reply(nodeId: String, path: String, json: String) {
        runCatching {
            Wearable.getMessageClient(this).sendMessage(nodeId, path, json.encodeToByteArray()).await()
        }
    }
}
