package com.example.gs1buffer.gs1

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class Gs1ParseResult(
    val gtin: String?,
    val lot: String?,
    val serial: String?,
    val expiry: String?,
    val mfgDate: String?,
    val unparsedAIs: Map<String, String>,
    val ok: Boolean
)

class Gs1Parser {

    data class Rule(val ai: String, val fixedLen: Int? = null, val maxLen: Int? = null)

    private val rules: Map<String, Rule> = listOf(
        // Common for your labels:
        Rule("01", fixedLen = 14), // GTIN
        Rule("11", fixedLen = 6),  // MFG date YYMMDD
        Rule("17", fixedLen = 6),  // EXP date YYMMDD

        // Either LOT/BATCH or SERIAL may be present depending on label:
        Rule("10", maxLen = 20),   // LOT/BATCH, variable, GS-terminated
        Rule("21", maxLen = 20),   // SERIAL, variable, GS-terminated

        // Common extras (best-effort)
        Rule("00", fixedLen = 18),
        Rule("02", fixedLen = 14),
        Rule("15", fixedLen = 6),
        Rule("16", fixedLen = 6),
        Rule("20", fixedLen = 2),
        Rule("30", maxLen = 8),
        Rule("37", maxLen = 8),
        Rule("240", maxLen = 30),
        Rule("241", maxLen = 30),
        Rule("250", maxLen = 30),
        Rule("251", maxLen = 30),
        Rule("400", maxLen = 30),
        Rule("401", maxLen = 30),
        Rule("402", fixedLen = 17),
        Rule("410", fixedLen = 13),
        Rule("411", fixedLen = 13),
        Rule("412", fixedLen = 13),
        Rule("413", fixedLen = 13),
        Rule("414", fixedLen = 13),
        Rule("415", fixedLen = 13),
        Rule("416", fixedLen = 13)
    ).associateBy { it.ai }

    fun parse(inputRaw: String): Gs1ParseResult {
        val original = inputRaw
        val s = normalize(inputRaw)

        if (s.isBlank()) {
            return Gs1ParseResult(
                gtin = null,
                lot = null,
                serial = null,
                expiry = null,
                mfgDate = null,
                unparsedAIs = mapOf("UNPARSED_REMAINDER" to original),
                ok = false
            )
        }

        val found = LinkedHashMap<String, String>()
        var i = 0
        var ok = true

        fun skipGs(idx: Int): Int {
            var j = idx
            while (j < s.length && s[j] == GS) j++
            return j
        }

        i = skipGs(i)

        while (i < s.length) {
            i = skipGs(i)
            if (i >= s.length) break

            // Parentheses mode: (01)...(11)... etc. (like on your label)
            if (s[i] == '(') {
                val close = s.indexOf(')', startIndex = i + 1)
                if (close <= i) { ok = false; break }

                val ai = s.substring(i + 1, close)
                i = close + 1

                val rule = rules[ai]
                if (rule == null) {
                    val end = findNextDelimiter(s, i, stopOnParen = true)
                    found[ai] = s.substring(i, end)
                    i = end
                    continue
                }

                val (value, nextI) = readValue(s, i, rule, parenthesesMode = true)
                found[ai] = value
                i = nextI
                continue
            }

            // No parentheses: try longest known AI match (4, 3, 2)
            val ai = listOf(4, 3, 2)
                .firstNotNullOfOrNull { len ->
                    if (i + len <= s.length) {
                        val candidate = s.substring(i, i + len)
                        if (rules.containsKey(candidate)) candidate else null
                    } else null
                }

            if (ai == null) {
                ok = false
                found["UNPARSED_REMAINDER"] = s.substring(i)
                break
            }

            val rule = rules.getValue(ai)
            i += ai.length
            val (value, nextI) = readValue(s, i, rule, parenthesesMode = false)
            found[ai] = value
            i = nextI
        }

        val gtin = found["01"]?.takeIf { it.length == 14 && it.all(Char::isDigit) }
        val lot = found["10"]?.takeIf { it.isNotBlank() }
        val serial = found["21"]?.takeIf { it.isNotBlank() }
        val expiry = formatDate(found["17"])
        val mfg = formatDate(found["11"])

        // Only move a value out of unparsedAIs when it was actually accepted. A value that
        // failed validation/formatting (e.g. an impossible date) stays visible here with its
        // raw content instead of disappearing.
        val unparsed = LinkedHashMap(found).apply {
            fun dropIfUsed(ai: String, used: Any?) {
                if (used != null || this[ai].isNullOrBlank()) remove(ai)
            }
            dropIfUsed("01", gtin)
            dropIfUsed("10", lot)
            dropIfUsed("17", expiry)
            dropIfUsed("11", mfg)
            dropIfUsed("21", serial)
        }

        val coreOk = (gtin != null || lot != null || serial != null || expiry != null || mfg != null)

        return Gs1ParseResult(
            gtin = gtin,
            lot = lot,
            serial = serial,
            expiry = expiry,
            mfgDate = mfg,
            unparsedAIs = unparsed,
            ok = ok && coreOk
        )
    }

