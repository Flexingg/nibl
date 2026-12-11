package com.bytelog.app.cloud.sync

import androidx.room.Entity
import androidx.sqlite.db.SupportSQLiteDatabase

/** Local changes not yet in the cloud: one row per document, with the time of its latest local change. */
@Entity(tableName = "sync_outbox", primaryKeys = ["collection", "doc_id"])
data class SyncOutboxEntity(
    @androidx.room.ColumnInfo(name = "collection") val collection: String,
    @androidx.room.ColumnInfo(name = "doc_id") val docId: String,
    @androidx.room.ColumnInfo(name = "ts") val ts: Long,
)

/** The last version of each document seen in (or sent to) the cloud: its server `updated` time and tombstone flag. */
@Entity(tableName = "sync_remote", primaryKeys = ["collection", "doc_id"])
data class SyncRemoteEntity(
    @androidx.room.ColumnInfo(name = "collection") val collection: String,
    @androidx.room.ColumnInfo(name = "doc_id") val docId: String,
    @androidx.room.ColumnInfo(name = "updated") val updated: Long,
    @androidx.room.ColumnInfo(name = "deleted") val deleted: Int,
)

/** Sync bookkeeping (account, watermarks, the `applying` flag). */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @androidx.room.PrimaryKey @androidx.room.ColumnInfo(name = "key") val key: String,
    @androidx.room.ColumnInfo(name = "value") val value: String,
)

/**
 * One synced table: Room table [table] (primary key [key]) is the Firestore collection
 * `users/{uid}/apps/salt/{collection}`, one document per row, the document id being the row's key. Fields are the
 * table's columns by their Room names (camelCase, as the entities declare them), except [localOnly] columns, which
 * never leave the phone and take [appliedValues] when a document is written into Room.
 *
 * [deletedWhen]: an SQL condition (on the row) meaning "deleted, waiting to be removed" (a soft delete), which is sent
 * as a tombstone. [booleans]: INTEGER columns that hold a Boolean, sent as true/false.
 */
class SyncTable(
    val collection: String,
    val table: String,
    val key: String,
    val localOnly: Set<String> = emptySet(),
    val appliedValues: Map<String, Any> = emptyMap(),
    val deletedWhen: String? = null,
    val booleans: Set<String> = emptySet(),
    /** SQL expression of the row's best-known local change time (epoch ms), for the first merge. */
    val changedAt: String = "0",
)

/**
 * The Firestore mirror of Room (Google Play build): which tables are synced, the bookkeeping tables, and the SQLite
 * triggers that record every local change of a synced table in `sync_outbox`, as Word does (Room v6 there).
 *
 * Why triggers: the app's DAOs insert with REPLACE, delete by queries and mark rows all over the place. Triggers see
 * every change (and every deletion, which becomes a tombstone) without the repositories knowing sync exists. Changes
 * the sync engine applies from the cloud are not recorded: it sets `sync_meta('applying') = '1'` inside the same
 * transaction.
 *
 * The bookkeeping tables are in the schema of both flavors (one Room schema); the triggers are only installed in
 * the Google Play build ([ByteLogDatabase.getDatabase] with `syncTriggers`), so the open source build records nothing.
 */
object SyncSchema {
    const val APPLYING_KEY = "applying"

    private const val GUARD = "(SELECT value FROM sync_meta WHERE key = 'applying') IS NOT '1'"

    /** Epoch milliseconds from SQLite's clock. */
    private const val NOW_MS =
        "(CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'), 4, 3) AS INTEGER))"

    const val FOODS = "foods"
    const val ENTRIES = "entries"
    const val WATER = "water"
    const val WEIGHT = "weight"
    const val MEAL_TEMPLATES = "mealTemplates"
    const val RECIPES = "recipes"
    const val PREP_BATCHES = "prepBatches"
    const val BATCH_CONSUMPTIONS = "batchConsumptions"
    const val PLANNED_ENTRIES = "plannedEntries"
    const val FASTS = "fasts"

