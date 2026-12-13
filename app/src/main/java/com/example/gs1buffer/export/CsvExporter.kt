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

class CsvExporter(
    private val writer: ScanCsvWriter = ScanCsvWriter(),
) {

    /** Writes [scans] to a new CSV file in the export directory. Call off the main thread. */
    fun export(
        context: Context,
        authority: String,
        scans: List<ScanEntity>,
    ): ExportResult {
        val dir = exportDir(context)
        dir.mkdirs()

        val ts = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneId.systemDefault())
            .format(Instant.now())

        val file = File(dir, "gs1_scans_$ts.csv")

        file.outputStream().buffered().use { os ->
            // UTF-8 BOM helps Excel open UTF-8 correctly (Czech chars)
            os.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))

            os.writer(Charsets.UTF_8).use { out ->
                writer.write(out, scans)
            }
        }

        val uri = FileProvider.getUriForFile(context, authority, file)
        return ExportResult(file, uri.toString())
    }

    companion object {
        /** Must match the `external-files-path` entry in res/xml/file_paths.xml. */
        fun exportDir(context: Context): File =
            requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)) {
                "External files directory unavailable"
            }
    }
}
