package com.bytelog.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.bytelog.app.data.local.model.FoodEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodEntryDao {
    @Query("""SELECT entryDate, SUM(calories) AS calories, SUM(protein) AS protein,
                     SUM(carbs) AS carbs, SUM(fat) AS fat FROM food_entries
              WHERE syncStatus != 'pending_delete' GROUP BY entryDate""")
    fun dailyNutrition(): Flow<List<com.bytelog.app.data.analytics.LoggedDay>>


    @Query("SELECT * FROM food_entries WHERE entryDate = :date AND syncStatus != 'pending_delete' ORDER BY createdAt ASC")
    fun getEntriesForDate(date: String): Flow<List<FoodEntry>>

    @Query("SELECT * FROM food_entries WHERE entryDate = :date ORDER BY createdAt ASC")
    suspend fun getEntriesForDateOnce(date: String): List<FoodEntry>

    /** The most recent entry of each of these foods, for "log the amount I had last time". */
    @Query("""
        SELECT fe.* FROM food_entries fe
        INNER JOIN (
            SELECT foodId, MAX(createdAt) AS maxCreated FROM food_entries
            WHERE foodId IN (:foodIds) AND syncStatus != 'pending_delete'
            GROUP BY foodId
        ) latest ON fe.foodId = latest.foodId AND fe.createdAt = latest.maxCreated
    """)
    suspend fun getLatestEntriesForFoods(foodIds: List<String>): List<FoodEntry>

    /** The ids of entries that came from [source] (e.g. Health Connect), as that source knows them. */
    @Query("SELECT sourceId FROM food_entries WHERE source = :source AND sourceId IS NOT NULL")
    suspend fun sourceIds(source: String): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM food_entries LIMIT 1)")
    suspend fun hasAnyEntries(): Boolean

    @Query("SELECT * FROM food_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: String): FoodEntry?

    /** Changes made on the phone that older versions left waiting for a server (any date). */
    @Query("SELECT * FROM food_entries WHERE syncStatus IN ('pending_insert', 'pending_update', 'pending_delete') ORDER BY createdAt ASC")
    suspend fun getPendingSyncEntries(): List<FoodEntry>

    @Query("SELECT COUNT(*) FROM food_entries WHERE syncStatus IN ('pending_insert', 'pending_update', 'pending_delete')")
    suspend fun countPendingSync(): Int

    @Query("UPDATE food_entries SET foodId = :newId WHERE foodId = :oldId")
    suspend fun relinkFood(oldId: String, newId: String)

    @Query("SELECT * FROM food_entries WHERE foodId = :foodId AND syncStatus != 'pending_delete'")
    suspend fun getEntriesForFood(foodId: String): List<FoodEntry>

    /** The latest entry of a food (or, for an entry logged without one, the entry itself). */
    @Query("SELECT * FROM food_entries WHERE (foodId = :id OR id = :id) AND syncStatus != 'pending_delete' ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestEntryOf(id: String): FoodEntry?

    /** Entries logged under this name, whatever food they point at. */
    @Query("SELECT * FROM food_entries WHERE foodName = :name COLLATE NOCASE AND syncStatus != 'pending_delete'")
    suspend fun getEntriesNamed(name: String): List<FoodEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<FoodEntry>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: FoodEntry)

    @Update
    suspend fun updateEntry(entry: FoodEntry)

    @Query("DELETE FROM food_entries WHERE id = :id")
    suspend fun deleteEntryById(id: String)

    @Query("DELETE FROM food_entries WHERE id IN (:ids)")
    suspend fun deleteEntriesByIds(ids: List<String>)

    @Query("DELETE FROM food_entries WHERE entryDate = :date AND LOWER(TRIM(mealName)) = LOWER(TRIM(:mealName))")
    suspend fun deleteMealEntries(date: String, mealName: String)

    @Query("UPDATE food_entries SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: String)

    @Query("DELETE FROM food_entries WHERE entryDate = :date")
    suspend fun deleteEntriesForDate(date: String)

    @Query("DELETE FROM food_entries WHERE entryDate = :date AND syncStatus = 'synced'")
    suspend fun deleteSyncedEntriesForDate(date: String)

    @Query("DELETE FROM food_entries")
    suspend fun clearAllEntries()

    @Query("""
        SELECT fe.* FROM food_entries fe
        INNER JOIN (
            SELECT LOWER(foodName) as lowerName, MAX(createdAt) as maxCreated
            FROM food_entries
            WHERE syncStatus != 'pending_delete'
            GROUP BY LOWER(foodName)
        ) latest ON LOWER(fe.foodName) = latest.lowerName AND fe.createdAt = latest.maxCreated
        ORDER BY fe.createdAt DESC
        LIMIT :limit
    """)
    fun getRecentlyLoggedEntries(limit: Int = 30): Flow<List<FoodEntry>>

    /** Entries whose food or brand contains any of [a], [b], [c], newest first (search narrows them further). */
    @Query("""
        SELECT * FROM food_entries
        WHERE syncStatus != 'pending_delete'
          AND (foodName LIKE '%' || :a || '%' OR brandName LIKE '%' || :a || '%'
            OR foodName LIKE '%' || :b || '%' OR brandName LIKE '%' || :b || '%'
            OR foodName LIKE '%' || :c || '%' OR brandName LIKE '%' || :c || '%')
        ORDER BY createdAt DESC
        LIMIT :limit
    """)
    fun searchEntries(a: String, b: String, c: String, limit: Int = 3000): Flow<List<FoodEntry>>

    /**
     * Every entry on the days any of these foods (by id, or by lower-case name) was eaten: what else was eaten with
     * them. A day's worth of entries is small, so this stays quick even for a food eaten for years.
     */
    @Query("""
        SELECT * FROM food_entries
        WHERE syncStatus != 'pending_delete' AND entryDate IN (
            SELECT entryDate FROM food_entries
            WHERE syncStatus != 'pending_delete' AND (foodId IN (:foodIds) OR LOWER(TRIM(foodName)) IN (:names))
        )
    """)
    suspend fun entriesOnDaysWith(foodIds: List<String>, names: List<String>): List<FoodEntry>

    @Query("SELECT * FROM food_entries WHERE entryDate >= :startDate AND entryDate <= :endDate AND syncStatus != 'pending_delete' ORDER BY entryDate ASC, createdAt ASC")
    fun getEntriesInRange(startDate: String, endDate: String): Flow<List<FoodEntry>>

    @Query("SELECT * FROM food_entries WHERE syncStatus != 'pending_delete' ORDER BY entryDate ASC, createdAt ASC")
    fun getAllEntries(): Flow<List<FoodEntry>>
}
