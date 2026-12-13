package com.example.parsley.gs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Gs1DictionaryTest {

    private val dict = Gs1Dictionary.DEFAULT

    @Test
    fun vendoredDictionaryLoads() {
        // Every line parsed (a bad line throws); ranges like 3100-3105 are expanded.
        assertTrue("only ${dict.size} AIs", dict.size > 500)
        assertEquals("GTIN", dict.entry("01")!!.title)
        assertEquals("NET WEIGHT (kg)", dict.entry("3103")!!.title)
        assertEquals("INTERNAL", dict.entry("95")!!.title)
        assertNull(dict.entry("7099"))
    }

    @Test
    fun componentsAreParsed() {
        val gmn = dict.entry("8013")!!.components.single()
        assertEquals('X', gmn.type)
        assertEquals(1, gmn.minLength)
        assertEquals(25, gmn.maxLength)
        assertEquals(listOf("csumalpha", "gcppos1"), gmn.linters)

        val gdti = dict.entry("253")!!.components
        assertEquals(2, gdti.size)
        assertTrue(gdti[1].optional)
        assertNull(dict.entry("253")!!.fixedLength)

        assertEquals(10, dict.entry("7003")!!.fixedLength)
    }

    @Test
    fun aiLengthByPrefix() {
        assertEquals(2, dict.aiLength("01"))
        assertEquals(2, dict.aiLength("04")) // reserved, predefined length
        assertEquals(3, dict.aiLength("24"))
        assertEquals(3, dict.aiLength("41"))
        assertEquals(4, dict.aiLength("31"))
        assertEquals(4, dict.aiLength("70"))
        assertEquals(4, dict.aiLength("80"))
        assertNull(dict.aiLength("05"))
        assertNull(dict.aiLength("85"))
    }

    @Test
    fun hardcodedPredefinedTableAgreesWithDictionary() {
        Gs1Dictionary.PREDEFINED_LENGTH_PREFIXES.forEach { (prefix, lengths) ->
            val (aiLength, valueLength) = lengths
            for (n in 0 until 10_000) {
                val ai = n.toString().padStart(aiLength, '0')
                if (!ai.startsWith(prefix) || ai.length != aiLength) continue
                val e = dict.entry(ai) ?: continue
                assertTrue("$ai should be predefined-length", e.predefinedLength)
                assertEquals(ai, valueLength, e.fixedLength)
            }
        }
    }

    @Test
    fun badLineIsReported() {
        val e = runCatching { Gs1Dictionary.parse("01  *  Q14  # nonsense") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
        assertTrue(e!!.message!!.contains("line 1"))
    }
}
