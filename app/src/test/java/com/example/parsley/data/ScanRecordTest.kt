package com.example.parsley.data

import com.example.parsley.CodeRouter
import com.example.parsley.core.Standard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScanRecordTest {

    private val today = LocalDate.of(2026, 12, 13)
    private val gs = CodeRouter.GS

    /** parse → rows as stored → record as read back. */
    private fun roundTrip(raw: String, label: String? = null): ScanRecord {
        val parsed = CodeRouter.parse(raw, label, today)
        val (scan, fields) = parsed.toEntities("s", 1L, raw, label, note = "n")
        val stored = ScanWithFields(
            scan.copy(id = 7),
            // Room does not guarantee relation order; toRecord must sort by position.
            fields.mapIndexed { i, f -> f.copy(id = i + 1L, scanId = 7) }.reversed(),
        )
        return stored.toRecord()
    }

    @Test
    fun storedFieldsReadBackUnchanged() {
        val raw = "010404950021766810502537158${gs}1730090111250910"
        val r = roundTrip(raw)
        assertEquals(7L, r.id)
        assertEquals("n", r.note)
        assertEquals(raw, r.rawData)
        assertEquals(Standard.GS1_ELEMENT_STRING, r.code.standard)
        assertEquals(listOf("01", "10", "17", "11"), r.code.fields.map { it.key })
        assertEquals("04049500217668", r.gtin)
        assertEquals("502537158", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertEquals("2025-09-10", r.mfgDate)
        assertEquals("USE BY or EXPIRY", r.code.field("17")!!.title)
        assertTrue(r.otherFields.isEmpty())
        assertTrue(r.code.ok)
    }

    @Test
    fun otherFieldsHoldNonCoreAndInvalidValues() {
        val r = roundTrip("0104049500217669" + "3103000123" + "17301399" + "10L")
        assertEquals(listOf("01", "3103", "17"), r.otherFields.map { it.key })
        assertEquals("L", r.lot)
        assertFalse(r.code.ok)
        // Both problems are already visible on their fields.
        assertTrue(r.extraWarnings.isEmpty())
    }

    @Test
    fun routerWarningsStayVisible() {
        val r = roundTrip("X0104049500217668" + "10ABC")
        assertEquals(listOf("Ignored leading \"X\""), r.extraWarnings)
    }

    @Test
    fun plainCodesRoundTrip() {
        val ean = roundTrip("8594001234561", "LABEL-TYPE-EAN13")
        assertEquals(Standard.PLAIN, ean.code.standard)
        assertEquals("08594001234561", ean.gtin)
        assertTrue(ean.otherFields.isEmpty())

        val text = roundTrip("HELLO")
        assertEquals(listOf("DATA"), text.otherFields.map { it.key })
    }
}
