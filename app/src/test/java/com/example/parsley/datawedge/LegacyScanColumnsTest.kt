package com.example.parsley.datawedge

import com.example.parsley.CodeRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LegacyScanColumnsTest {

    private val today = LocalDate.of(2026, 12, 13)
    private val gs = CodeRouter.GS
    private fun columns(raw: String, hint: String? = null) =
        LegacyScanColumns.from(CodeRouter.parse(raw, hint, today))

    @Test
    fun coreFieldsGoToColumnsAndNothingElseIsLeft() {
        val c = columns("010404950021766810502537158${gs}1730090111250910")
        assertEquals("04049500217668", c.gtin)
        assertEquals("502537158", c.lot)
        assertEquals("2030-09-01", c.expiry)
        assertEquals("2025-09-10", c.mfgDate)
        assertNull(c.serial)
        assertTrue(c.unparsedAIs.isEmpty())
    }

    @Test
    fun otherAisStayVisibleWithRawValues() {
        val c = columns("0104049500217668" + "3103000123" + "17300901")
        assertEquals("2030-09-01", c.expiry)
        assertEquals(mapOf("3103" to "000123"), c.unparsedAIs)
    }

    @Test
    fun invalidValuesAreNotInColumnsButVisibleWithWarning() {
        val c = columns("0104049500217669" + "17301399" + "10ABC")
        assertNull(c.gtin)
        assertNull(c.expiry)
        assertEquals("ABC", c.lot)
        assertEquals("04049500217669", c.unparsedAIs["01"])
        assertEquals("301399", c.unparsedAIs["17"])
        val warnings = c.unparsedAIs[LegacyScanColumns.KEY_WARNINGS]!!
        assertTrue(warnings, warnings.contains("(01) Invalid check digit"))
        assertTrue(warnings, warnings.contains("(17) Invalid date"))
    }

    @Test
    fun unassignedDataUsesRemainderKeys() {
        val c = columns("0104049500217668" + "10L$gs" + "ZZ1$gs" + "YY2")
        assertEquals("ZZ1", c.unparsedAIs[LegacyScanColumns.KEY_REMAINDER])
        assertEquals("YY2", c.unparsedAIs[LegacyScanColumns.KEY_REMAINDER + "#2"])
    }

    @Test
    fun plainEan13FillsGtinColumn() {
        val c = columns("8594001234561")
        assertEquals("08594001234561", c.gtin)
        assertTrue(c.unparsedAIs.isEmpty())
    }

    @Test
    fun plainTextIsKeptAsData() {
        val c = columns("HELLO-123")
        assertNull(c.gtin)
        assertEquals(mapOf("DATA" to "HELLO-123"), c.unparsedAIs)
    }
}
