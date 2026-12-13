package com.example.gs1buffer.gs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Gs1ParserDateTest {

    private val parser = Gs1Parser()
    private val gs = Gs1Parser.GS

    @Test
    fun helpScreenExampleStillParses() {
        val r = parser.parse("010404950021766810502537158[GS]1730090111250910")
        assertEquals("04049500217668", r.gtin)
        assertEquals("502537158", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertEquals("2025-09-10", r.mfgDate)
        assertTrue(r.unparsedAIs.isEmpty())
        assertTrue(r.ok)
    }

    @Test
    fun dayZeroMeansLastDayOfMonth() {
        assertEquals("2030-09-30", parser.formatDate("300900"))
        assertEquals("2028-02-29", parser.formatDate("280200")) // leap year
        assertEquals("2027-02-28", parser.formatDate("270200"))
        assertEquals("2026-12-31", parser.formatDate("261200"))
    }

    @Test
    fun expiryWithDayZeroIsParsed() {
        val r = parser.parse("0104049500217668" + "17300900" + "10ABC")
        assertEquals("2030-09-30", r.expiry)
        assertEquals("ABC", r.lot)
        assertTrue(r.unparsedAIs.isEmpty())
    }

    @Test
    fun mfgWithDayZeroIsParsedInParenthesisedInput() {
        val r = parser.parse("(01)04049500217668(11)250600(17)300900(10)L1")
        assertEquals("2025-06-30", r.mfgDate)
        assertEquals("2030-09-30", r.expiry)
        assertEquals("L1", r.lot)
    }

    @Test
    fun invalidDatesReturnNull() {
        assertNull(parser.formatDate("301399")) // month 13
        assertNull(parser.formatDate("301300")) // month 13, day 00
        assertNull(parser.formatDate("300000")) // month 00
        assertNull(parser.formatDate("270229")) // not a leap year
        assertNull(parser.formatDate("3009"))
        assertNull(parser.formatDate("30AB01"))
        assertNull(parser.formatDate(null))
    }

    @Test
    fun invalidExpiryKeepsRawValueInUnparsed() {
        val r = parser.parse("0104049500217668" + "17301399" + "10ABC")
        assertNull(r.expiry)
        assertEquals("301399", r.unparsedAIs["17"])
        assertEquals("ABC", r.lot)
    }

    @Test
    fun invalidMfgKeepsRawValueInUnparsed() {
        val r = parser.parse("(01)04049500217668(11)251340")
        assertNull(r.mfgDate)
        assertEquals("251340", r.unparsedAIs["11"])
    }

    @Test
    fun invalidGtinKeepsRawValueInUnparsed() {
        val r = parser.parse("(01)0404950021766A(10)LOT")
        assertNull(r.gtin)
        assertEquals("0404950021766A", r.unparsedAIs["01"])
        assertEquals("LOT", r.lot)
    }

    @Test
    fun acceptedCoreValuesAreNotDuplicatedInUnparsed() {
        val r = parser.parse("0104049500217668" + "21SN1" + gs + "17300901")
        assertEquals("SN1", r.serial)
        assertEquals("2030-09-01", r.expiry)
        assertTrue(r.unparsedAIs.isEmpty())
    }
}
