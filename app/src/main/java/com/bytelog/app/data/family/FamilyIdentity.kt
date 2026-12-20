package com.bytelog.app.data.family

import android.content.SharedPreferences
import com.bytelog.app.data.remote.FamilyMember

data class FamilyBadge(val avatar: String = "", val color: Int = 0) {
    companion object {
        val avatars = listOf("", "🌻", "🐻", "🦊", "🐼", "🐝", "🐢", "🌙", "🍓", "🌵", "🦋", "🚀")
        val colors = listOf(0xFF33675B, 0xFF295BA0, 0xFF7948A1, 0xFF9C375F, 0xFF964517, 0xFF556817)
        fun from(avatar: String?, color: Long?) = FamilyBadge(
            avatar?.takeIf { it in avatars }.orEmpty(), color?.takeIf { it in 0L..colors.lastIndex.toLong() }?.toInt() ?: 0
        )
    }
}

/** Only the viewer knows how they're related. Never write this to the other person's profile. */
class Relations(private val prefs: SharedPreferences, private val account: () -> String?) {
    private fun key(uid: String) = account()?.let { "${it.length}:$it:$uid" }
    fun get(uid: String) = key(uid)?.let { prefs.getString(it, "") }.orEmpty()
    fun set(uid: String, value: String) {
        val key = key(uid) ?: return
        val label = value.trim().replace(Regex("\\s+"), " ").replace(Regex("^my ", RegexOption.IGNORE_CASE), "").take(32)
        prefs.edit().apply { if (label.isBlank()) remove(key) else putString(key, label) }.apply()
    }
}

fun resolveMember(all: List<FamilyMember>, request: String): FamilyMember {
    val raw = request.trim()
    require(raw.isNotEmpty()) { "Specify who to log for." }
    if (!raw.startsWith("my ", true)) all.singleOrNull { it.userId == raw }?.let { return it }
    val key = raw.lowercase().removePrefix("my ").trim()
    require(key.isNotEmpty()) { "Specify who to log for." }
    val hits = all.filter { it.relation.equals(key, true) ||
        (!raw.startsWith("my ", true) && (it.displayName.equals(key, true) || it.email.equals(key, true))) }
        .ifEmpty { if (raw.startsWith("my ", true)) emptyList() else all.filter { m ->
            m.displayName.split(' ').any { it.equals(key, true) }
        } }
    return hits.singleOrNull() ?: error(if (hits.isEmpty()) "No family match for $raw. Check the relationship in Family."
        else "Several people match $raw. Ask which person: " + hits.joinToString { it.displayName })
}
