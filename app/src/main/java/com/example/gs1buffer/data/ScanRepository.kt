package com.example.gs1buffer.data

import kotlinx.coroutines.flow.Flow

class ScanRepository(private val dao: ScanDao) {
    fun observeAll(): Flow<List<ScanEntity>> = dao.observeAll()

    suspend fun insert(scan: ScanEntity) = dao.insert(scan)
    suspend fun delete(scan: ScanEntity) = dao.delete(scan)
    suspend fun clearAll() = dao.clearAll()
    suspend fun deleteByIds(ids: List<Long>) = dao.deleteByIds(ids)

    suspend fun existsRaw(raw: String) = dao.existsRaw(raw)

    suspend fun listAll() = dao.listAll()
    suspend fun listBySession(sessionId: String) = dao.listBySession(sessionId)
    suspend fun updateNote(id: Long, note: String) = dao.updateNote(id, note)
}
