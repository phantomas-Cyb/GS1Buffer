package com.example.gs1buffer.data

class SavedExportRepository(
    private val dao: SavedExportDao
) {
    fun observeAll() = dao.observeAll()

    suspend fun insert(fileName: String, filePath: String, createdAtEpochMillis: Long) {
        dao.insert(
            SavedExportEntity(
                fileName = fileName,
                filePath = filePath,
                createdAtEpochMillis = createdAtEpochMillis
            )
        )
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun delete(item: SavedExportEntity) {
        dao.deleteById(item.id)
    }
}