    /**
     * Fixes:
     * - visible GS tokens ([GS], <GS>) vs ASCII 29
     * - AIM symbology prefix (e.g. ]d2)
     * - whitespace/newlines
     * - leading garbage/prefix like "P0G0" before the first real AI
     * - leading FNC1/GS
     */
    private fun normalize(input: String): String {
        var s = input
            .replace("[GS]", GS.toString())
            .replace("<GS>", GS.toString())
            .trim()

        // Strip AIM symbology identifier (e.g. ]d2) if present
        if (s.length >= 3 && s[0] == ']') s = s.drop(3)

        // Remove whitespace/newlines (human-readable layouts / keyboards)
        s = s.replace(Regex("\\s+"), "")

        // Remove leading GS/FNC1
        s = s.trimStart(GS)

        // Find first true AI start or '('
        val start = findFirstAiStart(s)
        if (start < 0) return ""

        s = s.substring(start).trimStart(GS)
        return s
    }

    private fun findFirstAiStart(s: String): Int {
        val parenIdx = s.indexOf('(')
        var best = if (parenIdx >= 0) parenIdx else Int.MAX_VALUE

        for (i in s.indices) {
            if (!s[i].isDigit()) continue

            val ai = listOf(4, 3, 2).firstNotNullOfOrNull { len ->
                if (i + len <= s.length) {
                    val cand = s.substring(i, i + len)
                    if (rules.containsKey(cand)) cand else null
                } else null
            }

            if (ai != null) {
                best = minOf(best, i)
                break
            }
        }

        return if (best == Int.MAX_VALUE) -1 else best
    }

    private fun readValue(s: String, start: Int, rule: Rule, parenthesesMode: Boolean): Pair<String, Int> {
        rule.fixedLen?.let { len ->
            val end = (start + len).coerceAtMost(s.length)
            return s.substring(start, end) to end
        }

        // Variable length: terminate at GS, or (in parentheses mode) next '('
        val max = rule.maxLen ?: 999
        var end = start
        while (end < s.length && end - start < max) {
            val c = s[end]
            if (c == GS) break
            if (parenthesesMode && c == '(') break
            end++
        }
        return s.substring(start, end) to end
    }

    private fun findNextDelimiter(s: String, start: Int, stopOnParen: Boolean): Int {
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (c == GS) return i
            if (stopOnParen && c == '(') return i
            i++
        }
        return s.length
    }

    /**
     * YYMMDD → ISO date. Day `00` means "last day of the month" (allowed by GS1 for the
     * date AIs this parser formats: 11 and 17). Returns null when the date is invalid.
     */
    internal fun formatDate(yyMMdd: String?): String? {
        if (yyMMdd == null || yyMMdd.length != 6 || !yyMMdd.all { it.isDigit() }) return null
        val yy = yyMMdd.substring(0, 2).toInt()
        val mm = yyMMdd.substring(2, 4).toInt()
        val dd = yyMMdd.substring(4, 6).toInt()

        // Pivot-year logic: 00–49 => 2000–2049, 50–99 => 1950–1999
        val year = if (yy <= 49) 2000 + yy else 1900 + yy

        return runCatching {
            val date = if (dd == 0) YearMonth.of(year, mm).atEndOfMonth() else LocalDate.of(year, mm, dd)
            date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        }.getOrNull()
    }

    companion object {
        const val GS: Char = '\u001D' // ASCII 29 (Group Separator)
    }
}