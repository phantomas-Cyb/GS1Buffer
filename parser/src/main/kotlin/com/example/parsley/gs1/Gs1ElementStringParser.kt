package com.example.parsley.gs1

import com.example.parsley.core.Field
import java.time.LocalDate

/**
 * Table-driven parser for GS1 element strings, both plain (`0104…17…`, GS-separated) and
 * human-readable (`(01)04…(17)…`).
 *
 * - AI length comes from its 2-digit prefix (dictionary), not from guessing.
 * - Predefined-length AIs are cut by length; all others end at GS / end of data.
 * - Unknown AIs never abort: the data up to the next GS is kept as an invalid field and
 *   parsing continues, so later fields (often the expiry) survive.
 * - Values are checked against the dictionary: charset, length, check digits, dates.
 *
 * Input must already be normalised (see `CodeRouter`): GS as ASCII 29, no AIM prefix.
 */
class Gs1ElementStringParser(private val dictionary: Gs1Dictionary = Gs1Dictionary.DEFAULT) {

    data class Result(val fields: List<Field>, val warnings: List<String>) {
        /** True if some data could not be assigned to any AI. */
        val hasUnassignedData: Boolean get() = fields.any { it.key == UNASSIGNED }
        val ok: Boolean get() = fields.isNotEmpty() && warnings.isEmpty() && fields.all { it.valid }
    }

    fun parse(data: String, reference: LocalDate): Result {
        val fields = ArrayList<Field>()
        val warnings = ArrayList<String>()
        var pos = 0

        fun unassigned(start: Int, end: Int, issue: String) {
            val raw = data.substring(start, end)
            if (raw.isNotEmpty()) {
                fields += Field(UNASSIGNED, raw, raw, valid = false, issue = issue)
                warnings += "$issue: \"${raw.take(40)}\""
            }
        }

        while (pos < data.length) {
            if (data[pos] == GS) { pos++; continue }

            // ---- (AI)value ----
            if (data[pos] == '(') {
                val m = PAREN_AI.matchAt(data, pos)
                if (m == null) {
                    val end = nextBoundary(data, pos + 1, parenthesised = true)
                    unassigned(pos, end, "Malformed (AI)")
                    pos = end
                    continue
                }
                val ai = m.groupValues[1]
                pos = m.range.last + 1
                val fixed = knownAiLengthOk(ai)?.let { dictionary.predefinedValueLength(ai) }
                val end = if (fixed != null) {
                    minOf(pos + fixed, data.length)
                } else {
                    nextBoundary(data, pos, parenthesised = true)
                }
                fields += validate(ai, data.substring(pos, end), reference, expectedLength = fixed)
                pos = end
                continue
            }

            // ---- AI digits without parentheses ----
            val prefix = data.substring(pos, minOf(pos + 2, data.length))
            val aiLength = if (prefix.length == 2 && prefix.all(Char::isDigit)) dictionary.aiLength(prefix) else null
            if (aiLength == null) {
                val end = nextBoundary(data, pos, parenthesised = false)
                unassigned(pos, end, "No GS1 AI at this position")
                pos = end
                continue
            }
            if (pos + aiLength > data.length || !data.substring(pos, pos + aiLength).all(Char::isDigit)) {
                val end = nextBoundary(data, pos, parenthesised = false)
                unassigned(pos, end, "Truncated AI")
                pos = end
                continue
            }
            val ai = data.substring(pos, pos + aiLength)
            pos += aiLength

            val fixed = dictionary.predefinedValueLength(ai)
            val end = if (fixed != null) minOf(pos + fixed, data.length) else nextBoundary(data, pos, false)
            fields += validate(ai, data.substring(pos, end), reference, expectedLength = fixed)
            pos = end
        }

        fields.filter { it.key != UNASSIGNED && !it.valid }
            .forEach { warnings += "(${it.key}) ${it.issue}" }
        return Result(fields, warnings)
    }

    /** Returns [ai] if its length matches what its prefix requires, else null. */
    private fun knownAiLengthOk(ai: String): String? =
        ai.takeIf { dictionary.aiLength(ai.take(2)) == ai.length }

    /** End of a variable-length value: next GS, or next "(AI)" in human-readable input. */
    private fun nextBoundary(data: String, from: Int, parenthesised: Boolean): Int {
        val gs = data.indexOf(GS, from).let { if (it < 0) data.length else it }
        if (!parenthesised) return gs
        val paren = PAREN_AI.find(data, from)?.range?.first ?: data.length
        return minOf(gs, paren)
    }

    private fun validate(ai: String, value: String, reference: LocalDate, expectedLength: Int?): Field {
        val entry = dictionary.entry(ai)
            ?: return Field(ai, value, value, valid = false, issue = "Unknown AI ($ai)")

        val issues = ArrayList<String>()
        var tooShort = false
        when {
            value.isEmpty() -> { issues += "Empty value"; tooShort = true }
            expectedLength != null && value.length < expectedLength -> {
                issues += "Too short: ${value.length} of $expectedLength characters"
                tooShort = true
            }
        }

        // Walk the component specification, consuming the value left to right.
        val parts = ArrayList<Pair<Gs1Dictionary.Component, String>>()
        var idx = 0
        for (c in entry.components) {
            val remaining = value.length - idx
            if (remaining == 0) {
                if (!c.optional && !tooShort) issues += "Too short: ${value.length} characters, needs more"
                break
            }
            val part = value.substring(idx, idx + minOf(c.maxLength, remaining))
            idx += part.length
            val complete = !c.fixed || part.length == c.maxLength
            if (!complete && !tooShort) {
                issues += "Too short: ${value.length} characters, needs more"
                tooShort = true
            }
            charsetIssue(c.type, part)?.let { issues += it }
            if (complete) c.linters.forEach { linter -> lint(linter, part, reference)?.let { issues += it } }
            parts += c to part
        }
        if (idx < value.length) issues += "Too long: ${value.length} characters, max ${entry.maxLength}"

        val display = if (issues.isEmpty()) display(ai, parts, reference) else fallbackDisplay(parts, value)
        return Field(
            key = ai,
            rawValue = value,
            displayValue = display,
            valid = issues.isEmpty(),
            issue = issues.distinct().joinToString("; ").ifEmpty { null },
            title = entry.title.ifEmpty { null },
        )
    }

