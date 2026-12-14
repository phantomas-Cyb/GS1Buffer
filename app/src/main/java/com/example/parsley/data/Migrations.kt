package com.example.parsley.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.parsley.CodeRouter
import com.example.parsley.core.Field
import com.example.parsley.core.ParsedCode
import com.example.parsley.hibc.HibcPairs
import java.time.Instant
import java.time.ZoneId

/**
 * Room migrations. Rule: never destroy scans. Every version bump gets a migration here and a
 * test in `androidTest/.../MigrationTest`.
 */
object Migrations {

    /**
     * v2 → v3: the fixed GS1 columns (gtin, lot, serial, expiry, mfgDate, unparsedAIs) are
     * replaced by generic `scans` + `scan_fields` tables.
     *
     * Every scan is re-parsed from `rawData` with the current parser. The scan's own date is the
     * reference for the 2-digit-year century rule, so old scans resolve exactly as they would
     * have on the day they were taken. Ids, sessions, timestamps, raw data, notes and label
     * types are copied unchanged. The old columns are derived data (the v2 parser only ever
     * read `rawData`), so nothing the user entered or scanned is dropped.
     *
     * HIBC primary/secondary labels scanned one right after the other in a session are linked
     * exactly as `ScanIngestor` links new scans.
     */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) = migrate2To3(db, ZoneId.systemDefault())
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3)

    internal fun migrate2To3(db: SupportSQLiteDatabase, zone: ZoneId) {
        // Keep the AUTOINCREMENT counter so ids of deleted scans are never handed out again.
        val oldSequence: Long? = db.query("SELECT seq FROM sqlite_sequence WHERE name = 'scans'").use {
            if (it.moveToFirst()) it.getLong(0) else null
        }

        // Create statements copied from schemas/com.example.parsley.data.AppDatabase/3.json.
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `scans_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, `timestampEpochMillis` INTEGER NOT NULL, `rawData` TEXT NOT NULL, " +
                "`standard` TEXT NOT NULL, `ok` INTEGER NOT NULL, `warnings` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                "`labelType` TEXT, `dedupeKey` TEXT NOT NULL, `linkedScanId` INTEGER)"
        )

        val rows = ArrayList<OldRow>()
        db.query(
            "SELECT `id`, `sessionId`, `timestampEpochMillis`, `rawData`, `note`, `labelType` FROM `scans` ORDER BY `id`"
        ).use { c ->
            while (c.moveToNext()) {
                val timestamp = c.getLong(2)
                val raw = c.getString(3)
                val labelType = if (c.isNull(5)) null else c.getString(5)
                val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
                rows += OldRow(
                    id = c.getLong(0),
                    sessionId = c.getString(1),
                    timestamp = timestamp,
                    raw = raw,
                    note = c.getString(4),
                    labelType = labelType,
                    parsed = CodeRouter.parse(raw, labelType, reference = day),
                )
            }
        }
        linkHibcPairs(rows)

        val insertScan = db.compileStatement(
            "INSERT INTO `scans_new` (`id`, `sessionId`, `timestampEpochMillis`, `rawData`, `standard`, " +
                "`ok`, `warnings`, `note`, `labelType`, `dedupeKey`, `linkedScanId`) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        )
        for (r in rows) {
            insertScan.clearBindings()
            insertScan.bindLong(1, r.id)
            insertScan.bindString(2, r.sessionId)
            insertScan.bindLong(3, r.timestamp)
            insertScan.bindString(4, r.raw)
            insertScan.bindString(5, r.parsed.standard.name)
            insertScan.bindLong(6, if (r.parsed.ok) 1 else 0)
            insertScan.bindString(7, r.parsed.storedWarnings())
            insertScan.bindString(8, r.note)
            if (r.labelType == null) insertScan.bindNull(9) else insertScan.bindString(9, r.labelType)
            insertScan.bindString(10, r.dedupeKey)
            r.linkedScanId?.let { insertScan.bindLong(11, it) } ?: insertScan.bindNull(11)
            insertScan.executeInsert()
        }
        val fieldsByScan: List<Pair<Long, List<Field>>> = rows.map { it.id to it.parsed.fields }

        db.execSQL("DROP TABLE `scans`")
        db.execSQL("ALTER TABLE `scans_new` RENAME TO `scans`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_scans_sessionId` ON `scans` (`sessionId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_scans_dedupeKey` ON `scans` (`dedupeKey`)")
        if (oldSequence != null) {
            db.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'scans'", arrayOf(oldSequence))
        }

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `scan_fields` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`scanId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `fieldKey` TEXT NOT NULL, " +
                "`rawValue` TEXT NOT NULL, `displayValue` TEXT, `valid` INTEGER NOT NULL, `issue` TEXT, " +
                "FOREIGN KEY(`scanId`) REFERENCES `scans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_scan_fields_scanId` ON `scan_fields` (`scanId`)")

        val insertField = db.compileStatement(
            "INSERT INTO `scan_fields` (`scanId`, `position`, `fieldKey`, `rawValue`, `displayValue`, " +
                "`valid`, `issue`) VALUES (?, ?, ?, ?, ?, ?, ?)"
        )
        for ((scanId, fields) in fieldsByScan) {
            fields.forEachIndexed { position, f ->
                insertField.clearBindings()
                insertField.bindLong(1, scanId)
                insertField.bindLong(2, position.toLong())
                insertField.bindString(3, f.key)
                insertField.bindString(4, f.rawValue)
                f.displayValue?.let { insertField.bindString(5, it) } ?: insertField.bindNull(5)
                insertField.bindLong(6, if (f.valid) 1 else 0)
                f.issue?.let { insertField.bindString(7, it) } ?: insertField.bindNull(7)
                insertField.executeInsert()
            }
        }
    }

    private class OldRow(
        val id: Long,
        val sessionId: String,
        val timestamp: Long,
        val raw: String,
        var note: String,
        val labelType: String?,
        val parsed: ParsedCode,
    ) {
        var dedupeKey: String = parsed.dedupeKey()
        var linkedScanId: Long? = null
    }

    /**
     * Within each session, in scan order: an HIBC primary and secondary that follow each other
     * directly (either order) become a pair. The secondary points to the primary, carries the
     * pair's dedupe key, and hands its note to the primary (as `ScanIngestor` does).
     */
    private fun linkHibcPairs(rows: List<OldRow>) {
        rows.groupBy { it.sessionId }.values.forEach { session ->
            val ordered = session.sortedWith(compareBy<OldRow>({ it.timestamp }, { it.id }))
            var i = 0
            while (i < ordered.size - 1) {
                val a = ordered[i]
                val b = ordered[i + 1]
                val (primary, secondary) = when {
                    HibcPairs.isPair(a.parsed, b.parsed) -> a to b
                    HibcPairs.isPair(b.parsed, a.parsed) -> b to a
                    else -> {
                        i++
                        continue
                    }
                }
                secondary.linkedScanId = primary.id
                secondary.dedupeKey = HibcPairs.combine(primary.parsed, secondary.parsed).dedupeKey()
                // Only the primary's note is shown for a pair, so no note may stay on the secondary.
                primary.note = listOf(primary.note, secondary.note).filter { it.isNotBlank() }.joinToString(" / ")
                secondary.note = ""
                i += 2 // each scan belongs to at most one pair
            }
        }
    }
}
