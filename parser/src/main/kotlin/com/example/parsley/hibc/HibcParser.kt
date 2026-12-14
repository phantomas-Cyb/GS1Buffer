package com.example.parsley.hibc

import com.example.parsley.core.Field
import com.example.parsley.gs1.Gs1Dates
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Year
import java.util.Locale

/**
 * HIBC LIC Supplier Labeling data structures, per ANSI/HIBC 2.6-2016 (sections 2.1–2.3,
 * Appendices B, E, F). The quantity flags `$$8` / `$$9` that 2.6 moved to supplemental data are
 * still read as defined in ANSI/HIBC 2.5-2015 (Appendix H: existing labels remain valid).
 *
 * - Primary: `+` LIC(4, first alphabetic) PCN(1–18, A–Z 0–9) U/M(0–9) check.
 * - Secondary: `+` data [`/`supplemental…] link check. The link is the primary's check character.
 * - Concatenated: primary without its check, `/`, secondary without `+` and link,
 *   [`/`supplemental…], one check character over the whole string.
 *
 * The check and link characters are not data; they are validated, not stored as values
 * (a standalone secondary keeps its link as [KEY_LINK] so it can be paired with its primary).
 * Never throws; anything it cannot interpret becomes an invalid field.
 */
object HibcParser {

    const val KEY_LIC = "LIC"
    const val KEY_PCN = "PCN"
    const val KEY_UM = "UM"
    const val KEY_LOT = "LOT"
    const val KEY_SERIAL = "SERIAL"
    const val KEY_EXP = "EXP"
    const val KEY_MFG = "MFG"
    const val KEY_QTY = "QTY"
    const val KEY_LINK = "LINK"
    const val UNASSIGNED = "?"

    /** Table B1: value of each character = its index. */
    private const val CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%"
    private const val MAX_ID_LENGTH = 18

    private val TITLES = mapOf(
        KEY_LIC to "Labeler ID (LIC)",
        KEY_PCN to "Product/catalog number",
        KEY_UM to "Unit of measure",
        KEY_LOT to "Lot/batch",
        KEY_SERIAL to "Serial number",
        KEY_EXP to "Expiry",
        KEY_MFG to "Manufacture date",
        KEY_QTY to "Quantity",
        KEY_LINK to "Link character",
    )

    /** ANSI MH10.8.2 data identifier: up to 3 digits followed by one letter. */
    private val DATA_IDENTIFIER = Regex("""^(\d{0,3}[A-Z])(.*)$""")

    enum class Structure { PRIMARY, SECONDARY, CONCATENATED }

    data class Result(
        val structure: Structure,
        val fields: List<Field>,
        val warnings: List<String>,
        /** The mod 43 check character matches. */
        val checkOk: Boolean,
    ) {
        /** Every field could be read and is valid (says nothing about the check character). */
        val wellFormed: Boolean get() = fields.isNotEmpty() && fields.all { it.valid }
        val ok: Boolean get() = checkOk && wellFormed && warnings.isEmpty()
    }

    /** `+` followed by a letter (primary), a digit or `$` (secondary) — Table 2, Note 1. */
    fun looksLikeHibc(data: String): Boolean =
        data.length >= 2 && data[0] == '+' && (data[1] in 'A'..'Z' || data[1] in '0'..'9' || data[1] == '$')

    /** Mod 43 check character over [data] (Appendix B.2), or null if a character is not in Table B1. */
    fun checkCharacter(data: String): Char? {
        var sum = 0
        for (c in data) {
            val v = CHARSET.indexOf(c)
            if (v < 0) return null
            sum += v
        }
        return CHARSET[sum % 43]
    }

    fun title(key: String): String? =
        TITLES[key] ?: if (key != UNASSIGNED && DATA_IDENTIFIER.matches(key)) "Data identifier $key" else null

    /**
     * @param data the symbol's data starting with `+` (no `*` start/stop), check character last.
     * @param reference "today" for 2-digit years. HIBC does not define a century rule; the GS1
     *   window (49 years back, 50 ahead) is used.
     */
    fun parse(data: String, reference: LocalDate): Result {
        val fields = ArrayList<Field>()
        val warnings = ArrayList<String>()

        val foreign = data.firstOrNull { CHARSET.indexOf(it) < 0 }
        val checkOk = when {
            foreign != null -> {
                warnings += "Character ${show(foreign)} is not allowed in HIBC data"
                false
            }
            data.length < 3 -> false
            else -> {
                val expected = checkCharacter(data.dropLast(1))!!
                (expected == data.last()).also {
                    if (!it) warnings += "Check character mismatch: expected ${show(expected)}, found ${show(data.last())}"
                }
            }
        }

        val body = if (data.length >= 2) data.substring(1, data.length - 1) else ""
        val structure: Structure
        if (data.length >= 2 && data[1] in 'A'..'Z') {
            val parts = body.split('/')
            parsePrimary(parts[0], fields)
            if (parts.size > 1) {
                structure = Structure.CONCATENATED
                parseSecondary(parts[1], fields, reference)
                parts.drop(2).forEach { parseSupplemental(it, fields, warnings) }
            } else {
                structure = Structure.PRIMARY
            }
        } else {
            structure = Structure.SECONDARY
            if (body.length < 2) {
                fields += invalid(UNASSIGNED, body, "Secondary data too short")
            } else {
                // The link character comes last, before the check; it may itself be '/' or '$'.
                val link = body.last()
                val parts = body.dropLast(1).split('/')
                parseSecondary(parts[0], fields, reference)
                parts.drop(1).forEach { parseSupplemental(it, fields, warnings) }
                fields += Field(KEY_LINK, link.toString(), if (link == ' ') "space" else link.toString(), title = title(KEY_LINK))
            }
        }

        fields.filter { !it.valid }.forEach { warnings += "(${it.key}) ${it.issue}" }
        return Result(structure, fields, warnings, checkOk)
    }

