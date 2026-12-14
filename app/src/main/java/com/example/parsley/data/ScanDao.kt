package com.example.parsley.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {
    @Transaction
    @Query("SELECT * FROM scans ORDER BY timestampEpochMillis DESC")
    fun observeAll(): Flow<List<ScanWithFields>>

    @Transaction
    @Query("SELECT * FROM scans WHERE sessionId = :sessionId ORDER BY timestampEpochMillis DESC")
    suspend fun listBySession(sessionId: String): List<ScanWithFields>

    @Transaction
    @Query("SELECT * FROM scans ORDER BY timestampEpochMillis DESC")
    suspend fun listAll(): List<ScanWithFields>

    @Query("SELECT EXISTS(SELECT 1 FROM scans WHERE dedupeKey = :dedupeKey LIMIT 1)")
    suspend fun existsDedupeKey(dedupeKey: String): Boolean

    /** The most recent scan of a session (HIBC pairing looks at the scan right before a new one). */
    @Transaction
    @Query("SELECT * FROM scans WHERE sessionId = :sessionId ORDER BY timestampEpochMillis DESC, id DESC LIMIT 1")
    suspend fun latestInSession(sessionId: String): ScanWithFields?

    /** True if some scan (an HIBC secondary) is already linked to scan [id]. */
    @Query("SELECT EXISTS(SELECT 1 FROM scans WHERE linkedScanId = :id LIMIT 1)")
    suspend fun isLinkTarget(id: Long): Boolean

    /** Links an HIBC secondary to its primary; the note moves to the primary, which is shown. */
    @Query("UPDATE scans SET linkedScanId = :primaryId, dedupeKey = :dedupeKey, note = '' WHERE id = :secondaryId")
    suspend fun linkSecondary(secondaryId: Long, primaryId: Long, dedupeKey: String)

    /** Inserts a primary scanned after its secondary and links the secondary to it, atomically. */
    @Transaction
    suspend fun insertPrimaryAndLink(
        primary: ScanEntity,
        fields: List<ScanFieldEntity>,
        secondaryId: Long,
        pairDedupeKey: String,
    ): Long {
        val id = insert(primary, fields)
        linkSecondary(secondaryId, id, pairDedupeKey)
        return id
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertScan(scan: ScanEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFields(fields: List<ScanFieldEntity>)

    /** Inserts the scan and its fields atomically; returns the new scan id. */
    @Transaction
    suspend fun insert(scan: ScanEntity, fields: List<ScanFieldEntity>): Long {
        val id = insertScan(scan)
        insertFields(fields.map { it.copy(scanId = id) })
        return id
    }

    // Fields are deleted explicitly as well as by the foreign key's ON DELETE CASCADE, so a
    // missing PRAGMA foreign_keys can never leave orphaned field rows behind.

    @Query("DELETE FROM scan_fields WHERE scanId IN (:ids)")
    suspend fun deleteFieldsChunk(ids: List<Long>)

    @Query("DELETE FROM scans WHERE id IN (:ids)")
    suspend fun deleteScansChunk(ids: List<Long>)

    /** Deletes exactly these scans; chunked to stay under SQLite's bound-parameter limit. */
    @Transaction
    suspend fun deleteByIds(ids: List<Long>) {
        ids.chunked(500).forEach {
            deleteFieldsChunk(it)
            deleteScansChunk(it)
        }
    }

    @Query("DELETE FROM scan_fields")
    suspend fun clearFields()

    @Query("DELETE FROM scans")
    suspend fun clearScans()

    @Transaction
    suspend fun clearAll() {
        clearFields()
        clearScans()
    }

    @Query("UPDATE scans SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)
}
