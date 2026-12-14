package com.example.parsley.data

import com.example.parsley.core.Field
import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.gs1.Gs1Dictionary

/**
 * A stored scan as the UI and export see it: the row plus its fields as a [ParsedCode], so
 * the same accessors (GTIN, lot, expiry, ...) are used everywhere.
 */
data class ScanRecord(
    val id: Long,
    val sessionId: String,
    val timestampEpochMillis: Long,
    val rawData: String,
    val labelType: String?,
    val note: String,
    val linkedScanId: Long?,
    val code: ParsedCode,
) {
    val gtin: String? get() = code.productId
    val lot: String? get() = code.lot
    val serial: String? get() = code.serial
    val expiry: String? get() = code.expiry
    val mfgDate: String? get() = code.mfgDate

    /**
     * Fields not already shown as GTIN / lot / serial / expiry / manufacturing date: other AIs,
     * invalid values and data without an AI.
     */
    val otherFields: List<Field>
        get() {
            val coreKeys = mapOf(
                (if (code.standard == Standard.PLAIN) "GTIN" else "01") to gtin,
                "10" to lot, "21" to serial, "17" to expiry, "11" to mfgDate,
            )
            val shown = coreKeys.filterValues { it != null }.keys
                .map { key -> code.fields.indexOfFirst { it.key == key } }
                .toSet()
            return code.fields.filterIndexed { i, _ -> i !in shown }
        }

    /** Warnings not already explained by an invalid field (e.g. "Ignored leading ..."). */
    val extraWarnings: List<String>
        get() {
            val invalid = code.fields.filter { !it.valid && it.issue != null }
            return code.warnings.filterNot { w ->
                invalid.any { f -> w == "(${f.key}) ${f.issue}" || w.startsWith("${f.issue}: ") }
            }
        }
}

fun ScanWithFields.toRecord(): ScanRecord {
    val standard = runCatching { Standard.valueOf(scan.standard) }.getOrDefault(Standard.PLAIN)
    val isGs1 = standard == Standard.GS1_ELEMENT_STRING || standard == Standard.GS1_DIGITAL_LINK
    val parsedFields = fields.sortedBy { it.position }.map { f ->
        Field(
            key = f.fieldKey,
            rawValue = f.rawValue,
            displayValue = f.displayValue,
            valid = f.valid,
            issue = f.issue,
            title = if (isGs1) Gs1Dictionary.DEFAULT.entry(f.fieldKey)?.title else null,
        )
    }
    return ScanRecord(
        id = scan.id,
        sessionId = scan.sessionId,
        timestampEpochMillis = scan.timestampEpochMillis,
        rawData = scan.rawData,
        labelType = scan.labelType,
        note = scan.note,
        linkedScanId = scan.linkedScanId,
        code = ParsedCode(
            standard = standard,
            raw = scan.rawData,
            fields = parsedFields,
            ok = scan.ok,
            warnings = scan.warnings.lines().filter { it.isNotBlank() },
        ),
    )
}

/** Warnings as stored in [ScanEntity.warnings]: one per line. */
internal fun ParsedCode.storedWarnings(): String = warnings.joinToString("\n") { it.replace('\n', ' ') }

/** Row + field rows for a freshly parsed scan (ids are assigned on insert). */
fun ParsedCode.toEntities(
    sessionId: String,
    timestampEpochMillis: Long,
    rawData: String,
    labelType: String?,
    note: String = "",
): Pair<ScanEntity, List<ScanFieldEntity>> =
    ScanEntity(
        sessionId = sessionId,
        timestampEpochMillis = timestampEpochMillis,
        rawData = rawData,
        standard = standard.name,
        ok = ok,
        warnings = storedWarnings(),
        note = note,
        labelType = labelType,
        dedupeKey = dedupeKey(),
    ) to fields.mapIndexed { i, f ->
        ScanFieldEntity(
            scanId = 0,
            position = i,
            fieldKey = f.key,
            rawValue = f.rawValue,
            displayValue = f.displayValue,
            valid = f.valid,
            issue = f.issue,
        )
    }
