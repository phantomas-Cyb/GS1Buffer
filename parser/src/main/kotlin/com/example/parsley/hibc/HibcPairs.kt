package com.example.parsley.hibc

import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.hibc.HibcParser.KEY_LIC
import com.example.parsley.hibc.HibcParser.KEY_LINK
import com.example.parsley.hibc.HibcParser.KEY_PCN
import com.example.parsley.hibc.HibcParser.KEY_UM
import com.example.parsley.hibc.HibcParser.Structure

/**
 * Pairing of HIBC primary and secondary labels printed as two separate symbols (ANSI/HIBC 2.6
 * Appendix E1.3): the secondary's link character equals the primary's check character.
 *
 * Works on stored [ParsedCode]s (fields + raw data), so the same rules apply at scan time and
 * when old scans are migrated.
 */
object HibcPairs {

    private val PRIMARY_KEYS = setOf(KEY_LIC, KEY_PCN, KEY_UM)

    fun structure(code: ParsedCode): Structure? {
        if (code.standard != Standard.HIBC) return null
        return when {
            code.field(KEY_LINK) != null -> Structure.SECONDARY
            code.field(KEY_LIC) == null -> Structure.SECONDARY
            code.fields.all { it.key in PRIMARY_KEYS } -> Structure.PRIMARY
            else -> Structure.CONCATENATED
        }
    }

    /**
     * The check character of a valid standalone primary, i.e. the link character its secondary
     * must carry. Null for anything else, including a primary whose check character is wrong
     * (pairing on a misread character would join the wrong labels).
     */
    fun primaryLink(code: ParsedCode): Char? {
        if (structure(code) != Structure.PRIMARY) return null
        val lic = code.field(KEY_LIC)?.takeIf { it.valid }?.rawValue ?: return null
        val pcn = code.field(KEY_PCN)?.takeIf { it.valid }?.rawValue ?: return null
        val um = code.field(KEY_UM)?.takeIf { it.valid }?.rawValue ?: return null
        val expected = HibcParser.checkCharacter("+$lic$pcn$um") ?: return null
        // Stored raw data may still carry a scanner suffix; a trailing space is a real check character.
        val last = code.raw.trimEnd { it.isWhitespace() && it != ' ' }.lastOrNull()
        return expected.takeIf { it == last }
    }

    /** The link character of a standalone secondary. */
    fun secondaryLink(code: ParsedCode): Char? =
        if (structure(code) == Structure.SECONDARY) code.field(KEY_LINK)?.rawValue?.singleOrNull() else null

    fun isPair(primary: ParsedCode, secondary: ParsedCode): Boolean {
        val link = primaryLink(primary) ?: return false
        return link == secondaryLink(secondary)
    }

    /**
     * One code for a primary + secondary pair: the same fields a concatenated symbol would give
     * (the link character is dropped), so its [ParsedCode.dedupeKey] matches the concatenated
     * form of the same label.
     */
    fun combine(primary: ParsedCode, secondary: ParsedCode): ParsedCode = ParsedCode(
        standard = Standard.HIBC,
        raw = primary.raw + " " + secondary.raw,
        fields = primary.fields + secondary.fields.filter { it.key != KEY_LINK },
        ok = primary.ok && secondary.ok,
        warnings = primary.warnings + secondary.warnings,
    )
}
