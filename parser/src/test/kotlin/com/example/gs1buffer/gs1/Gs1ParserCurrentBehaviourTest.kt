package com.example.gs1buffer.gs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization tests: they pin down what the hand-written parser does TODAY (PLAN Phase 2),
 * including known defects. Tests marked "KNOWN ISSUE" are expected to change in the Phase 3
 * rewrite; when they do, update them deliberately and say why in the commit.
 */
class Gs1ParserCurrentBehaviourTest {

    private val parser = Gs1Parser()
    private val gs = Gs1Parser.GS
    private val gtin = "04049500217668"

    // ---------- Input normalisation ----------

    @Test
    fun asciiGsSeparatesVariableField() {
        val r = parser.parse("01$gtin" + "10LOT1$gs" + "17300901")
        assertEquals(gtin, r.gtin)
        assertEquals("LOT1", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertTrue(r.ok)
    }

    @Test
    fun visibleGsTokensAreTreatedAsGs() {
        listOf("[GS]", "<GS>").forEach { token ->
            val r = parser.parse("01$gtin" + "10LOT1$token" + "17300901")
            assertEquals(token, "LOT1", r.lot)
            assertEquals(token, "2030-09-01", r.expiry)
        }
    }

    @Test
    fun aimSymbologyIdentifierIsStripped() {
        listOf("]d2", "]C1", "]Q3").forEach { aim ->
            val r = parser.parse(aim + "01$gtin" + "10ABC")
            assertEquals(aim, gtin, r.gtin)
            assertEquals(aim, "ABC", r.lot)
        }
    }

    @Test
    fun leadingGsAndWhitespaceAreIgnored() {
        val r = parser.parse(" $gs" + "01 $gtin\n10ABC ")
        assertEquals(gtin, r.gtin)
        assertEquals("ABC", r.lot)
    }

    @Test
    fun leadingNonDigitPrefixIsSkipped() {
        val r = parser.parse("X01$gtin" + "10ABC")
        assertEquals(gtin, r.gtin)
        assertEquals("ABC", r.lot)
    }

    // ---------- Parenthesised input ----------

    @Test
    fun parenthesisedInputParsesCoreFields() {
        val r = parser.parse("(01)$gtin(17)300901(10)ABC(21)SN9")
        assertEquals(gtin, r.gtin)
        assertEquals("2030-09-01", r.expiry)
        assertEquals("ABC", r.lot)
        assertEquals("SN9", r.serial)
        assertTrue(r.ok)
    }

    @Test
    fun parenthesisedUnknownAiIsKeptInUnparsed() {
        val r = parser.parse("(01)$gtin(7003)2501011200(10)L")
        assertEquals("2501011200", r.unparsedAIs["7003"])
        assertEquals("L", r.lot)
        assertTrue(r.ok)
    }

    @Test
    fun parenthesisedMissingCloseParenStopsParsing() {
        val r = parser.parse("(01")
        assertFalse(r.ok)
        assertNull(r.gtin)
    }

    // ---------- Field rules ----------

    @Test
    fun knownNonCoreAisGoToUnparsed() {
        val r = parser.parse("01$gtin" + "15300901" + "400PO-1$gs" + "10L")
        assertEquals("300901", r.unparsedAIs["15"])
        assertEquals("PO-1", r.unparsedAIs["400"])
        assertEquals("L", r.lot)
    }

    @Test
    fun lotLongerThan20IsCutAndRestAborts() {
        val r = parser.parse("01$gtin" + "10" + "A".repeat(25))
        assertEquals("A".repeat(20), r.lot)
        assertEquals("AAAAA", r.unparsedAIs["UNPARSED_REMAINDER"])
        assertFalse(r.ok)
    }

    @Test
    fun truncatedGtinIsRejectedButKept() {
        val r = parser.parse("01123")
        assertNull(r.gtin)
        assertEquals("123", r.unparsedAIs["01"])
        assertFalse(r.ok)
    }

    @Test
    fun centuryPivotIsFixedAt2049() {
        // KNOWN ISSUE: GS1 uses a sliding window relative to the current year (Phase 3).
        assertEquals("2049-12-31", parser.formatDate("491231"))
        assertEquals("1950-01-01", parser.formatDate("500101"))
    }

    @Test
    fun gtinCheckDigitIsNotValidated() {
        // KNOWN ISSUE: 04049500217669 has a wrong check digit but is accepted (Phase 3).
        val r = parser.parse("0104049500217669")
        assertEquals("04049500217669", r.gtin)
        assertTrue(r.ok)
    }

    // ---------- Failure modes ----------

    @Test
    fun blankInputIsNotOk() {
        val r = parser.parse("   ")
        assertFalse(r.ok)
        assertEquals("   ", r.unparsedAIs["UNPARSED_REMAINDER"])
    }

    @Test
    fun inputWithoutAnyKnownAiIsNotOk() {
        val r = parser.parse("ABC")
        assertFalse(r.ok)
        assertEquals("ABC", r.unparsedAIs["UNPARSED_REMAINDER"])
    }

    @Test
    fun unknownFourDigitAiAbortsAndLosesLaterFields() {
        // KNOWN ISSUE (PLAN §1.1 #3): 3103 (net weight) is unknown, parsing stops,
        // and the expiry after it ends up only in the remainder.
        val r = parser.parse("01$gtin" + "3103000123" + "17300901")
        assertEquals(gtin, r.gtin)
        assertNull(r.expiry)
        assertEquals("3103000123" + "17300901", r.unparsedAIs["UNPARSED_REMAINDER"])
        assertFalse(r.ok)
    }

    @Test
    fun ssccOnlyLabelIsNotOk() {
        // KNOWN ISSUE: "ok" only counts GTIN/lot/serial/dates, so a valid SSCC label is "not ok".
        val r = parser.parse("00" + "340123450000000017")
        assertEquals("340123450000000017", r.unparsedAIs["00"])
        assertFalse(r.ok)
    }

    @Test
    fun plainEan13IsMisreadAsGs1() {
        // KNOWN ISSUE: no standard detection yet (CodeRouter, Phase 3). The leading-garbage
        // skip finds "400" inside an EAN-13 and reads the rest as a purchase order number.
        val r = parser.parse("8594001234567")
        assertEquals("1234567", r.unparsedAIs["400"])
        assertNull(r.gtin)
        assertFalse(r.ok)
    }

    @Test
    fun randomInputNeverThrows() {
        val rnd = java.util.Random(42)
        val alphabet = "0123456789ABCDEFabc()[]<>$gs ]d2/+-%\n"
        repeat(5_000) {
            val len = rnd.nextInt(60)
            val s = buildString { repeat(len) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
            parser.parse(s) // must not throw
        }
    }
}
