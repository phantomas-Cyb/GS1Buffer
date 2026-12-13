package com.example.parsley.gs1

import com.example.parsley.CodeRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class Gs1DatesTest {

    private val today = LocalDate.of(2026, 12, 13)
    private val gs = CodeRouter.GS

    private fun parse(raw: String) = CodeRouter.route(raw, null, today)
    private fun yymmd0(s: String) = Gs1Dates.parseYymmdd(s, today, allowDayZero = true)?.toString()

    @Test
    fun helpScreenExampleStillParses() {
        val r = parse("010404950021766810502537158[GS]1730090111250910")
        assertEquals("04049500217668", r.productId)
        assertEquals("502537158", r.lot)
        assertEquals("2030-09-01", r.expiry)
        assertEquals("2025-09-10", r.mfgDate)
        assertEquals(4, r.fields.size)
        assertTrue(r.ok)
    }

    // ---------- GS1 century window: 49 years back, 50 years ahead (GenSpecs §7.12) ----------

    @Test
    fun centuryWindowRelativeToToday() {
        // Replaces the old fixed 2049 pivot (was a KNOWN ISSUE).
        assertEquals(2076, Gs1Dates.resolveYear(76, today)) // +50 years
        assertEquals(1977, Gs1Dates.resolveYear(77, today)) // -49 years
        assertEquals(2049, Gs1Dates.resolveYear(49, today))
        assertEquals(2050, Gs1Dates.resolveYear(50, today)) // old pivot said 1950
        assertEquals(2000, Gs1Dates.resolveYear(0, today))
        assertEquals(2026, Gs1Dates.resolveYear(26, today))
    }

    @Test
    fun centuryWindowWrapsForward() {
        val in2080 = LocalDate.of(2080, 6, 1)
        assertEquals(2130, Gs1Dates.resolveYear(30, in2080)) // +50
        assertEquals(2031, Gs1Dates.resolveYear(31, in2080)) // -49
        assertEquals(2099, Gs1Dates.resolveYear(99, in2080))
    }

    // ---------- Day 00 ----------

    @Test
    fun dayZeroMeansLastDayOfMonth() {
        assertEquals("2030-09-30", yymmd0("300900"))
        assertEquals("2028-02-29", yymmd0("280200")) // leap year
        assertEquals("2027-02-28", yymmd0("270200"))
        assertEquals("2026-12-31", yymmd0("261200"))
    }

    @Test
    fun dayZeroOnlyWhereTheDictionaryAllowsIt() {
        // 7006 (first freeze date) is "yymmdd": day 00 is invalid there, unlike 17 ("yymmd0").
        val r = parse("01" + "04049500217668" + "7006261200")
        assertFalse(r.field("7006")!!.valid)
        assertEquals("Invalid date", r.field("7006")!!.issue)
    }

    @Test
    fun expiryWithDayZeroIsParsed() {
        val r = parse("0104049500217668" + "17300900" + "10ABC")
        assertEquals("2030-09-30", r.expiry)
        assertEquals("ABC", r.lot)
        assertTrue(r.ok)
    }

    @Test
    fun mfgWithDayZeroIsParsedInParenthesisedInput() {
        val r = parse("(01)04049500217668(11)250600(17)300900(10)L1")
        assertEquals("2025-06-30", r.mfgDate)
        assertEquals("2030-09-30", r.expiry)
        assertEquals("L1", r.lot)
    }

    @Test
    fun invalidDatesReturnNull() {
        assertNull(yymmd0("301399")) // month 13
        assertNull(yymmd0("301300")) // month 13, day 00
        assertNull(yymmd0("300000")) // month 00
        assertNull(yymmd0("270229")) // not a leap year
        assertNull(yymmd0("3009"))
        assertNull(yymmd0("30AB01"))
        assertNull(Gs1Dates.parseYymmdd("261200", today, allowDayZero = false))
        assertEquals("2024-02-29", Gs1Dates.parseYyyymmdd("20240229", allowDayZero = false).toString())
        assertNull(Gs1Dates.parseYyyymmdd("20230229", allowDayZero = false))
    }

    @Test
    fun invalidExpiryKeepsRawValue() {
        val r = parse("0104049500217668" + "17301399" + "10ABC")
        assertNull(r.expiry)
        val f = r.field("17")!!
        assertEquals("301399", f.rawValue)
        assertNull(f.displayValue)
        assertFalse(f.valid)
        assertEquals("ABC", r.lot)
    }

    @Test
    fun invalidMfgKeepsRawValue() {
        val r = parse("(01)04049500217668(11)251340")
        assertNull(r.mfgDate)
        assertEquals("251340", r.field("11")!!.rawValue)
    }

    @Test
    fun invalidGtinCharacterKeepsRawValue() {
        val r = parse("(01)0404950021766A(10)LOT")
        assertNull(r.productId)
        assertEquals("0404950021766A", r.field("01")!!.rawValue)
        assertEquals("LOT", r.lot)
    }

    @Test
    fun serialAndExpiryAfterGs() {
        val r = parse("0104049500217668" + "21SN1" + gs + "17300901")
        assertEquals("SN1", r.serial)
        assertEquals("2030-09-01", r.expiry)
        assertTrue(r.ok)
    }
}
