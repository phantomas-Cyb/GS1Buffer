package com.example.parsley.hibc

import com.example.parsley.core.Field
import com.example.parsley.hibc.HibcParser.KEY_EXP
import com.example.parsley.hibc.HibcParser.KEY_LIC
import com.example.parsley.hibc.HibcParser.KEY_LINK
import com.example.parsley.hibc.HibcParser.KEY_LOT
import com.example.parsley.hibc.HibcParser.KEY_MFG
import com.example.parsley.hibc.HibcParser.KEY_PCN
import com.example.parsley.hibc.HibcParser.KEY_QTY
import com.example.parsley.hibc.HibcParser.KEY_SERIAL
import com.example.parsley.hibc.HibcParser.KEY_UM
import com.example.parsley.hibc.HibcParser.Structure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Vectors are copied from the standards, never generated with this code:
 * - "2.6 §x": ANSI/HIBC 2.6-2016 (check characters printed in the standard).
 * - "2.5 E1.1": ANSI/HIBC 2.5-2015 Appendix E1.1 (quantity flags, check characters printed).
 * - "F1": Appendix F Table F1. Its link 'L' and check 'C' are placeholders ("the Check
 *   Character 'C' has not been calculated"), so those tests check the structure only.
 */
class HibcParserTest {

    private val today = LocalDate.of(2026, 12, 14)

    private fun parse(s: String) = HibcParser.parse(s, today)

    /** key -> display value (raw value for fields whose display equals raw). */
    private fun HibcParser.Result.summary(): Map<String, String?> =
        fields.associate { it.key to it.displayValue }

    private fun HibcParser.Result.field(key: String): Field = fields.single { it.key == key }

    private fun assertOk(r: HibcParser.Result) {
        assertTrue("warnings: ${r.warnings}", r.ok)
        assertTrue(r.checkOk)
    }

    // ---------- Check character (Appendix B) ----------

    @Test
    fun checkCharacterExampleFromAppendixB() {
        // "+ A 1 2 3 B J C 5 D 6 E 7 1": sum 145, 145 mod 43 = 16 = 'G'.
        assertEquals('G', HibcParser.checkCharacter("+A123BJC5D6E71"))
        assertNull(HibcParser.checkCharacter("+a123")) // lowercase is not in Table B1
    }

    // ---------- Primary ----------

    @Test
    fun primary() { // 2.6 §4.3.1 / Appendix B
        val r = parse("+A123BJC5D6E71G")
        assertOk(r)
        assertEquals(Structure.PRIMARY, r.structure)
        assertEquals(mapOf(KEY_LIC to "A123", KEY_PCN to "BJC5D6E7", KEY_UM to "1"), r.summary())
    }

    @Test
    fun primaryWithLongProductNumber() { // 2.6 Appendix C.3
        val r = parse("+H123ABC01234567890D")
        assertOk(r)
        assertEquals("H123", r.field(KEY_LIC).rawValue)
        assertEquals("ABC0123456789", r.field(KEY_PCN).rawValue)
        assertEquals("0 (unit of use)", r.field(KEY_UM).displayValue)
    }

    @Test
    fun wrongCheckCharacterKeepsTheFields() {
        val r = parse("+A123BJC5D6E71H")
        assertFalse(r.checkOk)
        assertFalse(r.ok)
        assertTrue(r.wellFormed)
        assertEquals("Check character mismatch: expected 'G', found 'H'", r.warnings.single())
    }

    @Test
    fun primaryFieldRules() {
        // A digit after '+' means a secondary (Table 2 Note 1), so LIC rules are tested with '.'.
        assertFalse(parse("+A1.3BJC1C").field(KEY_LIC).valid)
        val tooLong = parse("+A123" + "P".repeat(19) + "1C")
        assertFalse(tooLong.field(KEY_PCN).valid)
        assertTrue(parse("+A123B1C").wellFormed)  // shortest primary: 1-character PCN
        assertFalse(parse("+A1231C").wellFormed)  // too short for LIC + PCN + U/M
    }

    // ---------- Secondary (standalone, with link character) ----------

    @Test
    fun secondaryLinkedToThePrimaryExample() { // 2.6 §4.3.2: link G, check D
        val r = parse("+\$\$52001510X3GD")
        assertOk(r)
        assertEquals(Structure.SECONDARY, r.structure)
        assertEquals(
            mapOf(KEY_EXP to "2020-01-15", KEY_LOT to "10X3", KEY_LINK to "G"),
            r.summary(),
        )
    }

    @Test
    fun lotOnly() { // 2.6 / 2.5 Appendix E1.1
        val r = parse("+\$A1234GU")
        assertOk(r)
        assertEquals(mapOf(KEY_LOT to "A1234", KEY_LINK to "G"), r.summary())
    }

    @Test
    fun legacyJulianDate() { // 2.5 E1.1: "Date is 12/31/04"
        val r = parse("+04366GX")
        assertOk(r)
        assertEquals(mapOf(KEY_EXP to "2004-12-31", KEY_LINK to "G"), r.summary())
    }

    @Test
    fun monthYearDateWithLotAndSlashCheck() { // 2.5 E1.1: "Date is 9/05 and Lot # is A1234", check '/'
        val r = parse("+\$\$0905A1234G/")
        assertOk(r)
        assertEquals(mapOf(KEY_EXP to "2005-09", KEY_LOT to "A1234", KEY_LINK to "G"), r.summary())
    }

    @Test
    fun legacyQuantityFlags() { // 2.5 E1.1
        val q72 = parse("+\$\$872404121523G2") // quantity 72, 12/15/04 23:00 GMT
        assertOk(q72)
        assertEquals(
            mapOf(KEY_QTY to "72", KEY_EXP to "2004-12-15 23:00 UTC", KEY_LINK to "G"),
            q72.summary(),
        )

        val q1440 = parse("+\$\$9014407A1234G8") // quantity 1440, lot A1234
        assertOk(q1440)
        assertEquals("01440", q1440.field(KEY_QTY).rawValue)
        assertEquals(mapOf(KEY_QTY to "1440", KEY_LOT to "A1234", KEY_LINK to "G"), q1440.summary())

        val q48 = parse("+\$\$848GQ") // quantity only
        assertOk(q48)
        assertEquals(mapOf(KEY_QTY to "48", KEY_LINK to "G"), q48.summary())
    }

    // ---------- Table F1: every secondary format (structure only) ----------

    @Test
    fun tableF1LotFormats() {
        val expected = mapOf(
            "+05271LC" to mapOf(KEY_EXP to "2005-09-28"),
            "+\$3C001LC" to mapOf(KEY_LOT to "3C001"),
            "+\$\$09053C001LC" to mapOf(KEY_EXP to "2005-09", KEY_LOT to "3C001"),
            "+\$\$20928053C001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_LOT to "3C001"),
            "+\$\$30509283C001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_LOT to "3C001"),
            "+\$\$4050928223C001LC" to mapOf(KEY_EXP to "2005-09-28 22:00 UTC", KEY_LOT to "3C001"),
            "+\$\$5052713C001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_LOT to "3C001"),
            "+\$\$605271223C001LC" to mapOf(KEY_EXP to "2005-09-28 22:00 UTC", KEY_LOT to "3C001"),
            "+\$\$73C001LC" to mapOf(KEY_LOT to "3C001"),
        )
        assertTableRows(expected)
    }

    @Test
    fun tableF1SerialFormats() {
        // The serial rows of the standard encode hour 20, the lot rows hour 22.
        val expected = mapOf(
            "+\$+0001LC" to mapOf(KEY_SERIAL to "0001"),
            "+\$\$+09050001LC" to mapOf(KEY_EXP to "2005-09", KEY_SERIAL to "0001"),
            "+\$\$+20928050001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_SERIAL to "0001"),
            "+\$\$+30509280001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_SERIAL to "0001"),
            "+\$\$+4050928200001LC" to mapOf(KEY_EXP to "2005-09-28 20:00 UTC", KEY_SERIAL to "0001"),
            "+\$\$+5052710001LC" to mapOf(KEY_EXP to "2005-09-28", KEY_SERIAL to "0001"),
            "+\$\$+605271200001LC" to mapOf(KEY_EXP to "2005-09-28 20:00 UTC", KEY_SERIAL to "0001"),
            "+\$\$+70001LC" to mapOf(KEY_SERIAL to "0001"),
        )
        assertTableRows(expected)
    }

    @Test
    fun tableF1QuantityFormatsOf25() {
        val expected = mapOf(
            "+\$\$82409053C001LC" to mapOf(KEY_QTY to "24", KEY_EXP to "2005-09", KEY_LOT to "3C001"),
            "+\$\$8244050928223C001LC" to mapOf(KEY_QTY to "24", KEY_EXP to "2005-09-28 22:00 UTC", KEY_LOT to "3C001"),
            "+\$\$82473C001LC" to mapOf(KEY_QTY to "24", KEY_LOT to "3C001"),
            "+\$\$824LC" to mapOf(KEY_QTY to "24"),
            "+\$\$90010009053C001LC" to mapOf(KEY_QTY to "100", KEY_EXP to "2005-09", KEY_LOT to "3C001"),
            "+\$\$9001005052713C001LC" to mapOf(KEY_QTY to "100", KEY_EXP to "2005-09-28", KEY_LOT to "3C001"),
            "+\$\$900100LC" to mapOf(KEY_QTY to "100"),
        )
        assertTableRows(expected)
    }

    private fun assertTableRows(expected: Map<String, Map<String, String>>) {
        for ((data, fields) in expected) {
            val r = parse(data)
            assertEquals(data, Structure.SECONDARY, r.structure)
            assertTrue("$data: ${r.fields}", r.wellFormed)
            assertEquals(data, fields + (KEY_LINK to "L"), r.summary())
        }
    }

    // ---------- Concatenated + supplemental data ----------

    @Test
    fun concatenated() { // 2.6 §2.2.1.1 and §4.3.3
        val r = parse("+A99912345/\$\$52001510X33")
        assertOk(r)
        assertEquals(Structure.CONCATENATED, r.structure)
        assertEquals(
            mapOf(KEY_LIC to "A999", KEY_PCN to "1234", KEY_UM to "5", KEY_EXP to "2020-01-15", KEY_LOT to "10X3"),
            r.summary(),
        )

        val r2 = parse("+A123BJC5D6E71/\$\$52001510X3C")
        assertOk(r2)
        assertEquals("BJC5D6E7", r2.field(KEY_PCN).rawValue)
        assertEquals("10X3", r2.field(KEY_LOT).rawValue)
    }

    @Test
    fun supplementalManufactureDateAndSerial() { // 2.6 §2.3.2.2
        val r = parse("+A99912345/\$\$52001510X3/16D20111212/S77DEFG457")
        assertOk(r)
        assertEquals("2011-12-12", r.field(KEY_MFG).displayValue)
        assertEquals("77DEFG45", r.field(KEY_SERIAL).rawValue)
        assertEquals("10X3", r.field(KEY_LOT).rawValue)
    }

    @Test
    fun supplementalExpiryDate() { // 2.6 §2.3.2.3
        val r = parse("+A99912345/\$10X3/16D20111231/14D202001313")
        assertOk(r)
        assertEquals(
            mapOf(
                KEY_LIC to "A999", KEY_PCN to "1234", KEY_UM to "5", KEY_LOT to "10X3",
                KEY_MFG to "2011-12-31", KEY_EXP to "2020-01-31",
            ),
            r.summary(),
        )
    }

    @Test
    fun supplementalQuantity() { // 2.6 §2.3.2.4
        val r = parse("+A99912349/\$10X3/16D20111231/14D20200131/Q500Z")
        assertOk(r)
        assertEquals("500", r.field(KEY_QTY).displayValue)
        assertEquals("9 (variable quantity)", r.field(KEY_UM).displayValue)
    }

    @Test
    fun unknownSupplementalIdentifierIsKeptWithWarning() {
        val r = parse("+A99912345/\$10X3/1TABCX") // 'X' is not the right check character
        val f = r.field("1T")
        assertEquals("ABC", f.rawValue)
        assertTrue(f.valid)
        assertTrue(r.warnings.any { "\"1T\"" in it })
    }

    // ---------- Invalid values are kept and flagged ----------

    @Test
    fun invalidDatesAndLotsAreFlagged() {
        val badMonth = parse("+\$\$3051340ABCLC")
        assertFalse(badMonth.field(KEY_EXP).valid)
        assertNull(badMonth.field(KEY_EXP).displayValue)
        assertEquals("ABC", badMonth.field(KEY_LOT).rawValue)

        assertFalse(parse("+05366LC").field(KEY_EXP).valid) // 2005 has no day 366
        assertTrue(parse("+04366LC").field(KEY_EXP).valid)  // 2004 does

        val longLot = parse("+\$" + "A".repeat(19) + "LC")
        assertFalse(longLot.field(KEY_LOT).valid)
        assertTrue(longLot.warnings.any { it.startsWith("($KEY_LOT)") })

        val unknownFlag = parse("+\$\$X12LC")
        assertFalse(unknownFlag.wellFormed)
    }

    @Test
    fun charactersOutsideTheHibcSetAreReported() {
        val r = parse("+A123bjc5D6E71G")
        assertFalse(r.checkOk)
        assertTrue(r.warnings.first().contains("'b'"))
        assertFalse(r.field(KEY_PCN).valid)
    }

    @Test
    fun neverThrowsOnOddInput() {
        listOf("+", "+$", "+\$\$", "+\$\$+", "+\$\$8", "+\$\$91", "+A", "+A/", "+A123/", "+\$\$5/", "+//", "+A123B1/\$/").forEach {
            parse(it) // must not throw
        }
    }
}
