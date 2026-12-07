package com.bytelog.app.assistant.donkey

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.bytelog.app.ByteLogApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Cross-app Balaam's Donkey bridge provider for Salt, speaking the shared `com.cor925.donkey.bridge`
 * ContentProvider contract so Word, Coins, and Gauntlet can correlate nutrition & hydration summaries
 * on-device when the user opts in via Settings -> Balaam's Donkey.
 */
class SaltDonkeyBridgeProvider : ContentProvider() {

    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle()
        val ctx = context?.applicationContext ?: run {
            out.putString(EXTRA_ERROR, "Salt application context unavailable.")
            return out
        }
        val caller = callingPackage
        if (caller != null && caller !in ALLOWED_CALLERS) {
            out.putString(EXTRA_ERROR, "Unauthorized caller: $caller")
            return out
        }
        val sharingEnabled = DonkeyBridgePrefs.isSharingEnabled(ctx)
        val app = ctx as? ByteLogApplication ?: run {
            out.putString(EXTRA_ERROR, "Salt application not initialized.")
            return out
        }

        return when (method) {
            METHOD_CAPABILITIES -> {
                val payload = buildJsonObject {
                    put("appId", JsonPrimitive("salt"))
                    put("displayName", JsonPrimitive("Salt"))
                    put("enabled", JsonPrimitive(sharingEnabled))
                    put(
                        "tools",
                        if (!sharingEnabled) buildJsonArray {} else buildJsonArray {
                            add(
                                toolSpecJson(
                                    name = "daily_macros",
                                    description = "Get calories, protein, carbs, fat, and water logged in Salt for a date (YYYY-MM-DD, defaults to today).",
                                    paramName = "date",
                                    paramDesc = "Optional ISO date YYYY-MM-DD",
                                    keywords = listOf("food", "calories", "protein", "macros", "carbs", "fat", "nutrition", "salt", "diet"),
                                ),
                            )
                            add(
                                toolSpecJson(
                                    name = "recent_meals",
                                    description = "List recently logged meals and foods in Salt.",
                                    paramName = "limit",
                                    paramDesc = "Max items (default 10)",
                                    keywords = listOf("meal", "meals", "ate", "eat", "food", "breakfast", "lunch", "dinner", "salt"),
                                ),
                            )
                        },
                    )
                }
                out.putString(EXTRA_RESULT_JSON, payload.toString())
                out
            }

            METHOD_QUERY -> {
                if (!sharingEnabled) {
                    out.putString(EXTRA_ERROR, "Cross-app sharing is turned off in Salt's Balaam's Donkey settings.")
                    return out
                }
                val toolName = extras?.getString(EXTRA_TOOL_NAME).orEmpty()
                val argsRaw = extras?.getString(EXTRA_ARGS_JSON).orEmpty()
                val args = runCatching {
                    if (argsRaw.isBlank()) buildJsonObject {}
                    else json.parseToJsonElement(argsRaw) as? JsonObject ?: buildJsonObject {}
                }.getOrElse { buildJsonObject {} }

                val result = runCatching { runBlocking { executeTool(app, toolName, args) } }
                result.fold(
                    onSuccess = { out.putString(EXTRA_RESULT_JSON, it) },
                    onFailure = { out.putString(EXTRA_ERROR, it.message ?: "Salt query failed") },
                )
                out
            }

            else -> {
                out.putString(EXTRA_ERROR, "Unknown bridge method: $method")
                out
            }
        }
    }

    private suspend fun executeTool(app: ByteLogApplication, toolName: String, args: JsonObject): String {
        val db = app.database
        return when (toolName) {
            "daily_macros" -> {
                val date = args["date"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ?: LocalDate.now().toString()
                val entries = db.foodEntryDao().getEntriesForDateOnce(date)
                val waterMl = runCatching { db.waterLogDao().getTotalWaterForDate(date).first() }.getOrDefault(0f)
                buildJsonObject {
                    put("date", JsonPrimitive(date))
                    put("entries_count", JsonPrimitive(entries.size))
                    put("calories", JsonPrimitive(entries.sumOf { it.calories.toDouble() }.roundToInt()))
                    put("protein_g", JsonPrimitive(entries.sumOf { it.protein.toDouble() }.roundToInt()))
                    put("carbs_g", JsonPrimitive(entries.sumOf { it.carbs.toDouble() }.roundToInt()))
                    put("fat_g", JsonPrimitive(entries.sumOf { it.fat.toDouble() }.roundToInt()))
                    put("water_ml", JsonPrimitive(waterMl.roundToInt()))
                }.toString()
            }

            "recent_meals" -> {
                val limit = args["limit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.coerceIn(1, 20) ?: 10
                val recent = db.foodEntryDao().getRecentlyLoggedEntries(limit).first()
                if (recent.isEmpty()) "No recent meals logged in Salt."
                else recent.joinToString("\n") { e ->
                    "${e.entryDate} (${e.mealName}): ${e.foodName} — ${e.calories.roundToInt()} kcal, ${e.protein.roundToInt()}g protein"
                }
            }

            else -> error("Unknown Salt bridge tool: $toolName")
        }
    }

    private fun toolSpecJson(
        name: String,
        description: String,
        paramName: String,
        paramDesc: String,
        keywords: List<String>,
    ): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(name))
        put("description", JsonPrimitive(description))
        put("requiresConfirmation", JsonPrimitive(false))
        put("keywords", buildJsonArray { keywords.forEach { add(JsonPrimitive(it)) } })
        put(
            "schema",
            buildJsonObject {
                put("type", JsonPrimitive("object"))
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            paramName,
                            buildJsonObject {
                                put("type", JsonPrimitive("string"))
                                put("description", JsonPrimitive(paramDesc))
                            },
                        )
                    },
                )
            },
        )
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val METHOD_CAPABILITIES = "donkey_capabilities"
        const val METHOD_QUERY = "donkey_query"
        const val EXTRA_TOOL_NAME = "tool_name"
        const val EXTRA_ARGS_JSON = "args_json"
        const val EXTRA_RESULT_JSON = "result_json"
        const val EXTRA_ERROR = "error"

        private val ALLOWED_CALLERS = setOf(
            "app.word",
            "com.cor925.word",
            "com.cor925.salt",
            "com.bytelog.app",
            "com.cor925.centsible",
            "com.cor925.gauntlet",
        )
    }
}

object DonkeyBridgePrefs {
    private const val PREFS = "balaams_donkey_bridge"
    private const val KEY_SHARING = "bridge_sharing_enabled"

    fun isSharingEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SHARING, false)

    fun setSharingEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SHARING, enabled).apply()
    }
}
