package com.example.parsley.gs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class Gs1ElementStringParserTest {

    private val today = LocalDate.of(2026, 12, 13)
    private val gs = Gs1ElementStringParser.GS
    private val parser = Gs1ElementStringParser()
    private fun parse(s: String) = parser.parse(s, today)

    @Test
    fun everyPredefinedLengthAiNeedsNoSeparator() {
        val dict = Gs1Dictionary.DEFAULT
        var checked = 0
        for (n in 0 until 10_000) {
            for (width in 2..4) {
                val ai = n.toString().padStart(width, '0')
                if (ai.length != width) continue
                val e = dict.entry(ai) ?: continue
                if (!e.predefinedLength) continue
                val len = e.fixedLength!!
                val r = parse(ai + "0".repeat(len) + "10ABC")
                assertEquals(ai, "0".repeat(len), r.fields[0].rawValue)
                assertEquals(ai, "ABC", r.fields[1].rawValue)
                assertEquals(ai, 2, r.fields.size)
                checked++
            }
        }
        assertTrue("checked $checked", checked > 100)
    }

    @Test
    fun variableFieldRunsToGsOrEnd() {
        val r = parse("10ABC$gs" + "21XYZ")
        assertEquals(listOf("10" to "ABC", "21" to "XYZ"), r.fields.map { it.key to it.rawValue })
        assertTrue(r.ok)
    }

    @Test
    fun consecutiveAndTrailingSeparatorsAreHarmless() {
        val r = parse("$gs$gs" + "10ABC$gs$gs" + "21XYZ$gs")
        assertEquals(2, r.fields.size)
        assertTrue(r.ok)
    }

    @Test
    fun checkDigitKeys() {
        assertTrue(parse("00340123450000000017").ok)
        assertTrue(parse("4144012345000009").ok)
        val bad = parse("4144012345000008")
        assertEquals("Invalid check digit", bad.fields.single().issue)
        assertEquals("4012345000008", bad.fields.single().displayValue) // non-date: raw stays visible
    }

    @Test
    fun alphanumericCheckPair() {
        assertTrue(parse("8013" + "1987654Ad4X4bL5ttr2310c2K").ok)
        val bad = parse("8013" + "1987654Ad4X4bL5ttr2310cXK").fields.single()
        assertEquals("Invalid check character pair", bad.issue)
    }

    @Test
    fun impliedDecimals() {
        assertEquals("1.250", parse("3103001250").fields.single().displayValue)
        assertEquals("1250", parse("3100001250").fields.single().displayValue)
        assertEquals("0.00125", parse("3105000125").fields.single().displayValue)
        assertEquals("19.99", parse("39221999").fields.single().displayValue)
        assertEquals("978 19.99", parse("39329781999").fields.single().displayValue)
    }

    @Test
    fun unallocatedAiWithKnownPrefixIsKeptAndSkipped() {
        // 3106 lies in the predefined-length prefix 31: 6 digits, no GS needed.
        val r = parse("3106001250" + "10ABC")
        assertEquals("3106", r.fields[0].key)
        assertFalse(r.fields[0].valid)
        assertEquals("ABC", r.fields[1].rawValue)
    }

    @Test
    fun dateTimeAndMultiDateDisplay() {
        assertEquals("2026-12-13 14:30", parse("80082612131430").fields.single().displayValue)
        assertEquals("2026-12-13 14:30:05", parse("8008261213143005").fields.single().displayValue)
        assertEquals("2026-12-01 2026-12-05", parse("7007261201261205").fields.single().displayValue)
        assertEquals("2026-12-01", parse("7007261201").fields.single().displayValue)
        assertFalse(parse("70032612132460").ok) // 24:60 is not a time
    }

    @Test
    fun charsetAndLengthAreEnforced() {
        val badChar = parse("10AB#CD").fields.single()
        assertEquals("Invalid character '#'", badChar.issue)
        val control = parse("10AB\u0007").fields.single()
        assertEquals("Invalid character '\\u0007'", control.issue)
        val tooLong = parse("4221234").fields.single() // ORIGIN is exactly N3
        assertTrue(tooLong.issue!!.startsWith("Too long"))
        val tooShort = parse("0112345").fields.single()
        assertTrue(tooShort.issue!!.startsWith("Too short"))
        val empty = parse("10$gs" + "21X").fields.first()
        assertEquals("Empty value", empty.issue)
    }

    @Test
    fun parenthesisedValueMayContainParenthesis() {
        val r = parse("(10)AB(C(17)300901")
        assertEquals("AB(C", r.fields[0].rawValue)
        assertEquals("2030-09-01", r.fields[1].displayValue)
        assertTrue(r.ok)
    }

    @Test
    fun parenthesisedPredefinedAiIsCutByLength() {
        // GS1 says predefined-length values are cut by length, even before a '('.
        val r = parse("(01)04049500217668(17)300901")
        assertEquals("04049500217668", r.fields[0].rawValue)
        assertEquals("300901", r.fields[1].rawValue)
    }

    @Test
    fun truncatedAiAtEnd() {
        val r = parse("10ABC$gs" + "7")
        assertEquals("?", r.fields.last().key)
        assertTrue(r.hasUnassignedData)
        assertFalse(r.ok)
    }

    @Test
    fun invalidDateHasNoDisplayValue() {
        val f = parse("17261332").fields.single()
        assertFalse(f.valid)
        assertNull(f.displayValue)
        assertEquals("261332", f.rawValue)
    }
}
