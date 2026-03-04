package com.example.gs1buffer.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters

@Entity(tableName = "scans")
@TypeConverters(Converters::class)
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampEpochMillis: Long,
    val rawData: String,
    val gtin: String?,
    val lot: String?,
    val serial: String?,
    val expiry: String?,   // YYYY-MM-DD
    val mfgDate: String?,  // YYYY-MM-DD
    val note: String,
    val unparsedAIs: Map<String, String>,
    val labelType: String?
)
