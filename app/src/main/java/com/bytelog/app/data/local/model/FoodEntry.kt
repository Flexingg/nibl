package com.bytelog.app.data.local.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "food_entries",
    indices = [
        Index(value = ["entryDate"]),
        Index(value = ["mealTypeId"]),
        Index(value = ["syncStatus"])
    ]
)
data class FoodEntry(
    @PrimaryKey
    val id: String,
    val foodId: String? = null,
    val foodName: String,
    val brandName: String? = null,
    val mealTypeId: String,
    val mealName: String,
    val quantity: Float,
    val unit: String = "g",
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val entryDate: String, // YYYY-MM-DD
    val entryTime: String? = null, // HH:mm:ss
    val syncStatus: String = SYNC_STATUS_PENDING_INSERT,
    val createdAt: Long = System.currentTimeMillis(),
    /** Where the entry came from when it wasn't logged by hand (e.g. "Health Connect"), and its id there. */
    val source: String? = null,
    val sourceId: String? = null,
    /** Caffeine in this entry (mg), kept with the entry. */
    val caffeineMg: Float? = null
) {
    companion object {
        const val SYNC_STATUS_SYNCED = "synced"
        const val SYNC_STATUS_PENDING_INSERT = "pending_insert"
        const val SYNC_STATUS_PENDING_UPDATE = "pending_update"
        const val SYNC_STATUS_PENDING_DELETE = "pending_delete"
        /** Accepted by the server older versions used; treated like [SYNC_STATUS_SYNCED]. */
        const val SYNC_STATUS_UPLOADED = "uploaded"
    }
}
