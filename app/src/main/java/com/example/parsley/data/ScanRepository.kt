package com.example.parsley.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ScanRepository(private val dao: ScanDao) {
    fun observeAll(): Flow<List<ScanRecord>> = dao.observeAll().map { list -> list.map { it.toRecord() } }

    suspend fun insert(scan: ScanEntity, fields: List<ScanFieldEntity>): Long = dao.insert(scan, fields)
    suspend fun delete(id: Long) = dao.deleteByIds(listOf(id))
    suspend fun clearAll() = dao.clearAll()
    suspend fun deleteByIds(ids: List<Long>) = dao.deleteByIds(ids)

    suspend fun existsDedupeKey(key: String) = dao.existsDedupeKey(key)

    suspend fun latestInSession(sessionId: String): ScanRecord? = dao.latestInSession(sessionId)?.toRecord()
    suspend fun isLinkTarget(id: Long): Boolean = dao.isLinkTarget(id)
    suspend fun insertPrimaryAndLink(
        primary: ScanEntity,
        fields: List<ScanFieldEntity>,
        secondaryId: Long,
        pairDedupeKey: String,
    ): Long = dao.insertPrimaryAndLink(primary, fields, secondaryId, pairDedupeKey)

    suspend fun listAll(): List<ScanRecord> = dao.listAll().map { it.toRecord() }
    suspend fun listBySession(sessionId: String): List<ScanRecord> =
        dao.listBySession(sessionId).map { it.toRecord() }

    suspend fun updateNote(id: Long, note: String) = dao.updateNote(id, note)
}
