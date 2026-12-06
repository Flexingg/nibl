package com.bytelog.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.bytelog.app.data.local.model.WeightEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface WeightDao {

    @Query("SELECT * FROM weight_entries WHERE entryDate = :date LIMIT 1")
    fun getWeightForDate(date: String): Flow<WeightEntry?>

    @Query("SELECT * FROM weight_entries WHERE entryDate <= :date ORDER BY entryDate DESC LIMIT 1")
    fun getLatestWeightOnOrBefore(date: String): Flow<WeightEntry?>

    @Query("SELECT * FROM weight_entries ORDER BY entryDate DESC LIMIT :limit")
    fun getRecentWeights(limit: Int = 30): Flow<List<WeightEntry>>

    @Query("SELECT * FROM weight_entries WHERE entryDate >= :startDate AND entryDate <= :endDate ORDER BY entryDate ASC")
    fun getWeightsInRange(startDate: String, endDate: String): Flow<List<WeightEntry>>

    @Query("SELECT * FROM weight_entries ORDER BY entryDate ASC")
    fun getAllWeights(): Flow<List<WeightEntry>>

    @Query("SELECT * FROM weight_entries ORDER BY entryDate ASC")
    suspend fun getAllWeightsList(): List<WeightEntry>

    /** Weigh-ins made on the phone that older versions left waiting for a server. */
    @Query("SELECT * FROM weight_entries WHERE syncStatus = 0")
    suspend fun getPendingWeights(): List<WeightEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(entry: WeightEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(entries: List<WeightEntry>)

    @Query("DELETE FROM weight_entries WHERE entryDate = :date")
    suspend fun deleteByDate(date: String)
}
