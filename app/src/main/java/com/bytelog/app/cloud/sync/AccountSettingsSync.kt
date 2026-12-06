package com.bytelog.app.cloud.sync

import com.bytelog.app.data.local.db.UserPrefDao
import com.bytelog.app.data.local.model.UserPref
import com.bytelog.app.data.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * The account's settings document `users/{uid}/apps/salt`, field `settings`: one map per group,
 * `{ values: {...}, updatedAt: <epoch ms> }`. Groups: "goals" (goals and units, from [SettingsRepository]) and the
 * [UserPref] groups ("fasting", "caffeine", ...). Last write wins per group: a group changed on the phone since the
 * last sync carries the time it was noticed; the newer side is kept, the other updated.
 */
class AccountSettingsSync(
    private val settings: SettingsRepository,
    private val prefs: UserPrefDao,
    private val store: DocStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : SettingsSync {

    override val localChanges: Flow<Unit> = merge(
        settings.syncedSettings.distinctUntilChanged().drop(1).map { },
        prefs.observeAll().distinctUntilChanged().drop(1).map { },
    )

    private suspend fun localGroups(): Map<String, Map<String, Any?>> {
        val out = LinkedHashMap<String, Map<String, Any?>>()
        out[GOALS] = settings.syncedSettings.first()
        for (p in prefs.all()) out[p.key] = runCatching { fromJson(Json.parseToJsonElement(p.json)) as? Map<String, Any?> }.getOrNull() ?: continue
        return out
    }

    private suspend fun applyLocal(group: String, values: Map<String, Any?>) {
        if (group == GOALS) settings.applySyncedSettings(values)
        else prefs.put(UserPref(group, toJson(values).toString(), clock()))
    }

    override suspend fun reconcile(remote: Map<String, Any?>?): Map<String, Any?>? {
        @Suppress("UNCHECKED_CAST")
        val remoteGroups = (remote?.get(FIELD) as? Map<String, Any?>).orEmpty()
        val local = localGroups()
        val push = LinkedHashMap<String, Any?>()
        for (group in (local.keys + remoteGroups.keys)) {
            val mine = local[group]
            @Suppress("UNCHECKED_CAST")
            val theirs = remoteGroups[group] as? Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val theirValues = theirs?.get("values") as? Map<String, Any?>
            val theirAt = (theirs?.get("updatedAt") as? Number)?.toLong() ?: 0L

            val lastJson = store.meta(metaJson(group))
            val mineJson = mine?.let { canonical(it) }
            val mineAt = when {
                mineJson == null -> 0L
                mineJson != lastJson -> clock() // changed here since the last sync
                else -> store.metaLong(metaAt(group)) ?: 0L
            }
            when {
                theirValues != null && (mine == null || theirAt > mineAt) -> {
                    if (mine == null || canonical(theirValues) != mineJson) applyLocal(group, theirValues)
                    remember(group, canonical(theirValues), theirAt)
                }
                mine != null && (theirValues == null || canonical(theirValues) != mineJson) -> {
                    push[group] = mapOf("values" to mine, "updatedAt" to mineAt)
                    remember(group, mineJson!!, mineAt)
                }
                mineJson != null -> remember(group, mineJson, maxOf(mineAt, theirAt))
            }
        }
        return if (push.isEmpty()) null else mapOf(FIELD to push)
    }

    private fun remember(group: String, json: String, at: Long) {
        store.setMeta(metaJson(group), json)
        store.setMeta(metaAt(group), at.toString())
    }

    companion object {
        const val FIELD = "settings"
        const val GOALS = "goals"
        private fun metaJson(g: String) = "settings:$g"
        private fun metaAt(g: String) = "settingsAt:$g"

        /** A stable text form for comparing values (sorted keys, numbers normalized). */
        fun canonical(values: Map<String, Any?>): String = toJson(normalize(values)).toString()

        fun toJson(v: Any?): JsonElement = when (v) {
            null -> JsonNull
            is Map<*, *> -> JsonObject(v.entries.filter { it.value != null }.sortedBy { it.key.toString() }.associate { (k, x) -> k.toString() to toJson(x) })
            is List<*> -> JsonArray(v.map { toJson(it) })
            is Boolean -> JsonPrimitive(v)
            is Number -> JsonPrimitive(v)
            else -> JsonPrimitive(v.toString())
        }

        fun fromJson(e: JsonElement): Any? = when (e) {
            is JsonNull -> null
            is JsonObject -> e.mapValues { fromJson(it.value) }
            is JsonArray -> e.map { fromJson(it) }
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> e.booleanOrNull
                e.longOrNull != null -> e.longOrNull
                else -> e.doubleOrNull
            }
        }
    }
}
