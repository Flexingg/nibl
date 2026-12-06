package com.bytelog.wear.shared

/**
 * Wearable Data Layer paths and capability names shared by the phone (:app) and watch (:wear).
 */
object WearPaths {
    const val CAPABILITY_PHONE = "nibl_phone_app"
    const val CAPABILITY_WEAR = "nibl_wear_app"

    /** DataItem path where the phone publishes today's nutrition snapshot for the watch app, tile, and complication. */
    const val DATA_TODAY = "/nibl/today"
    const val DATA_KEY_JSON = "json"
    const val DATA_KEY_UPDATED_AT = "updated_at"

    // The paths keep their original names so a watch and a phone on different app versions still understand each other.

    /** Watch -> Phone messages. */
    const val MSG_REQUEST_SYNC = "/nibl/request_sync"
    const val MSG_ASK_ASSISTANT = "/nibl/ask_sparky"
    const val MSG_ASSISTANT_APPROVAL = "/nibl/sparky_approval"
    const val MSG_SEARCH_FOOD = "/nibl/search_food"
    const val MSG_LOG_FOOD = "/nibl/log_food"
    const val MSG_UNDO_LOG = "/nibl/undo_log"
    const val MSG_ADD_WATER = "/nibl/add_water"

    /** Phone -> Watch reply messages. */
    const val MSG_ASSISTANT_REPLY = "/nibl/sparky_reply"
    const val MSG_ASSISTANT_PENDING_APPROVAL = "/nibl/sparky_pending_approval"
    const val MSG_SEARCH_RESULTS = "/nibl/search_results"
    const val MSG_LOG_RESULT = "/nibl/log_result"
    const val MSG_UNDO_RESULT = "/nibl/undo_result"
}