    // --- primary ---------------------------------------------------------------------------

    private fun parsePrimary(p: String, fields: MutableList<Field>) {
        if (p.length < 6) {
            fields += invalid(UNASSIGNED, p, "Primary data too short (needs LIC, product number and unit of measure)")
            return
        }
        val lic = p.take(4)
        val pcn = p.substring(4, p.length - 1)
        val um = p.last()
        fields += checked(
            KEY_LIC, lic,
            lic[0] in 'A'..'Z' && lic.all(::isAlnum), "Must be 4 letters/digits starting with a letter",
        )
        fields += checked(
            KEY_PCN, pcn,
            pcn.length <= MAX_ID_LENGTH && pcn.all(::isAlnum), "Must be 1–18 characters A–Z, 0–9",
        )
        val umDisplay = when (um) {
            '0' -> "0 (unit of use)"
            '9' -> "9 (variable quantity)"
            else -> um.toString()
        }
        fields += if (um in '0'..'9') Field(KEY_UM, um.toString(), umDisplay, title = title(KEY_UM))
        else invalid(KEY_UM, um.toString(), "Must be a digit 0–9")
    }

    // --- secondary -------------------------------------------------------------------------

    private fun parseSecondary(s: String, fields: MutableList<Field>, reference: LocalDate) {
        when {
            s.isEmpty() -> fields += invalid(UNASSIGNED, s, "Secondary data is empty")
            // Legacy: 5-digit Julian date, optionally followed by a lot (Table 2 Note 2).
            s[0] in '0'..'9' -> {
                fields += expiry(s.take(5), DateFormat.YYJJJ, reference)
                identifier(KEY_LOT, s.drop(5), allowEmpty = true, fields)
            }
            s.startsWith("$$+") -> flagged(s.drop(3), KEY_SERIAL, fields, reference)
            s.startsWith("$$") -> flagged(s.drop(2), KEY_LOT, fields, reference)
            s.startsWith("$+") -> identifier(KEY_SERIAL, s.drop(2), allowEmpty = false, fields)
            s.startsWith("$") -> identifier(KEY_LOT, s.drop(1), allowEmpty = false, fields)
            else -> fields += invalid(UNASSIGNED, s, "Unknown secondary data format")
        }
    }

    /** After `$$` / `$$+`: [quantity flag 8|9 + quantity] date-format flag, date, lot/serial. */
    private fun flagged(r: String, idKey: String, fields: MutableList<Field>, reference: LocalDate) {
        var rest = r
        if (rest.isEmpty()) {
            fields += invalid(UNASSIGNED, rest, "Missing date format flag")
            return
        }
        if (rest[0] == '8' || rest[0] == '9') { // ANSI/HIBC 2.5: 2- or 5-digit quantity
            val n = if (rest[0] == '8') 2 else 5
            val q = rest.drop(1).take(n)
            fields += quantity(q, exactLength = n)
            rest = rest.drop(1 + n)
            if (rest.isEmpty()) return
            if (rest[0] !in '0'..'7') {
                fields += invalid(UNASSIGNED, rest, "Unknown date format flag ${show(rest[0])}")
                return
            }
        }
        val format = when (rest[0]) {
            '0', '1' -> DateFormat.MMYY
            '2' -> DateFormat.MMDDYY
            '3' -> DateFormat.YYMMDD
            '4' -> DateFormat.YYMMDDHH
            '5' -> DateFormat.YYJJJ
            '6' -> DateFormat.YYJJJHH
            '7' -> null
            else -> {
                fields += invalid(UNASSIGNED, rest, "Unknown date format flag ${show(rest[0])}")
                return
            }
        }
        if (format != null) {
            // For MMYY the flag digit is the first digit of the month.
            val start = if (format == DateFormat.MMYY) 0 else 1
            fields += expiry(rest.substring(start).take(format.length), format, reference)
            rest = rest.substring(start).drop(format.length)
        } else {
            rest = rest.drop(1)
        }
        identifier(idKey, rest, allowEmpty = true, fields)
    }

