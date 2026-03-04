package com.example.gs1buffer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedExportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SavedExportEntity)

    @Query("SELECT * FROM saved_exports ORDER BY createdAtEpochMillis DESC")
    fun observeAll(): Flow<List<SavedExportEntity>>

    @Query("DELETE FROM saved_exports WHERE id = :id")
    suspend fun deleteById(id: Long)
}