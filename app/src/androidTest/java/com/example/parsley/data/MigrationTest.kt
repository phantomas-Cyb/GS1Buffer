package com.example.parsley.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.parsley.CodeRouter
import com.example.parsley.core.Standard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Upgrades a v2 database (built from schemas/.../2.json, filled like a real v2 install) to v3
 * and checks that no scan, note, session or saved export is lost and that everything is
 * re-parsed. Runs on a device/emulator: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"
    private val gs = CodeRouter.GS
    private val zone = ZoneId.systemDefault()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private fun noonOf(date: LocalDate) = date.atStartOfDay(zone).plusHours(12).toInstant().toEpochMilli()

    private fun SupportSQLiteDatabase.insertV2Scan(
        id: Long,
        session: String,
        timestamp: Long,
        raw: String,
        note: String = "",
        label: String? = "LABEL-TYPE-GS1-DATAMATRIX",
        gtin: String? = null,
        unparsedJson: String = "{}",
    ) {
        insert("scans", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
            put("id", id)
            put("sessionId", session)
            put("timestampEpochMillis", timestamp)
            put("rawData", raw)
            put("gtin", gtin)
            putNull("lot"); putNull("serial"); putNull("expiry"); putNull("mfgDate")
            put("note", note)
            put("unparsedAIs", unparsedJson)
            put("labelType", label)
        })
    }

    @Test
    fun migrate2To3KeepsEveryScanAndReparsesIt() {
        val day2025 = noonOf(LocalDate.of(2025, 9, 15))
        val day1990 = noonOf(LocalDate.of(1990, 6, 1))

        helper.createDatabase(dbName, 2).use { db ->
            db.insertV2Scan(1, "s1", day2025, "010404950021766810502537158${gs}1730090111250910",
                note = "first", gtin = "04049500217668")
            // v2 lost the expiry after the unknown 3103 and kept the rest as remainder.
            db.insertV2Scan(2, "s1", day2025 + 1, "0104049500217668" + "3103000123" + "17300901",
                gtin = "04049500217668", unparsedJson = """{"UNPARSED_REMAINDER":"310300012317300901"}""")
            // Century rule must use the scan's own date: 60 seen in 1990 is 1960, not 2060.
            db.insertV2Scan(3, "s1", day1990, "0104049500217668" + "17600101", gtin = "04049500217668")
            db.insertV2Scan(4, "s2", day2025 + 2, "8594001234561", note = "=1+1 \"quoted\"",
                label = "LABEL-TYPE-EAN13", unparsedJson = """{"400":"1234561"}""")
            db.insertV2Scan(5, "s2", day2025 + 3, "HELLO", label = null)
            db.insertV2Scan(6, "s2", day2025 + 4, "   ")
            // A deleted scan: its id must not be reused after the migration.
            db.insertV2Scan(10, "s2", day2025 + 5, "GONE")
            db.execSQL("DELETE FROM scans WHERE id = 10")

            db.insert("saved_exports", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("fileName", "export.csv"); put("filePath", "/x/export.csv"); put("createdAtEpochMillis", 1L)
            })
        }

        helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3).use { db ->
            db.query("SELECT COUNT(*) FROM scan_fields WHERE scanId NOT IN (SELECT id FROM scans)").use {
                it.moveToFirst(); assertEquals("orphaned fields", 0, it.getInt(0))
            }
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL)
            .build()
        try {
            runBlocking {
                val dao = room.scanDao()
                val records = dao.listAll().map { it.toRecord() }.associateBy { it.id }
                assertEquals(setOf(1L, 2L, 3L, 4L, 5L, 6L), records.keys)

                val r1 = records.getValue(1)
                assertEquals("s1", r1.sessionId)
                assertEquals(day2025, r1.timestampEpochMillis)
                assertEquals("first", r1.note)
                assertEquals("LABEL-TYPE-GS1-DATAMATRIX", r1.labelType)
                assertEquals(Standard.GS1_ELEMENT_STRING, r1.code.standard)
                assertEquals("04049500217668", r1.gtin)
                assertEquals("502537158", r1.lot)
                assertEquals("2030-09-01", r1.expiry)
                assertEquals("2025-09-10", r1.mfgDate)
                assertTrue(r1.code.ok)
                // Same key a fresh ingest of the same label would produce (AIM prefix ignored).
                val fresh = CodeRouter.parse("]d2" + r1.rawData, null)
                assertEquals(fresh.dedupeKey(), dao.listAll().first { it.scan.id == 1L }.scan.dedupeKey)

                val r2 = records.getValue(2)
                assertEquals("2030-09-01", r2.expiry) // recovered by the re-parse
                assertEquals("0.123", r2.code.field("3103")!!.displayValue)

                assertEquals("1960-01-01", records.getValue(3).expiry)

                val r4 = records.getValue(4)
                assertEquals(Standard.PLAIN, r4.code.standard)
                assertEquals("08594001234561", r4.gtin)
                assertEquals("=1+1 \"quoted\"", r4.note)
                assertEquals("s2", r4.sessionId)

                val r5 = records.getValue(5)
                assertNull(r5.labelType)
                assertEquals("HELLO", r5.code.field("DATA")!!.rawValue)

                val r6 = records.getValue(6)
                assertFalse(r6.code.ok)
                assertEquals("   ", r6.rawData)

                // Field order is preserved.
                assertEquals(listOf("01", "10", "17", "11"), r1.code.fields.map { it.key })

                // New scans continue after the highest id ever used (10), not after 6.
                val (scan, fields) = CodeRouter.parse("0104049500217668", null)
                    .toEntities("s3", day2025 + 10, "0104049500217668", null)
                assertEquals(11L, dao.insert(scan, fields))

                assertEquals("saved exports kept", 1, countSavedExports(room))
            }
        } finally {
            room.close()
        }
    }

    private fun countSavedExports(db: AppDatabase): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM saved_exports").use {
            it.moveToFirst(); it.getInt(0)
        }

    @Test
    fun hibcLabelsAreParsedAndPairedDuringMigration() {
        // ANSI/HIBC 2.6 §4.3: primary (check G) and secondary (link G); v2 stored them as text.
        val primary = "+A123BJC5D6E71G"
        val secondary = "+\$\$52001510X3GD"
        val t = noonOf(LocalDate.of(2025, 9, 15))
        helper.createDatabase(dbName, 2).use { db ->
            db.insertV2Scan(1, "s1", t, primary, note = "shelf A", label = "LABEL-TYPE-CODE39")
            db.insertV2Scan(2, "s1", t + 1, secondary, note = "opened", label = "LABEL-TYPE-CODE39")
            // Reverse order in another session.
            db.insertV2Scan(3, "s2", t + 2, secondary, label = "LABEL-TYPE-CODE39")
            db.insertV2Scan(4, "s2", t + 3, primary, label = "LABEL-TYPE-CODE39")
            // A secondary on its own.
            db.insertV2Scan(5, "s3", t + 4, secondary, label = "LABEL-TYPE-CODE39")
        }
        helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL).build()
        try {
            runBlocking {
                val rows = room.scanDao().listAll().associateBy { it.scan.id }
                assertEquals(5, rows.size)
                assertTrue(rows.values.all { it.scan.standard == Standard.HIBC.name })
                assertEquals(1L, rows.getValue(2).scan.linkedScanId)
                assertEquals(4L, rows.getValue(3).scan.linkedScanId)
                assertNull(rows.getValue(5).scan.linkedScanId)
                // Notes of both halves end up on the primary, which is what the list shows.
                assertEquals("shelf A / opened", rows.getValue(1).scan.note)
                assertEquals("", rows.getValue(2).scan.note)

                val items = rows.values.map { it.toRecord() }
                    .sortedByDescending { it.timestampEpochMillis }
                    .groupHibcPairs()
                assertEquals(3, items.size)
                val pair = items.single { it.id == 1L }
                assertEquals("A123BJC5D6E71", pair.productId)
                assertEquals("10X3", pair.lot)
                assertTrue(items.single { it.id == 5L }.isUnpairedHibcSecondary)

                // Both pairs carry the key of the concatenated symbol of the same label.
                val concatenatedKey = CodeRouter.parse("+A123BJC5D6E71/\$\$52001510X3C", null).dedupeKey()
                assertEquals(concatenatedKey, rows.getValue(2).scan.dedupeKey)
                assertEquals(concatenatedKey, rows.getValue(3).scan.dedupeKey)
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun deletingAScanDeletesItsFields() {
        helper.createDatabase(dbName, 2).use { db ->
            db.insertV2Scan(1, "s", 0L, "0104049500217668" + "10ABC")
        }
        helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL).build()
        try {
            runBlocking {
                room.scanDao().deleteByIds(listOf(1L))
                room.openHelper.readableDatabase.query("SELECT COUNT(*) FROM scan_fields").use {
                    it.moveToFirst(); assertEquals(0, it.getInt(0))
                }
            }
        } finally {
            room.close()
        }
    }
}
