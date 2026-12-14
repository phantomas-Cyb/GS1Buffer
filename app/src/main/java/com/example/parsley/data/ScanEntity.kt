package com.example.parsley.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * One scan (schema v3). Parsed data lives in [ScanFieldEntity] rows so any standard fits.
 *
 * @property rawData the scan as received, with visible GS tokens turned into ASCII 29.
 * @property standard [com.example.parsley.core.Standard] name.
 * @property ok all fields valid and no warnings.
 * @property warnings parser warnings, one per line ("" if none).
 * @property dedupeKey [com.example.parsley.core.ParsedCode.dedupeKey]; not unique on purpose
 *   (duplicates are allowed when the setting is off).
 * @property linkedScanId HIBC secondary → its primary scan (Phase 5); null otherwise.
 */
@Entity(
    tableName = "scans",
    indices = [Index("sessionId"), Index("dedupeKey")],
)
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampEpochMillis: Long,
    val rawData: String,
    val standard: String,
    val ok: Boolean,
    val warnings: String,
    val note: String,
    val labelType: String?,
    val dedupeKey: String,
    val linkedScanId: Long? = null,
)

/** One parsed data element of a scan, in symbol order ([position]). */
@Entity(
    tableName = "scan_fields",
    foreignKeys = [
        ForeignKey(
            entity = ScanEntity::class,
            parentColumns = ["id"],
            childColumns = ["scanId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("scanId")],
)
data class ScanFieldEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scanId: Long,
    val position: Int,
    /** GS1 AI, "?" for unassigned data, or "GTIN"/"DATA" for plain codes. */
    val fieldKey: String,
    val rawValue: String,
    val displayValue: String?,
    val valid: Boolean,
    val issue: String?,
)

data class ScanWithFields(
    @Embedded val scan: ScanEntity,
    @Relation(parentColumn = "id", entityColumn = "scanId")
    val fields: List<ScanFieldEntity>,
)
