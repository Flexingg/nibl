package com.bytelog.app.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Base64
import com.bytelog.app.ByteLogApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Portable full-data backup & restore for Salt so users can transfer all foods, diary entries,
 * water, weight, recipes, meal templates, prep batches, planned meals, fasting history, and
 * daily goals between the FOSS (`com.bytelog.app`) and Play (`com.cor925.salt`) builds.
 */
object SaltBackupManager {
    private const val FORMAT_VERSION = 1

    /** Every user-data table in ByteLogDatabase (excludes internal sync_outbox/sync_remote/sync_meta). */
    private val USER_TABLES = listOf(
        "foods",
        "meal_types",
        "food_entries",
        "water_log_entries",
        "weight_entries",
        "meal_templates",
        "recipe_details",
        "prep_batches",
        "batch_consumptions",
        "ingredient_aliases",
        "planned_entries",
        "food_prices",
        "shopping_checks",
        "fasts",
        "user_prefs",
    )

    data class BackupSummary(val totalRows: Int, val tables: Int)

    suspend fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext as ByteLogApplication
            val db = app.database.openHelper.readableDatabase
            val settings = app.settingsRepository

            val root = JSONObject()
            root.put("format", "salt_backup")
            root.put("version", FORMAT_VERSION)
            root.put("exportedAt", Instant.now().toString())
            root.put("appPackage", context.packageName)

            val tablesObj = JSONObject()
            var totalRows = 0
            var tableCount = 0

            val existingTables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) existingTables += c.getString(0)
            }

            for (table in USER_TABLES) {
                if (table !in existingTables) continue
                val rowsArr = JSONArray()
                db.query("SELECT * FROM `$table`").use { cursor ->
                    val cols = cursor.columnNames
                    while (cursor.moveToNext()) {
                        val row = JSONObject()
                        for (i in cols.indices) {
                            val col = cols[i]
                            when (cursor.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> row.put(col, JSONObject.NULL)
                                Cursor.FIELD_TYPE_INTEGER -> row.put(col, cursor.getLong(i))
                                Cursor.FIELD_TYPE_FLOAT -> row.put(col, cursor.getDouble(i))
                                Cursor.FIELD_TYPE_STRING -> row.put(col, cursor.getString(i))
                                Cursor.FIELD_TYPE_BLOB -> {
                                    val b64 = Base64.encodeToString(cursor.getBlob(i), Base64.NO_WRAP)
                                    row.put(col, JSONObject().put("__blob__", b64))
                                }
                            }
                        }
                        rowsArr.put(row)
                        totalRows++
                    }
                }
                tablesObj.put(table, rowsArr)
                tableCount++
            }
            root.put("tables", tablesObj)

            // Export key preferences so goals, containers, and layouts transfer too
            val prefsObj = JSONObject()
            prefsObj.put("targetCalories", settings.targetCalories.first().toDouble())
            prefsObj.put("targetProtein", settings.targetProtein.first().toDouble())
            prefsObj.put("targetCarbs", settings.targetCarbs.first().toDouble())
            prefsObj.put("targetFat", settings.targetFat.first().toDouble())
            prefsObj.put("targetWaterOz", settings.targetWaterOz.first().toDouble())
            prefsObj.put("defaultContainerOz", settings.defaultContainerOz.first().toDouble())
            prefsObj.put("defaultContainerName", settings.defaultContainerName.first())
            prefsObj.put("homeTiles", settings.homeTiles.first().encode())
            prefsObj.put("fabMenuLayout", settings.fabMenuLayout.first().encode())
            root.put("preferences", prefsObj)

            val out = context.contentResolver.openOutputStream(uri)
                ?: error("Could not open destination file for writing")
            out.bufferedWriter(Charsets.UTF_8).use { it.write(root.toString(2)) }
            BackupSummary(totalRows = totalRows, tables = tableCount)
        }
    }

    suspend fun importFromUri(context: Context, uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val app = context.applicationContext as ByteLogApplication
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Could not open backup file")
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(text)
            require(root.optString("format") == "salt_backup") {
                "This file does not look like a Salt backup (.json)"
            }

            val tablesObj = root.optJSONObject("tables") ?: error("Backup file has no tables section")
            val db = app.database.openHelper.writableDatabase

            val existingTables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) existingTables += c.getString(0)
            }

            var totalRows = 0
            var tableCount = 0

            db.beginTransaction()
            try {
                for (table in USER_TABLES) {
                    if (table !in existingTables) continue
                    val rows = tablesObj.optJSONArray(table) ?: continue
                    if (rows.length() == 0) continue

                    // Only insert columns that exist in the current schema for forward/backward compatibility
                    val validCols = mutableSetOf<String>()
                    db.query("PRAGMA table_info(`$table`)").use { c ->
                        val nameIdx = c.getColumnIndex("name")
                        while (c.moveToNext()) {
                            if (nameIdx >= 0) validCols += c.getString(nameIdx)
                        }
                    }

                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        val cv = ContentValues()
                        val keys = row.keys()
                        while (keys.hasNext()) {
                            val col = keys.next()
                            if (col !in validCols) continue
                            if (row.isNull(col)) {
                                cv.putNull(col)
                            } else {
                                val v = row.get(col)
                                when (v) {
                                    is JSONObject -> {
                                        val b64 = v.optString("__blob__", "")
                                        if (b64.isNotEmpty()) cv.put(col, Base64.decode(b64, Base64.NO_WRAP))
                                    }
                                    is Boolean -> cv.put(col, if (v) 1 else 0)
                                    is Int -> cv.put(col, v)
                                    is Long -> cv.put(col, v)
                                    is Double -> cv.put(col, v)
                                    else -> cv.put(col, v.toString())
                                }
                            }
                        }
                        if (cv.size() > 0) {
                            db.insert(table, SQLiteDatabase.CONFLICT_REPLACE, cv)
                            totalRows++
                        }
                    }
                    tableCount++
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

            // Refresh all live Room Flow observers immediately
            app.database.invalidationTracker.refreshVersionsAsync()

            // Restore key preferences
            root.optJSONObject("preferences")?.let { p ->
                val settings = app.settingsRepository
                if (p.has("targetCalories")) {
                    settings.saveMacroTargets(
                        calories = p.optDouble("targetCalories", 2200.0).toFloat(),
                        protein = p.optDouble("targetProtein", 160.0).toFloat(),
                        carbs = p.optDouble("targetCarbs", 220.0).toFloat(),
                        fat = p.optDouble("targetFat", 70.0).toFloat(),
                        waterGoalOz = p.optDouble("targetWaterOz", 64.0).toFloat(),
                    )
                }
                if (p.has("defaultContainerOz")) {
                    settings.saveDefaultContainer(
                        p.optDouble("defaultContainerOz", 20.0).toFloat(),
                        p.optString("defaultContainerName", "Bottle"),
                    )
                }
                p.optString("homeTiles", "").takeIf { it.isNotBlank() }?.let { raw ->
                    settings.saveHomeTiles(com.bytelog.app.data.repository.HomeTiles.parse(raw))
                }
                p.optString("fabMenuLayout", "").takeIf { it.isNotBlank() }?.let { raw ->
                    settings.saveFabMenuLayout(com.bytelog.app.data.repository.FabMenuLayout.parse(raw))
                }
            }

            BackupSummary(totalRows = totalRows, tables = tableCount)
        }
    }
}
