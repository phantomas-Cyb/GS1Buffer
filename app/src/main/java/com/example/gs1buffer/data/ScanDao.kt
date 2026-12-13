package com.example.gs1buffer.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {
    @Query("SELECT * FROM scans ORDER BY timestampEpochMillis DESC")
    fun observeAll(): Flow<List<ScanEntity>>

    @Query("SELECT * FROM scans WHERE sessionId = :sessionId ORDER BY timestampEpochMillis DESC")
    suspend fun listBySession(sessionId: String): List<ScanEntity>

    @Query("SELECT * FROM scans ORDER BY timestampEpochMillis DESC")
    suspend fun listAll(): List<ScanEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM scans WHERE rawData = :rawData LIMIT 1)")
    suspend fun existsRaw(rawData: String): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(scan: ScanEntity)

    @Delete
    suspend fun delete(scan: ScanEntity)

    @Query("DELETE FROM scans")
    suspend fun clearAll()

    @Query("DELETE FROM scans WHERE id IN (:ids)")
    suspend fun deleteByIdsChunk(ids: List<Long>)

    /** Deletes exactly these rows; chunked to stay under SQLite's bound-parameter limit. */
    @Transaction
    suspend fun deleteByIds(ids: List<Long>) {
        ids.chunked(500).forEach { deleteByIdsChunk(it) }
    }

    @Query("UPDATE scans SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)
}
