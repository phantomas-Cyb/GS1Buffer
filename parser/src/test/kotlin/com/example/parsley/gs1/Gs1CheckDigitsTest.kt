package com.example.parsley.gs1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Gs1CheckDigitsTest {

    @Test
    fun mod10KnownGoodKeys() {
        // Hand-checked / well-known published vectors.
        listOf(
            "04049500217668",     // GTIN-14
            "340123450000000017", // SSCC
            "4012345000009",      // GLN
            "8594001234561",      // EAN-13
            "036000291452",       // UPC-A
            "96385074",           // EAN-8
            "00000000000000",
        ).forEach { assertTrue(it, Gs1CheckDigits.isValidMod10(it)) }
    }

    @Test
    fun mod10RejectsWrongDigitsAndGarbage() {
        listOf("04049500217669", "8594001234567", "4012345000008", "", "7", "0404950021766A")
            .forEach { assertFalse(it, Gs1CheckDigits.isValidMod10(it)) }
        assertEquals(8, Gs1CheckDigits.mod10CheckDigit("0404950021766"))
    }

    @Test
    fun checkPairVectorsFromGs1ReferenceLinter() {
        // From gs1-syntax-engine lint_csumalpha.c unit tests (Apache 2.0).
        listOf(
            "22", "!22", "!!22",
            "1987654Ad4X4bL5ttr2310c2K",
            "12345678901234567890123NT",
            "12345_ABCDEFGHIJKLMCP",
            "12345_NOPQRSTUVWXYZDN",
            "12345_abcdefghijklmN3",
            "12345_nopqrstuvwxyzP2",
            "12345_!\"%&'()*+,-./LC",
            "12345_0123456789:;<=>?62",
            "7907665Bm8v2AB",
            "97850l6KZm0yCD",
            "225803106GSpEF",
            "149512464PM+GH",
            "62577B8fRG7HJK",
            "515942070CYxLM",
            "390800494sP6NP",
            "386830132uO+QR",
            "53395376X1:nST",
            "957813138Sb6UV",
            "530790no0qOgWX",
            "62185314IvwmYZ",
            "23956qk1&dB!23",
            "794394895ic045",
            "57453Uq3qA<H67",
            "0881063PhHvY89",
            "00000!HV",
            "99999zzzzzzzzzzzzzzzzzzT2",
        ).forEach { assertTrue(it, Gs1CheckDigits.isValidCheckPair(it)) }
    }

    @Test
    fun checkPairRejects() {
        listOf("", "2", "33", "1987654Ad4X4bL5ttr2310cXK", "1987654Ad4X4bL5ttr2310c2X", "ab cd22")
            .forEach { assertFalse(it, Gs1CheckDigits.isValidCheckPair(it)) }
    }
}
