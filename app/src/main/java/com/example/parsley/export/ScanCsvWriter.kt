package com.example.parsley.export

import com.example.parsley.core.Standard
import com.example.parsley.data.ScanRecord
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Builds the CSV content for a list of scans. Pure Kotlin (no Android types) so it can be
 * unit-tested on the JVM. File handling and sharing live in [CsvExporter].
 */
class ScanCsvWriter(
    private val zone: ZoneId = ZoneId.systemDefault(),
) {

    /** Column headers. Must stay in sync with [row]; a unit test checks the counts match. */
    fun header(): List<String> = listOf(
        "Čas_skenování",
        "GTIN",
        "Lot",
        "Výrobní_číslo",
        "Datum_výroby",
        "Expirace",
        "Poznámka",
        "UDI",
    )

    fun row(s: ScanRecord): List<String> = listOf(
        formatTimestamp(s.timestampEpochMillis),
        excelText(s.gtin.orEmpty()),
        excelText(s.lot.orEmpty()),
        excelText(s.serial.orEmpty()),
        excelText(s.mfgDate.orEmpty()),
        excelText(s.expiry.orEmpty()),
        excelText(s.note),
        excelText(udi(s)),
    )

    /** HIBC: the data as scanned (both symbols of a pair, space-separated). Others: GS1 form. */
    private fun udi(s: ScanRecord): String =
        if (s.code.standard == Standard.HIBC) s.code.raw else buildGs1PrettyCode(s)

    /** Writes the header and one line per scan (oldest first). No BOM; the caller adds it. */
    fun write(out: Appendable, scans: List<ScanRecord>) {
        out.appendLine(header().joinToString(DELIMITER.toString()) { csvEscape(it) })
        scans.asReversed().forEach { s ->
            out.appendLine(row(s).joinToString(DELIMITER.toString()) { csvEscape(it) })
        }
    }

    /**
     * Build a human-readable GS1 string with parentheses:
     * (01)GTIN(10)LOT(11)YYMMDD(17)YYMMDD(21)SERIAL
     *
     * Deliberately still limited to the five core fields so the CSV stays identical to v1/v2.
     * Export v3 (PLAN Phase 6, owner approves columns) switches to `ParsedCode.humanReadable()`.
     */
    private fun buildGs1PrettyCode(s: ScanRecord): String {
        val sb = StringBuilder()

        val gtin = s.gtin?.trim().orEmpty()
        if (gtin.isNotEmpty()) sb.append("(01)").append(gtin)

        val lot = s.lot?.trim().orEmpty()
        if (lot.isNotEmpty()) sb.append("(10)").append(lot)

        val mfgYYMMDD = toYYMMDD(s.mfgDate)
        if (mfgYYMMDD != null) sb.append("(11)").append(mfgYYMMDD)

        val expYYMMDD = toYYMMDD(s.expiry)
        if (expYYMMDD != null) sb.append("(17)").append(expYYMMDD)

        val serial = s.serial?.trim().orEmpty()
        if (serial.isNotEmpty()) sb.append("(21)").append(serial)

        return sb.toString()
    }

    private fun toYYMMDD(isoDate: String?): String? {
        if (isoDate.isNullOrBlank()) return null
        if (isoDate.length != 10 || isoDate[4] != '-' || isoDate[7] != '-') return null
        val yyyy = isoDate.substring(0, 4)
        val mm = isoDate.substring(5, 7)
        val dd = isoDate.substring(8, 10)
        if (!yyyy.all(Char::isDigit) || !mm.all(Char::isDigit) || !dd.all(Char::isDigit)) return null
        return yyyy.substring(2, 4) + mm + dd
    }

    private fun formatTimestamp(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(TIMESTAMP_FORMAT)

    companion object {
        /** Czech Excel expects ';' as the CSV list separator. */
        const val DELIMITER: Char = ';'

        /** Excel rejects string constants longer than 255 chars inside a formula. */
        private const val EXCEL_FORMULA_STRING_MAX = 255

        private val TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /**
         * Wraps a value as the Excel formula `="value"` so Excel keeps it as text
         * (leading zeros in GTINs, lots that look like dates or numbers).
         *
         * Any `"` inside the value is doubled, which is how a quote is written inside an Excel
         * string constant. Without this, a barcode value such as `x")&HYPERLINK(...` would
         * close the string early and inject a formula.
         *
         * Values too long for an Excel string constant are written as plain text instead,
         * with a leading formula trigger character neutralised.
         */
        fun excelText(s: String): String {
            if (s.isEmpty()) return s
            val escaped = s.replace("\"", "\"\"")
            if (escaped.length > EXCEL_FORMULA_STRING_MAX) return neutralizeFormula(s)
            return "=\"$escaped\""
        }

        /**
         * OWASP CSV-injection guidance: a cell starting with `= + - @ TAB CR` may be evaluated
         * as a formula, so prefix it with `'`.
         */
        fun neutralizeFormula(s: String): String =
            if (s.isNotEmpty() && s[0] in FORMULA_TRIGGERS) "'$s" else s

        private const val FORMULA_TRIGGERS = "=+-@\t\r"

        /** RFC 4180 quoting for one CSV field. */
        fun csvEscape(s: String, delimiter: Char = DELIMITER): String {
            val needsQuotes = s.any { it == delimiter || it == '"' || it == '\n' || it == '\r' }
            if (!needsQuotes) return s
            return buildString {
                append('"')
                for (ch in s) {
                    if (ch == '"') append("\"\"") else append(ch)
                }
                append('"')
            }
        }
    }
}
