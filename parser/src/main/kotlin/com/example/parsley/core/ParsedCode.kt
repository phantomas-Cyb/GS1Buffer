package com.example.parsley.core

import com.example.parsley.hibc.HibcParser

/** Which standard a scanned code was read as. */
enum class Standard { GS1_ELEMENT_STRING, GS1_DIGITAL_LINK, HIBC, PLAIN }

/**
 * One data element of a parsed code.
 *
 * @property key GS1: the AI ("01", "17", "3103"); "?" for data that could not be assigned to an
 *   AI. HIBC: "LIC", "PCN", "UM", "LOT", "SERIAL", "EXP", "MFG", "QTY", "LINK", or the data
 *   identifier of an unknown supplemental field. Plain codes: "GTIN" (EAN/UPC with a valid
 *   structure) or "DATA".
 * @property rawValue exactly as encoded (never altered, never dropped).
 * @property displayValue formatted for people (ISO date, decimal weight, ...); null when the
 *   value could not be formatted (e.g. an impossible date).
 * @property valid false when the value breaks its standard (charset, length, check digit, date).
 * @property issue human-readable reason when [valid] is false.
 * @property title short name of the element, e.g. "USE BY or EXPIRY" (GS1 dictionary title).
 */
data class Field(
    val key: String,
    val rawValue: String,
    val displayValue: String? = rawValue,
    val valid: Boolean = true,
    val issue: String? = null,
    val title: String? = null,
)

/**
 * Result of parsing one scan. Nothing from the input is ever thrown away: anything that could
 * not be interpreted ends up in a [Field] with `valid = false` and/or in [warnings].
 *
 * @property raw the normalised data that was parsed (GS = ASCII 29, AIM identifier removed).
 * @property symbologyId AIM symbology identifier that was stripped from the input, e.g. "]d2".
 * @property ok every field is valid and nothing needed a warning.
 */
data class ParsedCode(
    val standard: Standard,
    val raw: String,
    val fields: List<Field>,
    val ok: Boolean,
    val warnings: List<String>,
    val symbologyId: String? = null,
) {
    fun field(key: String): Field? = fields.firstOrNull { it.key == key }

    private fun validRaw(key: String): String? = field(key)?.takeIf { it.valid }?.rawValue
    private fun validDisplay(key: String): String? = field(key)?.takeIf { it.valid }?.displayValue

    private val isGs1: Boolean
        get() = standard == Standard.GS1_ELEMENT_STRING || standard == Standard.GS1_DIGITAL_LINK
    private val isHibc: Boolean get() = standard == Standard.HIBC

    /** GTIN-14 (GS1 AI 01, or a plain EAN/UPC padded to 14 digits). Null if absent or invalid. */
    val gtin: String?
        get() = when {
            isGs1 -> validRaw("01")
            standard == Standard.PLAIN -> validDisplay("GTIN")
            else -> null
        }

    /**
     * HIBCC Universal Product Number: LIC + PCN + unit of measure, i.e. the primary data without
     * `+` and check character (ANSI/HIBC 2.6 §2.1.4). Null unless all three parts are valid.
     */
    val hibcUpn: String?
        get() {
            if (!isHibc) return null
            val lic = validRaw(HibcParser.KEY_LIC) ?: return null
            val pcn = validRaw(HibcParser.KEY_PCN) ?: return null
            val um = validRaw(HibcParser.KEY_UM) ?: return null
            return lic + pcn + um
        }

    /** [gtin], or the HIBC UPN for HIBC codes. */
    val productId: String? get() = gtin ?: hibcUpn

    val lot: String? get() = validRaw(if (isHibc) HibcParser.KEY_LOT else "10")
    val serial: String? get() = validRaw(if (isHibc) HibcParser.KEY_SERIAL else "21")

    /**
     * GS1: ISO date (yyyy-MM-dd) of AI 17. HIBC: ISO date, `yyyy-MM` for month-only dates, or
     * `yyyy-MM-dd HH:00 UTC` with an hour. Null if absent or invalid.
     */
    val expiry: String? get() = validDisplay(if (isHibc) HibcParser.KEY_EXP else "17")

    /** ISO date (yyyy-MM-dd) of GS1 AI 11 / HIBC `16D`, null if absent or invalid. */
    val mfgDate: String? get() = validDisplay(if (isHibc) HibcParser.KEY_MFG else "11")

    /**
     * Keys of the fields behind the non-null values of [productId], [lot], [serial], [expiry]
     * and [mfgDate], so a UI can list "everything else" without repeating them.
     */
    fun coreFieldKeys(): Set<String> = buildSet {
        when {
            gtin != null -> add(if (isGs1) "01" else "GTIN")
            hibcUpn != null -> addAll(listOf(HibcParser.KEY_LIC, HibcParser.KEY_PCN, HibcParser.KEY_UM))
        }
        if (lot != null) add(if (isHibc) HibcParser.KEY_LOT else "10")
        if (serial != null) add(if (isHibc) HibcParser.KEY_SERIAL else "21")
        if (expiry != null) add(if (isHibc) HibcParser.KEY_EXP else "17")
        if (mfgDate != null) add(if (isHibc) HibcParser.KEY_MFG else "11")
    }

    /** GS1: `(01)…(17)…` for every field, in symbol order. Other standards: [raw]. */
    fun humanReadable(): String =
        if (isGs1) {
            fields.joinToString("") { f -> if (f.key == "?") f.rawValue else "(${f.key})${f.rawValue}" }
        } else {
            raw
        }

    /**
     * Identity of the *label content*, used for duplicate detection. Independent of how the
     * scanner delivered it: AIM prefix, `[GS]` vs ASCII 29, `(AI)` notation and AI order do
     * not matter. GS1 and HIBC use every field (so two items that differ only in weight stay
     * distinct; an HIBC primary + secondary pair combined with `HibcPairs.combine` matches the
     * concatenated symbol of the same label); a plain EAN/UPC uses its GTIN-14; anything else
     * its data.
     */
    fun dedupeKey(): String = when (standard) {
        Standard.GS1_ELEMENT_STRING, Standard.GS1_DIGITAL_LINK, Standard.HIBC ->
            (if (isHibc) "HIBC" else "GS1") + SEP +
                fields.map { "${it.key}=${it.rawValue}" }.sorted().joinToString(SEP.toString())
        Standard.PLAIN -> field("GTIN")?.displayValue?.let { "GTIN$SEP$it" } ?: "PLAIN$SEP$raw"
    }

    private companion object {
        /** ASCII unit separator: cannot occur in GS1 data, so keys cannot collide by accident. */
        const val SEP = '\u001F'
    }
}
