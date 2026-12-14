package com.example.parsley.export

import com.example.parsley.core.Field
import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.CodeRouter
import com.example.parsley.data.ScanRecord
import com.example.parsley.data.groupHibcPairs
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class ScanCsvWriterTest {

    private val writer = ScanCsvWriter(zone = ZoneOffset.UTC)

    private fun scan(
        gtin: String? = "04049500217668",
        lot: String? = "502537158",
        serial: String? = null,
        expiry: String? = "2030-09-01",
        mfgDate: String? = "2025-09-10",
        note: String = "",
        timestamp: Long = 0L,
    ) = ScanRecord(
        id = 0,
        sessionId = "s",
        timestampEpochMillis = timestamp,
        rawData = "raw",
        labelType = null,
        note = note,
        linkedScanId = null,
        code = ParsedCode(
            standard = Standard.GS1_ELEMENT_STRING,
            raw = "raw",
            fields = listOfNotNull(
                gtin?.let { Field("01", it) },
                lot?.let { Field("10", it) },
                serial?.let { Field("21", it) },
                expiry?.let { Field("17", rawValue = "", displayValue = it) },
                mfgDate?.let { Field("11", rawValue = "", displayValue = it) },
            ),
            ok = true,
            warnings = emptyList(),
        ),
    )

    private fun csv(vararg scans: ScanRecord): String =
        StringBuilder().also { writer.write(it, scans.toList()) }.toString()

    // ---- header / row shape ----

    @Test
    fun headerAndRowHaveSameColumnCount() {
        assertEquals(writer.header().size, writer.row(scan()).size)
    }

    @Test
    fun writtenCsvHasSameColumnCountOnEveryLine() {
        val lines = parseCsv(csv(scan(), scan(note = "a;b\"c\nd", serial = "S;1")))
        assertEquals(3, lines.size)
        lines.forEach { assertEquals(writer.header().size, it.size) }
    }

    @Test
    fun gtinIsUnderGtinHeader() {
        val lines = parseCsv(csv(scan()))
        val header = lines[0]
        val row = lines[1]
        assertEquals("=\"04049500217668\"", row[header.indexOf("GTIN")])
        assertEquals("=\"502537158\"", row[header.indexOf("Lot")])
        assertEquals("=\"2030-09-01\"", row[header.indexOf("Expirace")])
        assertEquals("1970-01-01 00:00:00", row[header.indexOf("Čas_skenování")])
    }

    @Test
    fun rowsAreWrittenOldestFirst() {
        // Repository returns newest first; CSV keeps chronological order.
        val lines = parseCsv(csv(scan(timestamp = 2_000), scan(timestamp = 1_000)))
        assertEquals("1970-01-01 00:00:01", lines[1][0])
        assertEquals("1970-01-01 00:00:02", lines[2][0])
    }

    @Test
    fun usesSemicolonDelimiter() {
        assertTrue(csv(scan()).lines().first().contains(';'))
    }

    // ---- excelText / injection ----

    @Test
    fun excelTextKeepsLeadingZerosAsText() {
        assertEquals("=\"0012\"", ScanCsvWriter.excelText("0012"))
        assertEquals("", ScanCsvWriter.excelText(""))
    }

    @Test
    fun excelTextDoublesQuotesSoValueCannotBreakOut() {
        val malicious = "x\")&HYPERLINK(\"http://evil\",\"click\")&(\""
        val cell = ScanCsvWriter.excelText(malicious)
        assertEquals("=\"" + malicious.replace("\"", "\"\"") + "\"", cell)
        assertStringConstantIsClosedOnlyAtEnd(cell)
    }

    @Test
    fun maliciousLotSurvivesCsvRoundTripAsSingleStringConstant() {
        val lot = "1\"+cmd|' /C calc'!A0+\""
        val lines = parseCsv(csv(scan(lot = lot)))
        val cell = lines[1][lines[0].indexOf("Lot")]
        assertStringConstantIsClosedOnlyAtEnd(cell)
        assertEquals(lot, unwrapExcelText(cell))
    }

    @Test
    fun noteStartingWithFormulaCharIsStillWrappedAsText() {
        listOf("=1+1", "+1", "-1", "@SUM(A1)", "\t=1", "\r=1").forEach { note ->
            val cell = ScanCsvWriter.excelText(note)
            assertTrue("not wrapped: $note", cell.startsWith("=\"") && cell.endsWith("\""))
            assertEquals(note, unwrapExcelText(cell))
        }
    }

    @Test
    fun overlongValueFallsBackToNeutralisedPlainText() {
        val long = "=" + "A".repeat(300)
        val cell = ScanCsvWriter.excelText(long)
        assertEquals("'$long", cell)
        assertEquals("B".repeat(300), ScanCsvWriter.excelText("B".repeat(300)))
    }

    @Test
    fun neutralizeFormulaPrefixesTriggers() {
        assertEquals("'=1", ScanCsvWriter.neutralizeFormula("=1"))
        assertEquals("'+1", ScanCsvWriter.neutralizeFormula("+1"))
        assertEquals("'-1", ScanCsvWriter.neutralizeFormula("-1"))
        assertEquals("'@x", ScanCsvWriter.neutralizeFormula("@x"))
        assertEquals("'\tx", ScanCsvWriter.neutralizeFormula("\tx"))
        assertEquals("'\rx", ScanCsvWriter.neutralizeFormula("\rx"))
        assertEquals("abc", ScanCsvWriter.neutralizeFormula("abc"))
        assertEquals("", ScanCsvWriter.neutralizeFormula(""))
    }

    @Test
    fun csvEscapeQuotesDelimiterQuoteAndNewlines() {
        assertEquals("plain", ScanCsvWriter.csvEscape("plain"))
        assertEquals("\"a;b\"", ScanCsvWriter.csvEscape("a;b"))
        assertEquals("\"a\"\"b\"", ScanCsvWriter.csvEscape("a\"b"))
        assertEquals("\"a\nb\"", ScanCsvWriter.csvEscape("a\nb"))
    }

    @Test
    fun prettyCodeIsBuiltFromParsedFields() {
        val lines = parseCsv(csv(scan(serial = "SN1")))
        val udi = lines[1][lines[0].indexOf("UDI")]
        assertEquals("(01)04049500217668(10)502537158(11)250910(17)300901(21)SN1", unwrapExcelText(udi))
    }

    @Test
    fun hibcPairIsOneRowWithItsScannedDataAsUdi() {
        // ANSI/HIBC 2.6 §4.3 primary + secondary, grouped as the UI and export do.
        val primary = "+A123BJC5D6E71G"
        val secondary = "+\$\$52001510X3GD"
        fun record(id: Long, raw: String, linkedTo: Long?) = ScanRecord(
            id = id, sessionId = "s", timestampEpochMillis = id, rawData = raw, labelType = null,
            note = "", linkedScanId = linkedTo, code = CodeRouter.parse(raw, null, LocalDate.of(2026, 12, 14)),
        )
        val items = listOf(record(2, secondary, linkedTo = 1), record(1, primary, linkedTo = null)).groupHibcPairs()

        val lines = parseCsv(csv(*items.toTypedArray()))
        assertEquals(2, lines.size)
        val (header, row) = lines
        assertEquals("", row[header.indexOf("GTIN")]) // a UPN is not a GTIN
        assertEquals("=\"10X3\"", row[header.indexOf("Lot")])
        assertEquals("=\"2020-01-15\"", row[header.indexOf("Expirace")])
        assertEquals("$primary $secondary", unwrapExcelText(row[header.indexOf("UDI")]))
    }

    // ---- helpers ----

    /** Asserts that `="..."` contains no unescaped quote before the final one. */
    private fun assertStringConstantIsClosedOnlyAtEnd(cell: String) {
        assertTrue(cell.startsWith("=\"") && cell.endsWith("\""))
        val body = cell.substring(2, cell.length - 1)
        var i = 0
        while (i < body.length) {
            if (body[i] == '"') {
                assertTrue("lone quote at $i in $cell", i + 1 < body.length && body[i + 1] == '"')
                i += 2
            } else i++
        }
        assertFalse(body.endsWith("\"") && !body.endsWith("\"\""))
    }

    private fun unwrapExcelText(cell: String): String =
        cell.removePrefix("=\"").removeSuffix("\"").replace("\"\"", "\"")

    /** Minimal RFC 4180 parser for ';'-separated CSV. */
    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ }
                    else inQuotes = false
                } else field.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                ';' -> { row.add(field.toString()); field.clear() }
                '\n' -> { row.add(field.toString()); field.clear(); rows.add(row); row = mutableListOf() }
                '\r' -> {}
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows
    }
}
