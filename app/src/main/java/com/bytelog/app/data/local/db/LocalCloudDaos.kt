package com.bytelog.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.bytelog.app.data.local.model.FastEntity
import com.bytelog.app.data.local.model.UserPref
import kotlinx.coroutines.flow.Flow

@Dao
interface FastDao {
    @Query("SELECT * FROM fasts WHERE status = 'active' ORDER BY startTime DESC LIMIT 1")
    suspend fun current(): FastEntity?

    @Query("SELECT * FROM fasts WHERE id = :id")
    suspend fun get(id: String): FastEntity?

    @Query("SELECT * FROM fasts ORDER BY startTime DESC LIMIT :limit")
    suspend fun history(limit: Int): List<FastEntity>

    @Query("SELECT * FROM fasts ORDER BY startTime DESC")
    suspend fun all(): List<FastEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(fast: FastEntity)

    @Query("DELETE FROM fasts WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface UserPrefDao {
    @Query("SELECT * FROM user_prefs WHERE `key` = :key")
    suspend fun get(key: String): UserPref?

    @Query("SELECT * FROM user_prefs WHERE `key` = :key")
    fun observe(key: String): Flow<UserPref?>

    @Query("SELECT * FROM user_prefs")
    suspend fun all(): List<UserPref>

    @Query("SELECT * FROM user_prefs")
    fun observeAll(): Flow<List<UserPref>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(pref: UserPref)
}
