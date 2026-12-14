package com.example.parsley.hibc

import com.example.parsley.CodeRouter
import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.hibc.HibcParser.Structure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * HIBC through [CodeRouter], plus primary/secondary pairing ([HibcPairs]).
 *
 * Spec vectors: ANSI/HIBC 2.6-2016. The two space-check vectors are derived by hand from the
 * §4.3 examples: "+A123BJC5D6E71" sums to 145 (Appendix B); inserting 'M' (22) gives 167,
 * 167 mod 43 = 38 = space. The secondary "+$$52001510X3G" has check 'D' (13); replacing its
 * link 'G' (16) by a space (38) adds 22, so its check becomes 35 = 'Z'.
 */
class HibcRoutingTest {

    private val today = LocalDate.of(2026, 12, 14)
    private fun parse(raw: String, hint: String? = null): ParsedCode = CodeRouter.route(raw, hint, today)

    private val primary = "+A123BJC5D6E71G"
    private val secondary = "+\$\$52001510X3GD"
    private val concatenated = "+A123BJC5D6E71/\$\$52001510X3C"

    @Test
    fun accessorsUseTheHibcFields() {
        val c = parse("+A99912345/\$\$52001510X3/16D20111212/S77DEFG457")
        assertEquals(Standard.HIBC, c.standard)
        assertTrue(c.ok)
        assertEquals("A99912345", c.productId)
        assertEquals("A99912345", c.hibcUpn)
        assertNull(c.gtin)
        assertEquals("10X3", c.lot)
        assertEquals("77DEFG45", c.serial)
        assertEquals("2020-01-15", c.expiry)
        assertEquals("2011-12-12", c.mfgDate)
        assertEquals("+A99912345/\$\$52001510X3/16D20111212/S77DEFG457", c.humanReadable())
        assertEquals(setOf("LIC", "PCN", "UM", "LOT", "SERIAL", "EXP", "MFG"), c.coreFieldKeys())
    }

    @Test
    fun aimPrefixAndScannerSuffixAreIgnored() {
        val r = parse("]A0$primary\r\n")
        assertEquals(Standard.HIBC, r.standard)
        assertTrue(r.ok)
        assertEquals("]A0", r.symbologyId)
        assertEquals(primary, r.raw)
    }

    @Test
    fun trailingSpaceIsAValidCheckCharacter() {
        val r = parse("+A123BJC5D6E7M1 ")
        assertTrue(r.warnings.toString(), r.ok)
        assertEquals("+A123BJC5D6E7M1 ", r.raw)
        assertTrue(parse("+A123BJC5D6E7M1 \r\n").ok)
    }

    @Test
    fun printedTextWithAsterisksIsAcceptedWithWarning() {
        val r = parse("*$primary*")
        assertEquals(Standard.HIBC, r.standard)
        assertFalse(r.ok)
        assertEquals("A123BJC5D6E71", r.productId)
        assertTrue(r.warnings.single().contains("'*'"))
    }

    @Test
    fun wrongCheckCharacterIsStillHibc() {
        val r = parse("+A123BJC5D6E71H")
        assertEquals(Standard.HIBC, r.standard)
        assertFalse(r.ok)
        assertEquals("A123BJC5D6E71", r.productId) // the fields themselves are fine
    }

    @Test
    fun plusTextThatIsNotHibcStaysPlain() {
        listOf("+", "+-12", "+420 777 123 456", "+a123bjc").forEach { s ->
            val r = parse(s)
            assertEquals(s, Standard.PLAIN, r.standard)
            assertFalse(s, r.ok)
            assertEquals(s, s.trim(), r.field("DATA")!!.rawValue)
        }
    }

    // ---------- Pairing ----------

    @Test
    fun structures() {
        assertEquals(Structure.PRIMARY, HibcPairs.structure(parse(primary)))
        assertEquals(Structure.SECONDARY, HibcPairs.structure(parse(secondary)))
        assertEquals(Structure.CONCATENATED, HibcPairs.structure(parse(concatenated)))
        assertNull(HibcPairs.structure(parse("4006381333931")))
    }

    @Test
    fun secondaryPairsWithItsPrimary() { // 2.6 §4.3.2: link of the secondary = 'G'
        assertEquals('G', HibcPairs.primaryLink(parse(primary)))
        assertEquals('G', HibcPairs.secondaryLink(parse(secondary)))
        assertTrue(HibcPairs.isPair(parse(primary), parse(secondary)))
        assertTrue(HibcPairs.isPair(parse(primary), parse("+\$A1234GU"))) // 2.6 E1.1, also link G

        assertFalse(HibcPairs.isPair(parse("+H123ABC01234567890D"), parse(secondary)))
        assertFalse(HibcPairs.isPair(parse(secondary), parse(primary)))
        assertFalse(HibcPairs.isPair(parse(concatenated), parse(secondary)))
    }

    @Test
    fun primaryWithWrongCheckDoesNotPair() {
        val misread = parse("+A123BJC5D6E71H")
        assertNull(HibcPairs.primaryLink(misread))
        assertFalse(HibcPairs.isPair(misread, parse("+\$\$52001510X3HD")))
    }

    @Test
    fun spaceLinkPairs() {
        val p = parse("+A123BJC5D6E7M1 ")
        val s = parse("+\$\$52001510X3 Z")
        assertTrue(s.warnings.toString(), s.ok)
        assertEquals(' ', HibcPairs.secondaryLink(s))
        assertTrue(HibcPairs.isPair(p, s))
    }

    @Test
    fun pairIsTheSameLabelAsTheConcatenatedSymbol() {
        val combined = HibcPairs.combine(parse(primary), parse(secondary))
        val concat = parse(concatenated)
        assertEquals(concat.dedupeKey(), combined.dedupeKey())
        assertEquals("A123BJC5D6E71", combined.productId)
        assertEquals("10X3", combined.lot)
        assertEquals("2020-01-15", combined.expiry)
        assertTrue(combined.ok)
        assertNull(combined.field(HibcParser.KEY_LINK))
    }

    @Test
    fun dedupeKeysKeepDifferentLabelsApart() {
        // Same secondary data printed for two different products: different link characters.
        assertFalse(parse(secondary).dedupeKey() == parse("+\$\$52001510X3HE").dedupeKey())
        assertEquals(parse(primary).dedupeKey(), parse("]C0$primary").dedupeKey())
        assertFalse(parse(primary).dedupeKey() == parse(concatenated).dedupeKey())
    }
}
