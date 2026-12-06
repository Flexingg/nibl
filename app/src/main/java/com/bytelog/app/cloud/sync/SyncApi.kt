package com.bytelog.app.cloud.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SyncStatus(
    val syncing: Boolean = false,
    /** Epoch ms of the last completed sync, or null. */
    val lastSyncedAt: Long? = null,
    /** A short message about the last failure, or null. */
    val error: String? = null,
    /** Local changes still waiting to be uploaded. */
    val pending: Int = 0,
)

/**
 * Keeps Room and the cloud in step (Google Play build: Firestore under the Cor925 account). The Sparky build binds
 * [NoopSyncBackend]: its data lives on the Sparky server.
 */
interface SyncBackend {
    val isAvailable: Boolean
    val status: StateFlow<SyncStatus>

    /** Called once from Application.onCreate. Must be cheap and never block the main thread. */
    fun start()

    /** Pull remote changes and push local ones now. Does nothing when signed out. */
    suspend fun syncNow()

    /** The app came to the foreground / went to the background: live listeners run only while it is visible. */
    fun onForeground() = Unit
    fun onBackground() = Unit
}

object NoopSyncBackend : SyncBackend {
    override val isAvailable = false
    override val status: StateFlow<SyncStatus> = MutableStateFlow(SyncStatus())
    override fun start() = Unit
    override suspend fun syncNow() = Unit
}

// ----- the remote side, implemented over Firestore in the play flavor ---------------------------------------------

/**
 * A Firestore document as the engine sees it. [fields] are the data fields only (`created`, `updated` and `deleted`
 * are separate, timestamps already converted). Numbers are Long or Double, lists are List, maps are Map.
 */
data class RemoteDoc(
    val id: String,
    val fields: Map<String, Any?>,
    val created: Long?,
    val updated: Long,
    val deleted: Boolean,
)

/**
 * One document write. The store merges [fields] into the document (`set` with `mergeFields`), sets
 * `updated = serverTimestamp()` and `deleted`, and `created` when [created] is non-null. A null value in [fields]
 * deletes that field.
 */
data class RemoteWrite(
    val collection: String,
    val id: String,
    val fields: Map<String, Any?>,
    val deleted: Boolean,
    val created: Long?,
)

/** `users/{uid}/apps/salt` and its collections, as the engine needs them. */
interface RemoteStore {
    /** Documents of [collection] with `updated > sinceMs`, oldest first (single-field order, no composite index). */
    suspend fun fetchChanged(collection: String, sinceMs: Long): List<RemoteDoc>

    /** Commits the writes (batched). Throws if any fails. */
    suspend fun write(writes: List<RemoteWrite>)

    /** Live changes of documents with `updated > sinceMs`; the callback gets each new or changed batch. */
    fun listen(collection: String, sinceMs: Long, onDocs: (List<RemoteDoc>) -> Unit, onError: (Throwable) -> Unit): AutoCloseable

    /** The `users/{uid}/apps/salt` document's raw fields, or null if it does not exist yet. */
    suspend fun readSettings(): Map<String, Any?>?
    fun listenSettings(onChange: (Map<String, Any?>) -> Unit, onError: (Throwable) -> Unit): AutoCloseable

    /** Deep merge of [fields] into the settings document (nested maps merge, other fields are never touched). */
    suspend fun mergeSettings(fields: Map<String, Any?>)
}

/** Tolerant readers for Firestore field values (numbers arrive as Long or Double, anything can be missing). */
internal fun Map<String, Any?>.str(key: String): String? = this[key] as? String
internal fun Map<String, Any?>.long(key: String): Long? = (this[key] as? Number)?.let { n ->
    val d = n.toDouble()
    if (d.isFinite()) n.toLong() else null
}
internal fun Map<String, Any?>.double(key: String): Double? = (this[key] as? Number)?.toDouble()?.takeIf { it.isFinite() }
internal fun Map<String, Any?>.int(key: String): Int? = long(key)?.toInt()
internal fun Map<String, Any?>.bool(key: String): Boolean? = this[key] as? Boolean

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>.map(key: String): Map<String, Any?>? = this[key] as? Map<String, Any?>

internal fun Map<String, Any?>.list(key: String): List<Any?>? = this[key] as? List<Any?>

/** Canonical form for comparing documents: numbers as Long when whole, null entries dropped, recursively. */
internal fun normalize(v: Any?): Any? = when (v) {
    is Map<*, *> -> v.entries.filter { it.value != null }.associate { (k, x) -> k.toString() to normalize(x) }
    is List<*> -> v.map { normalize(it) }
    is Int -> v.toLong()
    is Short -> v.toLong()
    is Double -> if (v == Math.rint(v) && !v.isInfinite() && Math.abs(v) < 9.0e15) v.toLong() else v
    is Float -> normalize(v.toDouble())
    else -> v
}

internal fun sameFields(a: Map<String, Any?>, b: Map<String, Any?>): Boolean = normalize(a) == normalize(b)
