package com.example.parsley.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** In-memory [ScanDao] with the same ordering rules as the SQL queries. */
class FakeScanDao : ScanDao {
    val scans = LinkedHashMap<Long, ScanEntity>()
    val fields = ArrayList<ScanFieldEntity>()
    private var nextScanId = 1L
    private var nextFieldId = 1L

    private fun withFields(s: ScanEntity) = ScanWithFields(s, fields.filter { it.scanId == s.id })
    private fun newestFirst() = scans.values.sortedWith(
        compareByDescending<ScanEntity> { it.timestampEpochMillis }.thenByDescending { it.id },
    )

    override fun observeAll(): Flow<List<ScanWithFields>> = flowOf(newestFirst().map(::withFields))
    override suspend fun listBySession(sessionId: String) =
        newestFirst().filter { it.sessionId == sessionId }.map(::withFields)
    override suspend fun listAll() = newestFirst().map(::withFields)
    override suspend fun existsDedupeKey(dedupeKey: String) = scans.values.any { it.dedupeKey == dedupeKey }
    override suspend fun latestInSession(sessionId: String) =
        newestFirst().firstOrNull { it.sessionId == sessionId }?.let(::withFields)
    override suspend fun isLinkTarget(id: Long) = scans.values.any { it.linkedScanId == id }

    override suspend fun linkSecondary(secondaryId: Long, primaryId: Long, dedupeKey: String) {
        scans[secondaryId] = scans.getValue(secondaryId).copy(linkedScanId = primaryId, dedupeKey = dedupeKey, note = "")
    }

    override suspend fun insertScan(scan: ScanEntity): Long {
        val id = nextScanId++
        scans[id] = scan.copy(id = id)
        return id
    }

    override suspend fun insertFields(fields: List<ScanFieldEntity>) {
        fields.forEach { this.fields += it.copy(id = nextFieldId++) }
    }

    override suspend fun deleteFieldsChunk(ids: List<Long>) {
        fields.removeAll { it.scanId in ids }
    }

    override suspend fun deleteScansChunk(ids: List<Long>) {
        ids.forEach(scans::remove)
    }

    override suspend fun clearFields() = fields.clear()
    override suspend fun clearScans() = scans.clear()

    override suspend fun updateNote(id: Long, note: String) {
        scans[id] = scans.getValue(id).copy(note = note)
    }
}
