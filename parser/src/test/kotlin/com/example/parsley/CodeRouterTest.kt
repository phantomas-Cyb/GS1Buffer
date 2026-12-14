package com.example.parsley

import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Ported from the Phase 2 characterization tests of the old hand-written parser. Cases that
 * were marked "KNOWN ISSUE" there now assert the corrected behaviour (noted per test).
 *
 * Check digits in these vectors were computed by hand, not with the code under test.
 */
class CodeRouterTest {

    private val today = LocalDate.of(2026, 12, 13)
    private val gs = CodeRouter.GS
    private val gtin = "04049500217668"

    private fun parse(raw: String, hint: String? = null): ParsedCode = CodeRouter.route(raw, hint, today)

    // ---------- Input normalisation ----------

    @Test
    fun asciiGsSeparatesVariableField() {
        val r = parse("01$gtin" + "10LOT1$gs" + "17300901")
        assertEquals(Standard.GS1_ELEMENT_STRING, r.standard)
        assertEquals(gtin, r.productId)
        assertEquals("LOT1", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertTrue(r.ok)
    }

    @Test
    fun visibleGsTokensAreTreatedAsGs() {
        listOf("[GS]", "<GS>").forEach { token ->
            val r = parse("01$gtin" + "10LOT1$token" + "17300901")
            assertEquals(token, "LOT1", r.lot)
            assertEquals(token, "2030-09-01", r.expiry)
            assertEquals(token, "01$gtin" + "10LOT1$gs" + "17300901", r.raw)
        }
    }

    @Test
    fun aimSymbologyIdentifierIsStripped() {
        listOf("]d2", "]C1", "]Q3").forEach { aim ->
            val r = parse(aim + "01$gtin" + "10ABC")
            assertEquals(aim, gtin, r.productId)
            assertEquals(aim, "ABC", r.lot)
            assertEquals(aim, aim, r.symbologyId)
            assertTrue(aim, r.ok)
        }
    }

    @Test
    fun leadingGsAndWhitespaceAreIgnored() {
        val r = parse(" $gs" + "01 $gtin\n10ABC ")
        assertEquals(gtin, r.productId)
        assertEquals("ABC", r.lot)
    }

    @Test
    fun leadingNonDigitPrefixIsSkippedWithWarning() {
        val r = parse("X01$gtin" + "10ABC")
        assertEquals(Standard.GS1_ELEMENT_STRING, r.standard)
        assertEquals(gtin, r.productId)
        assertEquals("ABC", r.lot)
        assertTrue(r.warnings.single().contains("\"X\""))
        assertFalse(r.ok)
    }

    // ---------- Parenthesised input ----------

    @Test
    fun parenthesisedInputParsesCoreFields() {
        val r = parse("(01)$gtin(17)300901(10)ABC(21)SN9")
        assertEquals(gtin, r.productId)
        assertEquals("2030-09-01", r.expiry)
        assertEquals("ABC", r.lot)
        assertEquals("SN9", r.serial)
        assertTrue(r.ok)
    }

    @Test
    fun parenthesisedFourDigitAiIsParsed() {
        // Was "unknown AI kept in unparsed"; 7003 (expiry date and time) is now in the dictionary.
        val r = parse("(01)$gtin(7003)2501011200(10)L")
        val f = r.field("7003")!!
        assertEquals("2501011200", f.rawValue)
        assertEquals("2025-01-01 12:00", f.displayValue)
        assertEquals("L", r.lot)
        assertTrue(r.ok)
    }

    @Test
    fun parenthesisedMissingCloseParenIsPlainData() {
        val r = parse("(01")
        assertEquals(Standard.PLAIN, r.standard)
        assertEquals("(01", r.field("DATA")!!.rawValue)
        assertNull(r.productId)
    }

    // ---------- Field rules ----------

    @Test
    fun nonCoreAisAreKeptAsFields() {
        val r = parse("01$gtin" + "15300901" + "400PO-1$gs" + "10L")
        assertEquals("2030-09-01", r.field("15")!!.displayValue)
        assertEquals("PO-1", r.field("400")!!.rawValue)
        assertEquals("L", r.lot)
        assertTrue(r.ok)
    }

    @Test
    fun lotLongerThan20IsKeptWholeAndFlagged() {
        // Was: cut at 20 with the rest in UNPARSED_REMAINDER. Now nothing is cut off.
        val r = parse("01$gtin" + "10" + "A".repeat(25))
        val lot = r.field("10")!!
        assertEquals("A".repeat(25), lot.rawValue)
        assertFalse(lot.valid)
        assertNull(r.lot)
        assertFalse(r.ok)
    }

    @Test
    fun truncatedGtinWithGs1HintIsKeptAndFlagged() {
        val r = parse("]d2" + "01123")
        val f = r.field("01")!!
        assertEquals("123", f.rawValue)
        assertFalse(f.valid)
        assertNull(r.productId)
        assertFalse(r.ok)
    }

    @Test
    fun wrongGtinCheckDigitIsGs1ButFlagged() {
        // KNOWN ISSUE fixed: the check digit was never validated.
        val r = parse("0104049500217669" + "17300901")
        assertEquals(Standard.GS1_ELEMENT_STRING, r.standard)
        assertEquals("Invalid check digit", r.field("01")!!.issue)
        assertNull(r.productId)
        assertEquals("2030-09-01", r.expiry)
        assertFalse(r.ok)
    }

    // ---------- Failure modes ----------

    @Test
    fun blankInputIsNotOk() {
        val r = parse("   ")
        assertFalse(r.ok)
        assertTrue(r.fields.isEmpty())
        assertEquals(listOf("Empty scan"), r.warnings)
    }

    @Test
    fun textWithoutAisIsPlainData() {
        val r = parse("ABC")
        assertEquals(Standard.PLAIN, r.standard)
        assertEquals("ABC", r.field("DATA")!!.rawValue)
        assertTrue(r.ok)
    }

    @Test
    fun unknownFourDigitAiNoLongerLosesLaterFields() {
        // KNOWN ISSUE fixed (PLAN §1.1 #3): 3103 is net weight in kg with 3 decimals, and the
        // expiry after it survives.
        val r = parse("01$gtin" + "3103000123" + "17300901")
        assertEquals(gtin, r.productId)
        assertEquals("0.123", r.field("3103")!!.displayValue)
        assertEquals("2030-09-01", r.expiry)
        assertTrue(r.ok)
    }

    @Test
    fun aiMissingFromDictionaryDoesNotAbort() {
        // 7099 is not allocated: its prefix says 4-digit AI, value runs to the next GS.
        val r = parse("01$gtin" + "7099XYZ$gs" + "17300901")
        val f = r.field("7099")!!
        assertEquals("XYZ", f.rawValue)
        assertFalse(f.valid)
        assertEquals("2030-09-01", r.expiry)
        assertFalse(r.ok)
    }

    @Test
    fun unknownPrefixResyncsAtNextGs() {
        val r = parse("01$gtin" + "10L1$gs" + "ZZjunk$gs" + "17300901")
        assertEquals("ZZjunk", r.field("?")!!.rawValue)
        assertEquals("L1", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertFalse(r.ok)
    }

    @Test
    fun ssccOnlyLabelIsOk() {
        // KNOWN ISSUE fixed: "ok" no longer requires GTIN/lot/serial/dates.
        val r = parse("00" + "340123450000000017")
        assertEquals("340123450000000017", r.field("00")!!.rawValue)
        assertTrue(r.ok)
    }

    // ---------- Standard detection ----------

    @Test
    fun plainEan13IsDetected() {
        // KNOWN ISSUE fixed: 8594001234567 used to be misread as AI 400. Its check digit is in
        // fact wrong (correct: ...561), so without a scanner hint it is plain data.
        val wrong = parse("8594001234567")
        assertEquals(Standard.PLAIN, wrong.standard)
        assertEquals("8594001234567", wrong.field("DATA")!!.rawValue)
        assertNull(wrong.field("400"))

        val ean = parse("8594001234561")
        assertEquals(Standard.PLAIN, ean.standard)
        assertEquals("08594001234561", ean.productId)
        assertEquals("EAN-13", ean.field("GTIN")!!.title)
        assertTrue(ean.ok)
    }

    @Test
    fun otherRetailLengthsAreDetected() {
        assertEquals("00036000291452", parse("036000291452").productId) // UPC-A
        assertEquals("00000096385074", parse("96385074").productId) // EAN-8
        assertEquals("14049500217665", parse("14049500217665").productId) // GTIN-14 (ITF-14)
    }

    @Test
    fun retailHintFlagsWrongCheckDigit() {
        val r = parse("8594001234567", hint = "LABEL-TYPE-EAN13")
        assertEquals(Standard.PLAIN, r.standard)
        assertFalse(r.field("GTIN")!!.valid)
        assertNull(r.productId)
        assertFalse(r.ok)
    }

    @Test
    fun gs1HintForcesGs1EvenForRetailLookingData() {
        // 8 digits look like an EAN-8 length, but the scanner says GS1.
        val r = parse("17261231", hint = "LABEL-TYPE-GS1-DATABAR")
        assertEquals(Standard.GS1_ELEMENT_STRING, r.standard)
        assertEquals("2026-12-31", r.expiry)
    }

    @Test
    fun codeWithoutCheckDigitKeyStaysPlain() {
        listOf("10ABC", "400123", "21SERIAL").forEach { s ->
            assertEquals(s, Standard.PLAIN, parse(s).standard)
        }
    }

    @Test
    fun hibcIsRoutedAndUrlsAreKeptAsTextWithWarning() {
        // ANSI/HIBC 2.6 §2.2.1.1 example. Details are covered in HibcRoutingTest.
        val hibc = parse("+A99912345/\$\$52001510X33")
        assertEquals(Standard.HIBC, hibc.standard)
        assertTrue(hibc.ok)

        val url = parse("https://id.gs1.org/01/$gtin")
        assertEquals(Standard.PLAIN, url.standard)
        assertEquals("https://id.gs1.org/01/$gtin", url.field("DATA")!!.rawValue)
        assertFalse(url.ok)
    }

    @Test
    fun humanReadableListsEveryField() {
        val r = parse("01$gtin" + "3103000123" + "10L1$gs" + "17300900")
        assertEquals("(01)$gtin(3103)000123(10)L1(17)300900", r.humanReadable())
    }

    // ---------- Duplicate key ----------

    @Test
    fun dedupeKeyIgnoresHowTheLabelWasDelivered() {
        val key = parse("01$gtin" + "17300901" + "10ABC").dedupeKey()
        listOf(
            "]d2" + "01$gtin" + "17300901" + "10ABC",       // AIM prefix
            "(01)$gtin(17)300901(10)ABC",                    // human-readable form
            "01$gtin" + "10ABC[GS]17300901",                 // other AI order, visible GS token
        ).forEach { assertEquals(it, key, parse(it).dedupeKey()) }
    }

    @Test
    fun dedupeKeySeparatesDifferentContent() {
        val a = parse("01$gtin" + "3103001250" + "10ABC").dedupeKey()
        val b = parse("01$gtin" + "3103001300" + "10ABC").dedupeKey() // other weight
        val c = parse("01$gtin" + "10ABD").dedupeKey()
        assertEquals(3, setOf(a, b, c).size)
        assertEquals(parse("8594001234561").dedupeKey(), parse("]E0" + "8594001234561").dedupeKey())
        assertFalse(parse("HELLO").dedupeKey() == parse("HELLO2").dedupeKey())
    }

    @Test
    fun randomInputNeverThrows() {
        val rnd = java.util.Random(42)
        val alphabet = "0123456789ABCDEFabc()[]<>$gs ]d2/+-%\n"
        repeat(20_000) {
            val len = rnd.nextInt(80)
            val s = buildString { repeat(len) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
            CodeRouter.route(s, null, today) // no safety net: must not throw
        }
    }

    @Test
    fun randomGs1LikeInputNeverThrows() {
        val rnd = java.util.Random(7)
        val pieces = listOf("01", "10", "17", "21", "3103", "7003", "8013", "00", "(", ")", "$gs", "]d2", "0", "9")
        repeat(20_000) {
            val s = buildString { repeat(rnd.nextInt(12)) { append(pieces[rnd.nextInt(pieces.size)]) } }
            CodeRouter.route(s, "LABEL-TYPE-GS1-DATAMATRIX", today)
        }
    }
}
