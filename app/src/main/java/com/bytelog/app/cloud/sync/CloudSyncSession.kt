package com.bytelog.app.cloud.sync

import androidx.room.InvalidationTracker
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * The settings document (`users/{uid}/apps/salt`): goals and preferences that are not rows of a synced table.
 * [reconcile] gets the document's raw fields (null when it does not exist yet), applies what the cloud has newer to
 * the phone and returns what should be merged into the document (null for nothing).
 */
interface SettingsSync {
    val localChanges: Flow<Unit>
    suspend fun reconcile(remote: Map<String, Any?>?): Map<String, Any?>?
}

/**
 * Everything that happens while one account is signed in (as in Word): sync now, debounced push of local changes,
 * snapshot listeners while the app is in the foreground. All work runs on [scope] (a background dispatcher).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class CloudSyncSession(
    private val uid: String,
    private val db: RoomDatabase,
    val engine: SyncEngine,
    private val remote: RemoteStore,
    private val settings: SettingsSync?,
    private val scope: CoroutineScope,
    private val onStatus: (SyncStatus) -> Unit,
    /** A sync could not finish (typically offline): ask for a retry once the network is back. */
    private val onOffline: () -> Unit,
    private val collections: List<String> = SyncSchema.COLLECTIONS,
    private val pushDebounceMs: Long = 3_000,
) {
    private val syncLock = Mutex()
    private var live: Job? = null
    private val listeners = ArrayList<AutoCloseable>()
    @Volatile private var lastRemoteSettings: Map<String, Any?>? = null
    @Volatile private var status = SyncStatus()

    private fun publish(update: (SyncStatus) -> SyncStatus) {
        status = update(status).copy(
            pending = runCatching { engine.pendingCount() }.getOrDefault(status.pending),
            lastSyncedAt = runCatching { engine.lastSyncedAt() }.getOrNull() ?: status.lastSyncedAt,
        )
        onStatus(status)
    }

    /** Publishes the stored state (last sync, pending) without syncing. */
    fun refreshStatus() = publish { it }

    /** Pull everything newer, push everything local, reconcile settings. */
    suspend fun syncNow() = syncLock.withLock {
        publish { it.copy(syncing = true, error = null) }
        try {
            withTimeout(SYNC_TIMEOUT_MS) {
                engine.sync(uid)
                reconcileSettings()
            }
            publish { it.copy(syncing = false, error = null) }
        } catch (t: Throwable) {
            publish { it.copy(syncing = false, error = t.message ?: t.javaClass.simpleName) }
            onOffline()
        }
    }

    private suspend fun reconcileSettings(fresh: Map<String, Any?>? = null) {
        val s = settings ?: return
        val raw = fresh ?: remote.readSettings()
        lastRemoteSettings = raw
        val push = s.reconcile(raw)
        if (push != null) remote.mergeSettings(push)
    }

    private suspend fun pushPending() = syncLock.withLock {
        if (engine.pendingCount() == 0) return@withLock
        publish { it.copy(syncing = true) }
        try {
            withTimeout(SYNC_TIMEOUT_MS) { engine.push() }
            publish { it.copy(syncing = false, error = null) }
        } catch (t: Throwable) {
            publish { it.copy(syncing = false, error = t.message ?: t.javaClass.simpleName) }
            onOffline()
        }
    }

    /** Starts debounced push and the snapshot listeners (call when the app comes to the foreground). */
    fun startLive() {
        if (live != null) return
        live = scope.launch {
            outboxChanges()
                .debounce(pushDebounceMs).onEach { pushPending() }.launchIn(this)
            settings?.localChanges?.debounce(pushDebounceMs)?.onEach {
                runCatching { syncLock.withLock { reconcileSettings(lastRemoteSettings ?: remote.readSettings()) } }
            }?.launchIn(this)
        }
        if (!engine.isInitialDone(uid)) return // the first full sync has not finished: listeners would only duplicate it
        for (c in collections) {
            listeners += remote.listen(
                c, engine.listenSince(c),
                onDocs = { docs -> if (docs.isNotEmpty()) scope.launch { runCatching { engine.onRemoteDocs(c, docs); publish { it } } } },
                onError = { },
            )
        }
        if (settings != null) {
            listeners += remote.listenSettings(
                onChange = { raw -> scope.launch { runCatching { syncLock.withLock { reconcileSettings(raw) } } } },
                onError = { },
            )
        }
    }

    /** Emits whenever `sync_outbox` changes (a local change was recorded). */
    private fun outboxChanges(): Flow<Unit> = callbackFlow {
        val observer = object : InvalidationTracker.Observer("sync_outbox") {
            override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
        }
        db.invalidationTracker.addObserver(observer)
        awaitClose { db.invalidationTracker.removeObserver(observer) }
    }

    fun stopLive() {
        live?.cancel(); live = null
        listeners.forEach { runCatching { it.close() } }
        listeners.clear()
    }

    fun stop() = stopLive()

    /** Sign-out: stop, forget the bookkeeping (local data stays). */
    fun reset() {
        stop()
        engine.reset()
    }

    companion object {
        const val SYNC_TIMEOUT_MS = 120_000L
    }
}
