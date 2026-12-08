package com.bytelog.wear.data

import com.bytelog.wear.shared.WearAskReply
import com.bytelog.wear.shared.WearJson
import com.bytelog.wear.shared.WearLogFoodResponse
import com.bytelog.wear.shared.WearPaths
import com.bytelog.wear.shared.WearPendingApproval
import com.bytelog.wear.shared.WearSearchResponse
import com.bytelog.wear.shared.WearTodaySummary
import com.bytelog.wear.shared.WearUndoResponse
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

/**
 * Listens for live nutrition updates and RPC replies from the Salt phone app,
 * refreshing the Wear OS Tile and watch face complication automatically.
 */
class WearDataListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == WearPaths.DATA_TODAY) {
                val json = DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WearPaths.DATA_KEY_JSON)
                val summary = json?.let { WearTodaySummary.decode(it) }
                if (summary != null) {
                    WearSummaryStore.save(applicationContext, summary)
                    WearNudgeEvaluator.evaluate(applicationContext, summary)
                    PhoneBridgeClient.refreshSurfaces(applicationContext)
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val payload = messageEvent.data.decodeToString()
        when (messageEvent.path) {
            WearPaths.MSG_ASSISTANT_REPLY -> {
                runCatching { WearJson.decodeFromString<WearAskReply>(payload) }
                    .getOrNull()?.let { PhoneBridgeClient.onAssistantReply(applicationContext, it) }
            }
            WearPaths.MSG_ASSISTANT_PENDING_APPROVAL -> {
                runCatching { WearJson.decodeFromString<WearPendingApproval>(payload) }
                    .getOrNull()?.let { PhoneBridgeClient.onPendingApproval(it) }
            }
            WearPaths.MSG_SEARCH_RESULTS -> {
                runCatching { WearJson.decodeFromString<WearSearchResponse>(payload) }
                    .getOrNull()?.let { PhoneBridgeClient.onSearchResults(it) }
            }
            WearPaths.MSG_LOG_RESULT -> {
                runCatching { WearJson.decodeFromString<WearLogFoodResponse>(payload) }
                    .getOrNull()?.let { PhoneBridgeClient.onLogResult(applicationContext, it) }
            }
            WearPaths.MSG_UNDO_RESULT -> {
                runCatching { WearJson.decodeFromString<WearUndoResponse>(payload) }
                    .getOrNull()?.let { PhoneBridgeClient.onUndoResult(applicationContext, it) }
            }
        }
    }
}
