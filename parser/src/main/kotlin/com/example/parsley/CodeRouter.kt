package com.example.parsley

import com.example.parsley.core.Field
import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.gs1.Gs1Dictionary
import com.example.parsley.gs1.Gs1ElementStringParser
import com.example.parsley.hibc.HibcParser
import com.example.parsley.plain.PlainCodeParser
import java.time.LocalDate

/**
 * Single entry point for scanned data: normalises the input once, decides which standard it
 * is, and dispatches to the matching parser. Never throws and never drops input.
 *
 * Detection order:
 * 1. `+` then a letter, digit or `$` → HIBC, unless both the check character and the structure
 *    are wrong (then plain data with a warning).
 * 2. `http(s)://…` → stored as plain text, never opened.
 * 3. GS1 evidence (GS1 AIM id / scanner label type, a GS character, or `(AI)` notation)
 *    → GS1 element string.
 * 4. A valid EAN-8/UPC-A/EAN-13/GTIN-14 → plain retail code.
 * 5. Data that parses cleanly as GS1 including a check-digit key (e.g. 01) → GS1.
 * 6. Anything else → plain data.
 */
object CodeRouter {

    const val GS: Char = Gs1ElementStringParser.GS

    /** How many leading characters may be skipped to find the first AI (scanner prefixes). */
    private const val MAX_SKIPPED_PREFIX = 8

    /** AIM symbology identifiers that announce GS1 data (GS1-128, DataBar, DataMatrix, QR, DotCode). */
    private val GS1_AIM_IDS = setOf("]C1", "]e0", "]d2", "]Q3", "]J1")
    private val PAREN_AI_START = Regex("""^\(\d{2,4}\)""")
    private val URL = Regex("""^https?://""", RegexOption.IGNORE_CASE)
    private val WHITESPACE = Regex("""\s+""")

    private val gs1Parser = Gs1ElementStringParser()

    /** Turns the visible GS placeholders some scanners/keyboards emit into ASCII 29. */
    fun normalizeGsTokens(raw: String): String =
        raw.replace("[GS]", GS.toString()).replace("<GS>", GS.toString())

    /**
     * @param symbologyHint the scanner's label type, e.g. DataWedge `LABEL-TYPE-GS1-DATAMATRIX`.
     * @param reference "today" for the GS1 century rule of 2-digit years.
     */
    fun parse(raw: String, symbologyHint: String? = null, reference: LocalDate = LocalDate.now()): ParsedCode =
        try {
            route(raw, symbologyHint, reference)
        } catch (e: RuntimeException) {
            // Last line of defence: a parser bug must never cost a scan.
            ParsedCode(
                standard = Standard.PLAIN,
                raw = raw,
                fields = listOf(Field(PlainCodeParser.KEY_DATA, raw, raw)),
                ok = false,
                warnings = listOf("Internal parser error (${e.javaClass.simpleName}); stored as text"),
            )
        }

