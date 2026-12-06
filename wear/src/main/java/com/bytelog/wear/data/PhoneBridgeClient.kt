package com.bytelog.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.bytelog.wear.complication.NiblComplicationService
import com.bytelog.wear.shared.WearApprovalDecision
import com.bytelog.wear.shared.WearAskReply
import com.bytelog.wear.shared.WearAskRequest
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearJson
import com.bytelog.wear.shared.WearLogFoodRequest
import com.bytelog.wear.shared.WearLogFoodResponse
import com.bytelog.wear.shared.WearPaths
import com.bytelog.wear.shared.WearPendingApproval
import com.bytelog.wear.shared.WearSearchRequest
import com.bytelog.wear.shared.WearSearchResponse
import com.bytelog.wear.shared.WearTodaySummary
import com.bytelog.wear.shared.WearUndoRequest
import com.bytelog.wear.shared.WearUndoResponse
import com.bytelog.wear.tile.NiblTileService
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Companion transport between the Wear OS watch and the Salt phone app via Wearable Data Layer.
 */
object PhoneBridgeClient {
    private const val SEARCH_TIMEOUT_MS = 18_000L
    private const val LOG_TIMEOUT_MS = 12_000L
    private const val ASK_TIMEOUT_MS = 90_000L

    private val pendingAsk = ConcurrentHashMap<String, CompletableDeferred<WearAskReply>>()
    private val pendingSearch = ConcurrentHashMap<String, CompletableDeferred<WearSearchResponse>>()
    private val pendingLog = ConcurrentHashMap<String, CompletableDeferred<WearLogFoodResponse>>()
    private val pendingUndo = ConcurrentHashMap<String, CompletableDeferred<WearUndoResponse>>()

    private val _pendingApproval = MutableStateFlow<WearPendingApproval?>(null)
    val pendingApproval: StateFlow<WearPendingApproval?> = _pendingApproval.asStateFlow()

    private val _phoneConnected = MutableStateFlow(true)
    val phoneConnected: StateFlow<Boolean> = _phoneConnected.asStateFlow()

