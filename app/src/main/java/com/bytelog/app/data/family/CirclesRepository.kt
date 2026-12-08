package com.bytelog.app.data.family

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * A custom accountability Circle (e.g., "Family", "Gym Crew", "Cutting Squad") grouping Cor925 friends
 * so users can scroll across multiple circles and track daily accountability rings.
 */
@Serializable
data class AccountabilityCircle(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val emoji: String = "🔥",
    val memberUids: List<String> = emptyList(),
    val isBuiltInFamily: Boolean = false,
)

class CirclesRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context.getSharedPreferences("salt_circles", Context.MODE_PRIVATE)

    private val _circles = MutableStateFlow(load())
    val circles: StateFlow<List<AccountabilityCircle>> = _circles.asStateFlow()

    private fun load(): List<AccountabilityCircle> {
        val raw = prefs.getString("circles", null)
        val saved = raw?.let {
            runCatching { json.decodeFromString<List<AccountabilityCircle>>(it) }.getOrNull()
        }.orEmpty()
        if (saved.any { it.isBuiltInFamily }) return saved
        return listOf(AccountabilityCircle(id = FAMILY_CIRCLE_ID, name = "Family", emoji = "🏠", isBuiltInFamily = true)) + saved
    }

    private fun persist(list: List<AccountabilityCircle>) {
        _circles.value = list
        prefs.edit().putString("circles", json.encodeToString(list)).apply()
    }

    fun createCircle(name: String, emoji: String = "💪", memberUids: List<String> = emptyList()): AccountabilityCircle {
        val clean = name.trim().ifBlank { "Circle" }
        val created = AccountabilityCircle(name = clean, emoji = emoji.ifBlank { "🔥" }, memberUids = memberUids.distinct())
        persist(_circles.value + created)
        return created
    }

    fun toggleMember(circleId: String, uid: String) {
        persist(_circles.value.map { c ->
            if (c.id != circleId || c.isBuiltInFamily) c
            else {
                val next = if (uid in c.memberUids) c.memberUids - uid else c.memberUids + uid
                c.copy(memberUids = next)
            }
        })
    }

    fun deleteCircle(circleId: String) {
        persist(_circles.value.filterNot { it.id == circleId && !it.isBuiltInFamily })
    }

    companion object {
        const val FAMILY_CIRCLE_ID = "family-default"
    }
}