    /** [parse] without the safety net, so tests see real exceptions. */
    internal fun route(raw: String, symbologyHint: String?, reference: LocalDate): ParsedCode {
        var untrimmedEnd = normalizeGsTokens(raw).trimStart()
        var aim: String? = null
        if (untrimmedEnd.length >= 3 && untrimmedEnd[0] == ']' && untrimmedEnd[1].isLetter()) {
            aim = untrimmedEnd.take(3)
            untrimmedEnd = untrimmedEnd.drop(3).trimStart()
        }
        val data = untrimmedEnd.trim() // trim() also removes leading/trailing GS (FNC1)
        if (data.isEmpty()) {
            return ParsedCode(Standard.PLAIN, data, emptyList(), ok = false, warnings = listOf("Empty scan"), symbologyId = aim)
        }

        val hint = symbologyHint?.uppercase().orEmpty()
        val gs1Hint = aim in GS1_AIM_IDS || "GS1" in hint || "EAN128" in hint
        val retailHint = aim?.startsWith("]E") == true ||
            listOf("EAN13", "EAN8", "UPCA", "UPCE").any { it in hint }

        fun plain(vararg warnings: String): ParsedCode {
            val fields = PlainCodeParser.parse(data, retailHint)
            return ParsedCode(
                Standard.PLAIN, data, fields,
                ok = warnings.isEmpty() && fields.all { it.valid },
                warnings = warnings.toList() + fields.mapNotNull { it.issue },
                symbologyId = aim,
            )
        }

        if (data.startsWith('+') || data.startsWith("*+")) {
            // An HIBC check/link character can be a space, so only control characters
            // (scanner suffixes such as CR/LF) are removed from the end here.
            var hibc = untrimmedEnd.trimEnd { it.isWhitespace() && it != ' ' }
            val extra = ArrayList<String>()
            if (hibc.startsWith("*+") && hibc.endsWith("*") && hibc.length > 2) {
                hibc = hibc.substring(1, hibc.length - 1)
                extra += "Removed the '*' start/stop characters of the printed text"
            }
            if (!HibcParser.looksLikeHibc(hibc)) return plain("Starts with '+' but is not HIBC")
            val r = HibcParser.parse(hibc, reference)
            if (!r.checkOk && !r.wellFormed) {
                return plain("Starts with '+' but is not valid HIBC: " + r.warnings.joinToString("; "))
            }
            return ParsedCode(
                standard = Standard.HIBC,
                raw = hibc,
                fields = r.fields,
                ok = r.ok && extra.isEmpty(),
                warnings = extra + r.warnings,
                symbologyId = aim,
            )
        }
        if (URL.containsMatchIn(data)) return plain("Web address: stored as text and never opened")

        val gs1Data = WHITESPACE.replace(data, "") // spaces are never valid inside GS1 data
        val evidence = gs1Hint || GS in gs1Data || PAREN_AI_START.containsMatchIn(gs1Data)

        if (!evidence && (retailHint || PlainCodeParser.looksLikeRetailCode(data))) return plain()

        val atStart = gs1Parser.parse(gs1Data, reference)
        if (evidence) {
            if (atStart.fields.firstOrNull()?.key != Gs1ElementStringParser.UNASSIGNED) {
                return gs1(data, aim, atStart)
            }
            for (skip in 1..minOf(MAX_SKIPPED_PREFIX, gs1Data.length - 1)) {
                val r = gs1Parser.parse(gs1Data.substring(skip), reference)
                if (r.fields.isNotEmpty() && !r.hasUnassignedData) {
                    return gs1(data, aim, r, "Ignored leading \"${gs1Data.take(skip)}\"")
                }
            }
            return gs1(data, aim, atStart)
        }

        for (skip in 0..minOf(MAX_SKIPPED_PREFIX, gs1Data.length - 1)) {
            val r = if (skip == 0) atStart else gs1Parser.parse(gs1Data.substring(skip), reference)
            if (isConvincingGs1(r)) {
                val extra = if (skip > 0) arrayOf("Ignored leading \"${gs1Data.take(skip)}\"") else emptyArray()
                return gs1(data, aim, r, *extra)
            }
        }
        return plain()
    }

    private fun gs1(data: String, aim: String?, r: Gs1ElementStringParser.Result, vararg extra: String) =
        ParsedCode(
            standard = Standard.GS1_ELEMENT_STRING,
            raw = data,
            fields = r.fields,
            ok = r.ok && extra.isEmpty(),
            warnings = extra.toList() + r.warnings,
            symbologyId = aim,
        )

    /**
     * Without any GS1 hint, accept a parse only if every character belongs to an AI and it starts
     * with a complete key that carries a check digit (GTIN, SSCC, GLN, ...). A wrong check digit
     * is allowed: the label is still GS1, the field is just flagged. This keeps e.g. a Code 128
     * "10ABC" or "400123" as plain data.
     */
    private fun isConvincingGs1(r: Gs1ElementStringParser.Result): Boolean {
        if (r.hasUnassignedData) return false
        val first = r.fields.firstOrNull() ?: return false
        val entry = Gs1Dictionary.DEFAULT.entry(first.key) ?: return false
        if (entry.components.none { "csum" in it.linters }) return false
        return first.valid || first.issue == Gs1ElementStringParser.ISSUE_CHECK_DIGIT
    }
}