    /** Lot/batch or serial: up to 18 of A–Z, 0–9, '-', '.' (sections 2.2.1, 3.0). */
    private fun identifier(key: String, value: String, allowEmpty: Boolean, fields: MutableList<Field>) {
        if (value.isEmpty()) {
            if (!allowEmpty) fields += invalid(key, value, "Empty")
            return
        }
        fields += when {
            value.length > MAX_ID_LENGTH -> invalid(key, value, "More than $MAX_ID_LENGTH characters")
            !value.all { isAlnum(it) || it == '-' || it == '.' } -> invalid(key, value, "Only A–Z, 0–9, '-' and '.' are allowed")
            else -> Field(key, value, title = title(key))
        }
    }

    // --- supplemental (section 2.3) -------------------------------------------------------

    private fun parseSupplemental(
        segment: String,
        fields: MutableList<Field>,
        warnings: MutableList<String>,
    ) {
        val m = DATA_IDENTIFIER.find(segment)
        if (m == null) {
            fields += invalid(UNASSIGNED, segment, "Supplemental data without a data identifier")
            return
        }
        val (di, value) = m.destructured
        when (di) {
            "S" -> identifier(KEY_SERIAL, value, allowEmpty = false, fields)
            "16D" -> fields += fullDate(KEY_MFG, value)
            "14D" -> fields += fullDate(KEY_EXP, value)
            "Q" -> fields += quantity(value, exactLength = null)
            else -> {
                fields += Field(di, value, title = title(di))
                warnings += "Unknown HIBC supplemental data identifier \"$di\""
            }
        }
    }

    // --- values ----------------------------------------------------------------------------

    private enum class DateFormat(val length: Int) {
        MMYY(4), MMDDYY(6), YYMMDD(6), YYMMDDHH(8), YYJJJ(5), YYJJJHH(7)
    }

    private fun expiry(value: String, format: DateFormat, reference: LocalDate): Field {
        if (value.length != format.length || !value.all { it in '0'..'9' }) {
            return invalid(KEY_EXP, value, "Date must be ${format.length} digits (${format.name})")
        }
        fun yy(at: Int) = Gs1Dates.resolveYear(value.substring(at, at + 2).toInt(), reference)
        fun num(at: Int, len: Int) = value.substring(at, at + len).toInt()
        val display: String? = try {
            when (format) {
                DateFormat.MMYY -> {
                    val month = num(0, 2)
                    if (month in 1..12) String.format(Locale.ROOT, "%04d-%02d", yy(2), month) else null
                }
                DateFormat.MMDDYY -> LocalDate.of(yy(4), num(0, 2), num(2, 2)).toString()
                DateFormat.YYMMDD -> LocalDate.of(yy(0), num(2, 2), num(4, 2)).toString()
                DateFormat.YYMMDDHH ->
                    withHour(LocalDate.of(yy(0), num(2, 2), num(4, 2)), num(6, 2))
                DateFormat.YYJJJ -> julian(yy(0), num(2, 3))?.toString()
                DateFormat.YYJJJHH -> julian(yy(0), num(2, 3))?.let { withHour(it, num(5, 2)) }
            }
        } catch (_: DateTimeException) {
            null
        }
        return if (display != null) Field(KEY_EXP, value, display, title = title(KEY_EXP))
        else invalid(KEY_EXP, value, "Invalid date (${format.name})")
    }

    /** Appendix A: day of year, 001–365 (366 in leap years). */
    private fun julian(year: Int, day: Int): LocalDate? =
        if (day in 1..Year.of(year).length()) Year.of(year).atDay(day) else null

    /** Hours are G.M.T. (Appendix E1.1). */
    private fun withHour(date: LocalDate, hour: Int): String? =
        if (hour in 0..23) String.format(Locale.ROOT, "%s %02d:00 UTC", date, hour) else null

    private fun fullDate(key: String, value: String): Field {
        val date = Gs1Dates.parseYyyymmdd(value, allowDayZero = false)
        return if (date != null) Field(key, value, date.toString(), title = title(key))
        else invalid(key, value, "Invalid date (YYYYMMDD)")
    }

    private fun quantity(value: String, exactLength: Int?): Field {
        val lengthOk = if (exactLength != null) value.length == exactLength else value.length in 1..5
        return if (lengthOk && value.all { it in '0'..'9' }) {
            Field(KEY_QTY, value, value.trimStart('0').ifEmpty { "0" }, title = title(KEY_QTY))
        } else {
            invalid(KEY_QTY, value, if (exactLength != null) "Must be $exactLength digits" else "Must be 1–5 digits")
        }
    }

    // --- helpers ---------------------------------------------------------------------------

    private fun isAlnum(c: Char) = c in 'A'..'Z' || c in '0'..'9'

    private fun checked(key: String, value: String, ok: Boolean, issue: String) =
        if (ok) Field(key, value, title = title(key)) else invalid(key, value, issue)

    private fun invalid(key: String, value: String, issue: String) =
        Field(key, value, displayValue = null, valid = false, issue = issue, title = title(key))

    private fun show(c: Char): String = when {
        c == ' ' -> "space"
        c.code < 32 || c.code == 127 -> String.format(Locale.ROOT, "U+%04X", c.code)
        else -> "'$c'"
    }
}