    /** For invalid values: keep raw text, except for dates, which have no sensible display. */
    private fun fallbackDisplay(parts: List<Pair<Gs1Dictionary.Component, String>>, value: String): String? =
        if (parts.any { (c, _) -> c.linters.any { it in DATE_LINTERS } }) null else value

    private fun charsetIssue(type: Char, part: String): String? {
        val allowed: (Char) -> Boolean = when (type) {
            'N' -> { c -> c in '0'..'9' }
            'X' -> { c -> c in CSET82 }
            'Y' -> { c -> c in CSET39 }
            'Z' -> { c -> c in BASE64URL }
            else -> { _ -> true }
        }
        val bad = part.firstOrNull { !allowed(it) } ?: return null
        val shown = if (bad.code < 32 || bad.code == 127) "\\u%04X".format(bad.code) else "$bad"
        return "Invalid character '$shown'"
    }

    /** GS1 Syntax Dictionary linters. Unknown linter names are not checked (yet). */
    private fun lint(name: String, part: String, reference: LocalDate): String? = when (name) {
        "csum" -> if (Gs1CheckDigits.isValidMod10(part)) null else ISSUE_CHECK_DIGIT
        "csumalpha" -> if (Gs1CheckDigits.isValidCheckPair(part)) null else "Invalid check character pair"
        "yymmd0", "yymmdd" ->
            if (Gs1Dates.parseYymmdd(part, reference, name == "yymmd0") != null) null else "Invalid date"
        "yyyymmd0", "yyyymmdd" ->
            if (Gs1Dates.parseYyyymmdd(part, name == "yyyymmd0") != null) null else "Invalid date"
        "hhmi" -> if (part.length == 4 && upTo(part.take(2), 23) && upTo(part.drop(2), 59)) null
        else "Invalid time"
        "hh" -> if (upTo(part, 23)) null else "Invalid hour"
        "mi" -> if (upTo(part, 59)) null else "Invalid minute"
        "ss" -> if (upTo(part, 59)) null else "Invalid second"
        "yesno" -> if (part == "0" || part == "1") null else "Must be 0 or 1"
        "zero" -> if (part.all { it == '0' }) null else "Must be 0"
        "nonzero" -> if (part.any { it != '0' }) null else "Must not be 0"
        "hyphen" -> if (part.all { it == '-' }) null else "Must be '-'"
        else -> null
    }

    private fun upTo(s: String, max: Int): Boolean =
        s.isNotEmpty() && s.all(Char::isDigit) && s.toInt() <= max

    private fun display(ai: String, parts: List<Pair<Gs1Dictionary.Component, String>>, reference: LocalDate): String? {
        val decimals = impliedDecimals(ai)
        val out = StringBuilder()
        parts.forEachIndexed { i, (c, part) ->
            val linter = c.linters.firstOrNull()
            val text = when (linter) {
                "yymmd0", "yymmdd" -> Gs1Dates.parseYymmdd(part, reference, linter == "yymmd0")?.toString()
                "yyyymmd0", "yyyymmdd" -> Gs1Dates.parseYyyymmdd(part, linter == "yyyymmd0")?.toString()
                "hhmi" -> part.take(2) + ":" + part.drop(2)
                else -> if (decimals != null && i == parts.lastIndex) decimal(part, decimals) else part
            } ?: return null
            when {
                linter == "mi" || linter == "ss" -> out.append(':').append(text)
                out.isEmpty() -> out.append(text)
                else -> out.append(' ').append(text)
            }
        }
        return out.toString()
    }

    /** 31nn–36nn and 39nn: the last AI digit is the number of decimal places. */
    private fun impliedDecimals(ai: String): Int? =
        if (ai.length == 4 && ai.take(2) in DECIMAL_PREFIXES) ai[3] - '0' else null

    private fun decimal(digits: String, decimals: Int): String {
        if (!digits.all(Char::isDigit)) return digits
        if (decimals == 0) return digits.trimStart('0').ifEmpty { "0" }
        val padded = digits.padStart(decimals + 1, '0')
        val whole = padded.dropLast(decimals).trimStart('0').ifEmpty { "0" }
        return whole + "." + padded.takeLast(decimals)
    }

    companion object {
        const val GS: Char = '\u001D'

        /** Key used for data that could not be assigned to any AI. */
        const val UNASSIGNED = "?"

        const val ISSUE_CHECK_DIGIT = "Invalid check digit"

        private val PAREN_AI = Regex("""\((\d{2,4})\)""")
        private val DATE_LINTERS = setOf("yymmd0", "yymmdd", "yyyymmd0", "yyyymmdd")
        private val DECIMAL_PREFIXES = setOf("31", "32", "33", "34", "35", "36", "39")

        private val CSET82: Set<Char> =
            "!\"%&'()*+,-./0123456789:;<=>?ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz".toSet()
        private val CSET39: Set<Char> = "#-/0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toSet()
        private val BASE64URL: Set<Char> =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_=".toSet()
    }
}
