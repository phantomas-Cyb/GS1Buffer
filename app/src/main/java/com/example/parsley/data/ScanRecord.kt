package com.example.parsley.data

import com.example.parsley.core.Field
import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.gs1.Gs1Dictionary
import com.example.parsley.hibc.HibcPairs
import com.example.parsley.hibc.HibcParser

/**
 * A stored scan as the UI and export see it: the row plus its fields as a [ParsedCode], so
 * the same accessors (GTIN, lot, expiry, ...) are used everywhere.
 *
 * An HIBC primary + secondary pair is one item: the primary's record with the secondary in
 * [linked] and [code] holding the fields of both (see [groupHibcPairs]).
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
    val linked: ScanRecord? = null,
) {
    /** GTIN only (GS1 / EAN / UPC); the CSV GTIN column must never contain anything else. */
    val gtin: String? get() = code.gtin

    /** GTIN or HIBC UPN. */
    val productId: String? get() = code.productId
    val lot: String? get() = code.lot
    val serial: String? get() = code.serial
    val expiry: String? get() = code.expiry
    val mfgDate: String? get() = code.mfgDate

    /** Stored rows this item stands for (deleting or exporting the item covers all of them). */
    val ids: List<Long> get() = listOfNotNull(id, linked?.id)

    /** Raw data of every row of the item, for search. */
    val allRawData: String get() = linked?.let { "$rawData ${it.rawData}" } ?: rawData

    /** An HIBC secondary label shown on its own: its primary was not scanned next to it. */
    val isUnpairedHibcSecondary: Boolean
        get() = linked == null && HibcPairs.structure(code) == HibcParser.Structure.SECONDARY

    /** Everything that needs the user's attention: parser warnings plus a missing HIBC primary. */
    val problems: List<String>
        get() = if (isUnpairedHibcSecondary) listOf(UNPAIRED_SECONDARY) + code.warnings else code.warnings

    val needsAttention: Boolean get() = !code.ok || isUnpairedHibcSecondary

    /**
     * Fields not already shown as product id / lot / serial / expiry / manufacturing date:
     * other AIs, invalid values and data without an AI.
     */
    val otherFields: List<Field>
        get() {
            val shown = code.coreFieldKeys()
                .map { key -> code.fields.indexOfFirst { it.key == key } }
                .toSet()
            return code.fields.filterIndexed { i, _ -> i !in shown }
        }

    /** [problems] not already explained by an invalid field (e.g. "Ignored leading ..."). */
    val extraWarnings: List<String>
        get() {
            val invalid = code.fields.filter { !it.valid && it.issue != null }
            return problems.filterNot { w ->
                invalid.any { f -> w == "(${f.key}) ${f.issue}" || w.startsWith("${f.issue}: ") }
            }
        }

    companion object {
        const val UNPAIRED_SECONDARY =
            "HIBC secondary label without its primary (scan the primary label right before or after it)"
    }
}

/**
 * Shows each linked HIBC secondary together with its primary: the secondary row disappears
 * from the list and the primary carries both. A secondary whose primary is not in the list
 * (deleted, other export scope) stays on its own.
 */
fun List<ScanRecord>.groupHibcPairs(): List<ScanRecord> {
    val byId = associateBy { it.id }
    val secondaryOf = HashMap<Long, ScanRecord>()
    for (r in this) {
        val primary = r.linkedScanId?.let(byId::get) ?: continue
        if (primary.linkedScanId == null) secondaryOf.putIfAbsent(primary.id, r)
    }
    val absorbed = secondaryOf.values.mapTo(HashSet()) { it.id }
    return mapNotNull { r ->
        when (val secondary = secondaryOf[r.id]) {
            null -> r.takeUnless { it.id in absorbed }
            else -> r.copy(code = HibcPairs.combine(r.code, secondary.code), linked = secondary)
        }
    }
}

fun ScanWithFields.toRecord(): ScanRecord {
    val standard = runCatching { Standard.valueOf(scan.standard) }.getOrDefault(Standard.PLAIN)
    val title: (String) -> String? = when (standard) {
        Standard.GS1_ELEMENT_STRING, Standard.GS1_DIGITAL_LINK -> { key -> Gs1Dictionary.DEFAULT.entry(key)?.title }
        Standard.HIBC -> HibcParser::title
        Standard.PLAIN -> { _ -> null }
    }
    val parsedFields = fields.sortedBy { it.position }.map { f ->
        Field(
            key = f.fieldKey,
            rawValue = f.rawValue,
            displayValue = f.displayValue,
            valid = f.valid,
            issue = f.issue,
            title = title(f.fieldKey),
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

/**
 * Row + field rows for a freshly parsed scan (ids are assigned on insert).
 *
 * @param dedupeKey defaults to the code's own key; a linked HIBC secondary gets the key of the
 *   whole pair instead (see `HibcPairs.combine`).
 */
fun ParsedCode.toEntities(
    sessionId: String,
    timestampEpochMillis: Long,
    rawData: String,
    labelType: String?,
    note: String = "",
    linkedScanId: Long? = null,
    dedupeKey: String = dedupeKey(),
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
        dedupeKey = dedupeKey,
        linkedScanId = linkedScanId,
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
