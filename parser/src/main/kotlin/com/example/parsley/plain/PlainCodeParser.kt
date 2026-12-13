package com.example.parsley.plain

import com.example.parsley.core.Field
import com.example.parsley.gs1.Gs1CheckDigits

/**
 * Codes without GS1/HIBC semantics. EAN-8, UPC-A, EAN-13 and GTIN-14 (ITF-14) are recognised by
 * their length and mod-10 check digit and exposed as a GTIN-14; anything else is kept as DATA.
 */
object PlainCodeParser {

    const val KEY_GTIN = "GTIN"
    const val KEY_DATA = "DATA"

    private val RETAIL_TITLES = mapOf(8 to "EAN-8", 12 to "UPC-A", 13 to "EAN-13", 14 to "GTIN-14")

    /** True for 8/12/13/14 digits with a correct check digit. */
    fun looksLikeRetailCode(data: String): Boolean =
        data.length in RETAIL_TITLES && Gs1CheckDigits.isValidMod10(data)

    /**
     * @param retailHint the scanner said this is an EAN/UPC symbol. Then a wrong check digit is
     *   reported as an invalid GTIN instead of silently falling back to DATA.
     */
    fun parse(data: String, retailHint: Boolean): List<Field> {
        val isDigits = data.isNotEmpty() && data.all { it in '0'..'9' }
        val title = RETAIL_TITLES[data.length]
        if (isDigits && title != null) {
            val checkOk = Gs1CheckDigits.isValidMod10(data)
            if (checkOk || retailHint) {
                return listOf(
                    Field(
                        key = KEY_GTIN,
                        rawValue = data,
                        displayValue = data.padStart(14, '0'),
                        valid = checkOk,
                        issue = if (checkOk) null else "Invalid check digit",
                        title = title,
                    ),
                )
            }
        }
        return listOf(Field(KEY_DATA, data, data))
    }
}
