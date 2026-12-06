package com.bytelog.app.cloud.sync

/** An in-memory `users/{uid}/apps/salt`: documents with a server clock, like Firestore's serverTimestamp(). */
class FakeRemoteStore(var serverTime: () -> Long = System::currentTimeMillis) : RemoteStore {
    data class Doc(val fields: Map<String, Any?>, val created: Long?, val updated: Long, val deleted: Boolean)

    val docs = HashMap<String, MutableMap<String, Doc>>()
    var settings: MutableMap<String, Any?>? = null
    var writes = 0
    var offline = false

    fun doc(collection: String, id: String): Doc? = docs[collection]?.get(id)

    /** Another device's write, at server time [at]. */
    fun put(collection: String, id: String, fields: Map<String, Any?>, at: Long, deleted: Boolean = false) {
        docs.getOrPut(collection) { HashMap() }[id] = Doc(fields, at, at, deleted)
    }

    override suspend fun fetchChanged(collection: String, sinceMs: Long): List<RemoteDoc> {
        if (offline) error("offline")
        return docs[collection].orEmpty().filter { it.value.updated > sinceMs }.entries.sortedBy { it.value.updated }
            .map { (id, d) -> RemoteDoc(id, d.fields, d.created, d.updated, d.deleted) }
    }

    override suspend fun write(writes: List<RemoteWrite>) {
        if (offline) error("offline")
        this.writes += writes.size
        for (w in writes) {
            val c = docs.getOrPut(w.collection) { HashMap() }
            val old = c[w.id]
            val fields = HashMap(old?.fields.orEmpty())
            for ((k, v) in w.fields) if (v == null) fields.remove(k) else fields[k] = v
            c[w.id] = Doc(fields, old?.created ?: w.created, serverTime(), w.deleted)
        }
    }

    override fun listen(collection: String, sinceMs: Long, onDocs: (List<RemoteDoc>) -> Unit, onError: (Throwable) -> Unit) =
        AutoCloseable { }

    override suspend fun readSettings(): Map<String, Any?>? = settings
    override fun listenSettings(onChange: (Map<String, Any?>) -> Unit, onError: (Throwable) -> Unit) = AutoCloseable { }
    override suspend fun mergeSettings(fields: Map<String, Any?>) {
        val s = settings ?: HashMap<String, Any?>().also { settings = it }
        s.putAll(fields)
    }
}
