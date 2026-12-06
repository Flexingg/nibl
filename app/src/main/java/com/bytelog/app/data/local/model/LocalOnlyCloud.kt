package com.bytelog.app.data.local.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A fast (Google Play build, where Room holds fasting instead of a Sparky server). Times are ISO-8601 instants, as
 * the Sparky API used them, so [com.bytelog.app.data.fasting.FastingLog] maps one to one.
 */
@Entity(tableName = "fasts", indices = [Index(value = ["startTime"])])
data class FastEntity(
    @PrimaryKey val id: String,
    val startTime: String,
    val endTime: String? = null,
    val targetEndTime: String? = null,
    val fastingType: String = "16-8",
    /** active, completed or cancelled. */
    val status: String = "active",
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * A group of user settings stored as JSON ("goals", "fasting", "caffeine", ...), so they are part of the cloud mirror
 * (the `users/{uid}/apps/salt` document) and kept per key, last write wins.
 */
@Entity(tableName = "user_prefs")
data class UserPref(
    @PrimaryKey val key: String,
    val json: String,
    val updatedAt: Long = System.currentTimeMillis(),
)
