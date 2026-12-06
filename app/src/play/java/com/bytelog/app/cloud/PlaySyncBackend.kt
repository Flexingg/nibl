package com.bytelog.app.cloud

import android.content.Context
import android.util.Log
import com.bytelog.app.cloud.sync.CloudSyncSession
import com.bytelog.app.cloud.sync.DocStore
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.cloud.sync.SyncEngine
import com.bytelog.app.cloud.sync.SyncScheduler
import com.bytelog.app.cloud.sync.SyncStatus
import com.bytelog.app.data.local.db.ByteLogDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Binds the Cor925 account to a [CloudSyncSession] (as Word's PlaySyncBackend): sign in -> full merge, listeners
 * while in the foreground, debounced pushes, background catch-up via WorkManager. Sign out -> stop and forget the
 * bookkeeping; the phone's data stays. Everything runs off the main thread.
 */
internal class PlaySyncBackend(
    private val context: Context,
    private val accounts: AccountManager,
    private val db: () -> ByteLogDatabase,
    private val settings: () -> SettingsSync?,
) : SyncBackend {
    override val isAvailable: Boolean get() = accounts.isAvailable
    private val _status = MutableStateFlow(SyncStatus())
    override val status: StateFlow<SyncStatus> = _status

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var session: CloudSyncSession? = null
    private var sessionUid: String? = null
    @Volatile private var foreground = false
    @Volatile private var started = false

    @Synchronized
    override fun start() {
        if (started || !isAvailable) return
        started = true
        accounts.start()
        scope.launch {
            accounts.account.distinctUntilChangedBy { it?.uid }.collect { account ->
                runCatching { onAccount(account?.uid) }.onFailure { Log.w(TAG, "sync session", it) }
            }
        }
    }

    override fun onForeground() {
        foreground = true
        scope.launch { lock.withLock { session?.let { it.startLive(); it.syncNow() } } }
    }

    override fun onBackground() {
        foreground = false
        scope.launch { lock.withLock { session?.stopLive() } }
    }

    private suspend fun onAccount(uid: String?) = lock.withLock {
        if (uid == sessionUid && session != null) return@withLock
        session?.stop()
        session = null
        val store = DocStore(db())
        if (uid == null) {
            // Null is also the state before Firebase reports a restored sign-in: only a sign-out seen in this process
            // forgets the bookkeeping. (Another account signing in later is caught by SyncEngine, which resets then.)
            if (sessionUid != null) store.resetBookkeeping() // sign-out: local data stays, the next sign-in merges again
            sessionUid = null
            SyncScheduler.cancelAll(context)
            _status.value = SyncStatus()
            return@withLock
        }
        sessionUid = uid
        PlayFirebase.init(context)
        val remote = FirestoreRemoteStore(PlayFirebase.firestore, uid)
        val s = CloudSyncSession(
            uid = uid, db = db(), engine = SyncEngine(store, remote), remote = remote, settings = settings(), scope = scope,
            onStatus = { _status.value = it },
            onOffline = { SyncScheduler.requestCatchUp(context) },
        )
        session = s
        s.refreshStatus()
        SyncScheduler.schedulePeriodic(context)
        s.syncNow()
        if (foreground) s.startLive()
    }

    override suspend fun syncNow() {
        val s = lock.withLock { session } ?: return
        s.syncNow()
    }

    private companion object {
        const val TAG = "SaltSync"
    }
}
