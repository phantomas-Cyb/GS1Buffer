package com.example.gs1buffer.export

import android.content.Context
import android.os.Environment
import androidx.core.content.FileProvider
import com.example.gs1buffer.data.ScanEntity
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ExportResult(val file: File, val uriString: String)

class CsvExporter {

    // Excel CZ typically expects ';' for CSV
    private val delimiter = ';'

    private fun excelText(s: String): String {
        if (s.isEmpty()) return s
        return "=\"$s\""
    }

    fun export(
        context: Context,
        authority: String,
        scans: List<ScanEntity>,
    ): ExportResult {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "")
        dir.mkdirs()

        val ts = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneId.systemDefault())
            .format(Instant.now())

        val file = File(dir, "gs1_scans_$ts.csv")

        file.outputStream().buffered().use { os ->
            // UTF-8 BOM helps Excel open UTF-8 correctly (Czech chars)
            os.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))

            os.writer(Charsets.UTF_8).use { out ->
                // Put MFG + EXP back as single columns
                out.appendLine(
                    listOf(
                        "Čas_skenování",
                        "Lot",
                        "Výrobní_číslo",
                        "Datum_výroby",
                        "Expirace",
                        "Poznámka",
                        "UDI",
                    ).joinToString(delimiter.toString())
                )

                scans.asReversed().forEach { s ->
                    val row = listOf(
                        formatTimestamp(s.timestampEpochMillis),
                        excelText(s.gtin.orEmpty()),
                        excelText(s.lot.orEmpty()),
                        excelText(s.serial.orEmpty()),
                        excelText(s.mfgDate.orEmpty()),
                        excelText(s.expiry.orEmpty()),
                        excelText(s.note),
                        excelText(buildGs1PrettyCode(s)),
                    ).joinToString(delimiter.toString()) { csvEscape(it, delimiter) }

                    out.appendLine(row)
                }
            }
        }

        val uri = FileProvider.getUriForFile(context, authority, file)
        return ExportResult(file, uri.toString())
    }

    /**
     * Build a human-readable GS1 string with parentheses:
     * (01)GTIN(10)LOT(11)YYMMDD(17)YYMMDD(21)SERIAL
     */
    private fun buildGs1PrettyCode(s: ScanEntity): String {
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

    private fun formatTimestamp(epochMillis: Long): String {
        val dt = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        return dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
    }

    private fun csvEscape(s: String, delimiter: Char): String {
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