    suspend fun findPhoneNodeId(context: Context): String? {
        val capNode = runCatching {
            val info = Wearable.getCapabilityClient(context)
                .getCapability(WearPaths.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE)
                .await()
            info.nodes.firstOrNull { it.isNearby }?.id ?: info.nodes.firstOrNull()?.id
        }.getOrNull()
        if (capNode != null) {
            _phoneConnected.value = true
            return capNode
        }
        val fallback = runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            nodes.firstOrNull { it.isNearby }?.id ?: nodes.firstOrNull()?.id
        }.getOrNull()
        _phoneConnected.value = fallback != null
        return fallback
    }

    /** Pulls the latest cached /nibl/today DataItem and nudges the phone to publish a fresh snapshot. */
    suspend fun syncToday(context: Context) {
        WearSummaryStore.ensureLoaded(context)
        runCatching {
            val items = Wearable.getDataClient(context).dataItems.await()
            try {
                for (item in items) {
                    if (item.uri.path == WearPaths.DATA_TODAY) {
                        val json = DataMapItem.fromDataItem(item).dataMap.getString(WearPaths.DATA_KEY_JSON)
                        val summary = json?.let { WearTodaySummary.decode(it) }
                        if (summary != null) {
                            WearSummaryStore.save(context, summary)
                            refreshSurfaces(context)
                        }
                    }
                }
            } finally {
                items.release()
            }
        }
        val nodeId = findPhoneNodeId(context) ?: return
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_REQUEST_SYNC, ByteArray(0)).await()
        }
    }

    suspend fun askAssistant(context: Context, prompt: String, web: Boolean = false): WearAskReply {
        val requestId = UUID.randomUUID().toString()
        val nodeId = findPhoneNodeId(context)
            ?: return WearAskReply(requestId, "", error = "Phone not connected. Open Salt on your phone.")

        val deferred = CompletableDeferred<WearAskReply>()
        pendingAsk[requestId] = deferred
        _pendingApproval.value = null
        try {
            val payload = WearJson.encodeToString(WearAskRequest(requestId, prompt, web))
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_ASK_ASSISTANT, payload.encodeToByteArray()).await()
            return withTimeoutOrNull(ASK_TIMEOUT_MS) { deferred.await() }
                ?: WearAskReply(requestId, "", error = context.getString(com.bytelog.wear.R.string.assistant_timeout))
        } catch (e: Exception) {
            return WearAskReply(requestId, "", error = e.message ?: "Couldn't reach your phone.")
        } finally {
            pendingAsk.remove(requestId)
            _pendingApproval.value = null
        }
    }

    suspend fun sendApproval(context: Context, requestId: String, approved: Boolean) {
        _pendingApproval.value = null
        val nodeId = findPhoneNodeId(context) ?: return
        val payload = WearJson.encodeToString(WearApprovalDecision(requestId, approved))
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_ASSISTANT_APPROVAL, payload.encodeToByteArray()).await()
        }
    }

    suspend fun searchFood(context: Context, query: String): WearSearchResponse {
        val requestId = UUID.randomUUID().toString()
        val nodeId = findPhoneNodeId(context)
            ?: return WearSearchResponse(requestId, query, error = "Phone not connected.")

        val deferred = CompletableDeferred<WearSearchResponse>()
        pendingSearch[requestId] = deferred
        try {
            val payload = WearJson.encodeToString(WearSearchRequest(requestId, query))
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_SEARCH_FOOD, payload.encodeToByteArray()).await()
            return withTimeoutOrNull(SEARCH_TIMEOUT_MS) { deferred.await() }
                ?: WearSearchResponse(requestId, query, error = "Search timed out. Try again.")
        } catch (e: Exception) {
            return WearSearchResponse(requestId, query, error = e.message ?: "Search failed.")
        } finally {
            pendingSearch.remove(requestId)
        }
    }

    suspend fun logFood(
        context: Context,
        food: WearFoodMatch,
        quantity: Float,
        unit: String,
        mealTypeId: String,
        mealName: String
    ): WearLogFoodResponse {
        val requestId = UUID.randomUUID().toString()
        val nodeId = findPhoneNodeId(context)
            ?: return WearLogFoodResponse(requestId, success = false, error = "Phone not connected.")

        val deferred = CompletableDeferred<WearLogFoodResponse>()
        pendingLog[requestId] = deferred
        try {
            val payload = WearJson.encodeToString(
                WearLogFoodRequest(requestId, food, quantity, unit, mealTypeId, mealName)
            )
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_LOG_FOOD, payload.encodeToByteArray()).await()
            return withTimeoutOrNull(LOG_TIMEOUT_MS) { deferred.await() }
                ?: WearLogFoodResponse(requestId, success = false, error = "Timed out while logging.")
        } catch (e: Exception) {
            return WearLogFoodResponse(requestId, success = false, error = e.message ?: "Couldn't log food.")
        } finally {
            pendingLog.remove(requestId)
        }
    }

    suspend fun undoLog(context: Context, entryId: String): WearUndoResponse {
        val requestId = UUID.randomUUID().toString()
        val nodeId = findPhoneNodeId(context)
            ?: return WearUndoResponse(requestId, success = false)

        val deferred = CompletableDeferred<WearUndoResponse>()
        pendingUndo[requestId] = deferred
        try {
            val payload = WearJson.encodeToString(WearUndoRequest(requestId, entryId))
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_UNDO_LOG, payload.encodeToByteArray()).await()
            return withTimeoutOrNull(LOG_TIMEOUT_MS) { deferred.await() }
                ?: WearUndoResponse(requestId, success = false)
        } catch (_: Exception) {
            return WearUndoResponse(requestId, success = false)
        } finally {
            pendingUndo.remove(requestId)
        }
    }

    suspend fun addWater(context: Context): Boolean {
        val nodeId = findPhoneNodeId(context) ?: return false
        return runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, WearPaths.MSG_ADD_WATER, ByteArray(0)).await()
            true
        }.getOrDefault(false)
    }

    internal fun onAssistantReply(context: Context, reply: WearAskReply) {
        reply.summary?.let {
            WearSummaryStore.save(context, it)
            refreshSurfaces(context)
        }
        pendingAsk[reply.requestId]?.complete(reply)
    }

    internal fun onPendingApproval(approval: WearPendingApproval) {
        if (pendingAsk.containsKey(approval.requestId)) {
            _pendingApproval.value = approval
        }
    }

    internal fun onSearchResults(response: WearSearchResponse) {
        pendingSearch[response.requestId]?.complete(response)
    }

    internal fun onLogResult(context: Context, response: WearLogFoodResponse) {
        response.summary?.let {
            WearSummaryStore.save(context, it)
            refreshSurfaces(context)
        }
        pendingLog[response.requestId]?.complete(response)
    }

    internal fun onUndoResult(context: Context, response: WearUndoResponse) {
        response.summary?.let {
            WearSummaryStore.save(context, it)
            refreshSurfaces(context)
        }
        pendingUndo[response.requestId]?.complete(response)
    }

    fun refreshSurfaces(context: Context) {
        runCatching {
            TileService.getUpdater(context).requestUpdate(NiblTileService::class.java)
        }
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, NiblComplicationService::class.java)
            ).requestUpdateAll()
        }
    }
}
