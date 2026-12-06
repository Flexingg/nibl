package com.bytelog.app.cloud.sync

import android.database.Cursor
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** A local document in its Firestore shape. A null field value means "absent" (deleted on write). */
data class BuiltDoc(val fields: Map<String, Any?>, val created: Long?, val deleted: Boolean)

/**
 * The mapping between the Room tables of [SyncSchema.TABLES] and Firestore documents
 * (`users/{uid}/apps/salt/{collection}/{docId}`): one row is one document, its columns (by their Room names) its
 * fields, minus the local-only ones. See [build] (Room -> document) and [apply] (document -> Room).
 *
 * All methods are blocking: call from a background thread. Calls that write expect the caller to hold a transaction
 * with the `applying` flag set (see [SyncEngine] and [applying]).
 */
class DocStore(private val db: RoomDatabase, private val tables: List<SyncTable> = SyncSchema.TABLES) {
    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    val collections: List<String> get() = tables.map { it.collection }

    private fun t(collection: String): SyncTable = tables.first { it.collection == collection }

    private fun query(query: String, vararg args: Any?): List<Map<String, Any?>> =
        sql.query(query, arrayOf(*args)).use { it.toRows() }

    private fun Cursor.toRows(): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        while (moveToNext()) {
            val m = LinkedHashMap<String, Any?>()
            for (i in 0 until columnCount) {
                m[getColumnName(i)] = when (getType(i)) {
                    Cursor.FIELD_TYPE_NULL -> null
                    Cursor.FIELD_TYPE_INTEGER -> getLong(i)
                    Cursor.FIELD_TYPE_FLOAT -> getDouble(i)
                    else -> getString(i)
                }
            }
            out += m
        }
        return out
    }

    private fun exec(statement: String, vararg args: Any?) = sql.execSQL(statement, arrayOf(*args))

    private fun one(query: String, vararg args: Any?) = query(query, *args).firstOrNull()

    /** A column as SQLite declares it. */
    private data class Column(val name: String, val affinity: String, val notNull: Boolean)

    private val columnCache = HashMap<String, List<Column>>()

    private fun columns(table: String): List<Column> = synchronized(columnCache) {
        columnCache.getOrPut(table) {
            query("PRAGMA table_info(`$table`)").map {
                Column(it["name"] as String, (it["type"] as? String).orEmpty().uppercase(), (it["notnull"] as? Long ?: 0L) != 0L)
            }
        }
    }

    // ----- ids -------------------------------------------------------------------------------------------------

    /** Every local document id of [collection] with its best-known local change time (for seeding the outbox). */
    fun localIds(collection: String): List<Pair<String, Long>> {
        val s = t(collection)
        return query("SELECT `${s.key}` AS id, ${s.changedAt} AS t FROM `${s.table}`")
            .mapNotNull { r -> (r["id"]?.toString() ?: return@mapNotNull null) to ((r["t"] as? Long) ?: 0L) }
    }

    // ----- Room -> document ------------------------------------------------------------------------------------

    /** The document for local row [id], or null when there is none (it was deleted). */
    fun build(collection: String, id: String): BuiltDoc? {
        val s = t(collection)
        val row = one("SELECT * FROM `${s.table}` WHERE `${s.key}` = ?", id) ?: return null
        val deleted = s.deletedWhen?.let { cond ->
            (one("SELECT ($cond) AS d FROM `${s.table}` WHERE `${s.key}` = ?", id)?.get("d") as? Long ?: 0L) != 0L
        } ?: false
        val fields = LinkedHashMap<String, Any?>()
        for ((name, value) in row) {
            if (name == s.key || name in s.localOnly) continue
            fields[name] = if (name in s.booleans) (value as? Long)?.let { it != 0L } else value
        }
        return BuiltDoc(fields, null, deleted)
    }

    // ----- document -> Room ------------------------------------------------------------------------------------

    /** Removes the local row of document [id]. */
    fun deleteLocal(collection: String, id: String) {
        val s = t(collection)
        exec("DELETE FROM `${s.table}` WHERE `${s.key}` = ?", id)
    }

    /**
     * Writes a live document into Room: its fields over the row's columns. A field the document doesn't have is
     * cleared (null) where the column allows it, else keeps the phone's value (or a zero). Local-only columns take
     * the table's applied values (e.g. a diary entry from the cloud is "synced"). Returns true when stored.
     */
    fun apply(collection: String, id: String, f: Map<String, Any?>, created: Long?, updated: Long): Boolean {
        val s = t(collection)
        val cols = columns(s.table)
        if (cols.isEmpty()) return false
        val existing = one("SELECT * FROM `${s.table}` WHERE `${s.key}` = ?", id)
        val names = ArrayList<String>()
        val values = ArrayList<Any?>()
        for (c in cols) {
            val v: Any? = when {
                c.name == s.key -> id
                c.name in s.localOnly -> s.appliedValues[c.name] ?: existing?.get(c.name)
                f.containsKey(c.name) && f[c.name] != null -> convert(f[c.name], c.affinity)
                c.notNull -> existing?.get(c.name)
                else -> null
            } ?: if (c.notNull) zero(c.affinity) else null
            names += c.name
            values += v
        }
        exec(
            "INSERT OR REPLACE INTO `${s.table}` (${names.joinToString { "`$it`" }}) VALUES (${names.joinToString { "?" }})",
            *values.toTypedArray(),
        )
        return true
    }

    private fun convert(v: Any?, affinity: String): Any? = when {
        v == null -> null
        affinity.contains("INT") -> when (v) {
            is Boolean -> if (v) 1L else 0L
            is Number -> v.toLong()
            is String -> v.toLongOrNull()
            else -> null
        }
        affinity.contains("REAL") || affinity.contains("FLOA") || affinity.contains("DOUB") -> when (v) {
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull()
            else -> null
        }
        else -> when (v) {
            is String -> v
            is Map<*, *>, is List<*> -> null // not a column shape this app writes
            else -> v.toString()
        }
    }

    private fun zero(affinity: String): Any = when {
        affinity.contains("INT") -> 0L
        affinity.contains("REAL") || affinity.contains("FLOA") || affinity.contains("DOUB") -> 0.0
        else -> ""
    }

    // ----- bookkeeping ------------------------------------------------------------------------------------------

    data class OutboxEntry(val collection: String, val docId: String, val ts: Long)
    data class RemoteState(val updated: Long, val deleted: Boolean)

    fun outbox(): List<OutboxEntry> =
        query("SELECT collection, doc_id, ts FROM sync_outbox ORDER BY ts").map { OutboxEntry(it["collection"] as String, it["doc_id"] as String, it["ts"] as Long) }

    fun outboxCount(): Int = (one("SELECT COUNT(*) AS n FROM sync_outbox")?.get("n") as? Long)?.toInt() ?: 0

    fun outboxEntry(collection: String, id: String): OutboxEntry? =
        one("SELECT ts FROM sync_outbox WHERE collection = ? AND doc_id = ?", collection, id)?.let { OutboxEntry(collection, id, it["ts"] as Long) }

    /** Marks a document as changed locally at [ts] without overwriting an existing, newer mark. */
    fun markDirty(collection: String, id: String, ts: Long) {
        exec("INSERT OR IGNORE INTO sync_outbox (collection, doc_id, ts) VALUES (?,?,?)", collection, id, ts)
    }

    /** Clears the mark, but only if the row has not changed again since [ts] (a change during a push stays dirty). */
    fun clearDirty(collection: String, id: String, ts: Long) {
        exec("DELETE FROM sync_outbox WHERE collection = ? AND doc_id = ? AND ts = ?", collection, id, ts)
    }

    fun remoteState(collection: String, id: String): RemoteState? =
        one("SELECT updated, deleted FROM sync_remote WHERE collection = ? AND doc_id = ?", collection, id)
            ?.let { RemoteState(it["updated"] as Long, (it["deleted"] as Long) != 0L) }

    fun putRemoteState(collection: String, id: String, updated: Long, deleted: Boolean) {
        exec("INSERT OR REPLACE INTO sync_remote (collection, doc_id, updated, deleted) VALUES (?,?,?,?)", collection, id, updated, if (deleted) 1 else 0)
    }

    fun meta(key: String): String? = one("SELECT value FROM sync_meta WHERE key = ?", key)?.get("value") as? String
    fun setMeta(key: String, value: String) = exec("INSERT OR REPLACE INTO sync_meta (key, value) VALUES (?,?)", key, value)
    fun metaLong(key: String): Long? = meta(key)?.toLongOrNull()

    /** Forgets everything sync knows (sign-out): the next sign-in does a full merge. Local data is untouched. */
    fun resetBookkeeping() {
        transaction {
            exec("DELETE FROM sync_outbox"); exec("DELETE FROM sync_remote"); exec("DELETE FROM sync_meta")
        }
    }

    /** Runs [block] in one transaction. */
    fun <T> transaction(block: () -> T): T {
        sql.beginTransaction()
        try {
            val r = block()
            sql.setTransactionSuccessful()
            return r
        } finally {
            sql.endTransaction()
            db.invalidationTracker.refreshVersionsAsync()
        }
    }

    /**
     * Like [transaction], with the `applying` flag set so the change-recording triggers stay quiet: what comes from
     * the cloud must not be pushed back. The flag lives and dies inside the transaction.
     */
    fun <T> applying(block: () -> T): T = transaction {
        exec("INSERT OR REPLACE INTO sync_meta (key, value) VALUES ('${SyncSchema.APPLYING_KEY}', '1')")
        val r = block()
        exec("DELETE FROM sync_meta WHERE key = '${SyncSchema.APPLYING_KEY}'")
        r
    }
}
