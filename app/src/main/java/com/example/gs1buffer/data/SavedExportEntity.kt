package com.example.gs1buffer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_exports")
data class SavedExportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val filePath: String,
    val createdAtEpochMillis: Long
)