    /** Synced tables, in the order they are pulled (foods before the entries that use them). */
    val TABLES: List<SyncTable> = listOf(
        SyncTable(FOODS, "foods", "id", booleans = setOf("isFavorite"), changedAt = "lastUsedAt", localOnly = setOf("imagePath")),
        SyncTable(
            ENTRIES, "food_entries", "id",
            localOnly = setOf("syncStatus"), appliedValues = mapOf("syncStatus" to "synced"),
            deletedWhen = "syncStatus = 'pending_delete'", changedAt = "createdAt",
        ),
        SyncTable(
            WATER, "water_log_entries", "id",
            localOnly = setOf("syncStatus"), appliedValues = mapOf("syncStatus" to 0L), deletedWhen = "syncStatus = 2",
        ),
        SyncTable(WEIGHT, "weight_entries", "entryDate", localOnly = setOf("syncStatus"), appliedValues = mapOf("syncStatus" to 1L), changedAt = "updatedAt"),
        SyncTable(MEAL_TEMPLATES, "meal_templates", "id", localOnly = setOf("syncStatus"), appliedValues = mapOf("syncStatus" to 1L), booleans = setOf("isPublic")),
        SyncTable(RECIPES, "recipe_details", "templateId", changedAt = "updatedAt"),
        SyncTable(PREP_BATCHES, "prep_batches", "id", localOnly = setOf("sparkyFoodId"), changedAt = "cookedAt"),
        SyncTable(BATCH_CONSUMPTIONS, "batch_consumptions", "foodEntryId", changedAt = "loggedAt"),
        SyncTable(PLANNED_ENTRIES, "planned_entries", "id", changedAt = "createdAt"),
        SyncTable(FASTS, "fasts", "id", changedAt = "updatedAt"),
    )

    val COLLECTIONS: List<String> get() = TABLES.map { it.collection }

    fun table(collection: String): SyncTable? = TABLES.firstOrNull { it.collection == collection }

    /** The bookkeeping tables (migration 9 -> 10). */
    fun createTables(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_outbox` (`collection` TEXT NOT NULL, `doc_id` TEXT NOT NULL, " +
                "`ts` INTEGER NOT NULL, PRIMARY KEY(`collection`, `doc_id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_remote` (`collection` TEXT NOT NULL, `doc_id` TEXT NOT NULL, " +
                "`updated` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, PRIMARY KEY(`collection`, `doc_id`))",
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS `sync_meta` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
    }

    /** (Re)creates the change-recording triggers. Idempotent; cheap enough to run on every open. */
    fun createTriggers(db: SupportSQLiteDatabase, tables: List<SyncTable> = TABLES) {
        for (s in tables) {
            for (event in listOf("INSERT", "UPDATE", "DELETE")) {
                val row = if (event == "DELETE") "OLD" else "NEW"
                // Not INSERT OR REPLACE: inside a trigger the outer statement's conflict policy wins (a plain INSERT would abort).
                val id = "$row.`${s.key}`"
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS `sync_${s.table}_${event.lowercase()}` AFTER $event ON `${s.table}` " +
                        "WHEN $GUARD BEGIN " +
                        "UPDATE sync_outbox SET ts = $NOW_MS WHERE collection = '${s.collection}' AND doc_id = $id; " +
                        "INSERT INTO sync_outbox (collection, doc_id, ts) SELECT '${s.collection}', $id, $NOW_MS " +
                        "WHERE NOT EXISTS (SELECT 1 FROM sync_outbox WHERE collection = '${s.collection}' AND doc_id = $id); END",
                )
            }
        }
    }

    /** Removes the triggers (a build without cloud sync opening a database that had them). */
    fun dropTriggers(db: SupportSQLiteDatabase, tables: List<SyncTable> = TABLES) {
        for (s in tables) for (event in listOf("insert", "update", "delete")) db.execSQL("DROP TRIGGER IF EXISTS `sync_${s.table}_$event`")
    }
}
