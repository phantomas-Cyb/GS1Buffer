package com.example.parsley.datawedge

import com.example.parsley.core.ParsedCode
import com.example.parsley.core.Standard
import com.example.parsley.gs1.Gs1ElementStringParser
import com.example.parsley.plain.PlainCodeParser

/**
 * Maps a [ParsedCode] onto the fixed columns of the v2 `scans` table. Temporary: Room v3
 * (PLAN Phase 4) stores all fields generically and drops this mapping.
 *
 * Core columns only receive valid values. Everything else (other AIs, invalid values, data
 * without an AI) goes to [unparsedAIs] with its raw value, plus a `WARNINGS` entry, so the
 * user still sees it.
 */
internal data class LegacyScanColumns(
    val gtin: String?,
    val lot: String?,
    val serial: String?,
    val expiry: String?,
    val mfgDate: String?,
    val unparsedAIs: Map<String, String>,
) {
    companion object {
        const val KEY_REMAINDER = "UNPARSED_REMAINDER"
        const val KEY_WARNINGS = "WARNINGS"

        fun from(parsed: ParsedCode): LegacyScanColumns {
            val gtin = parsed.productId
            val lot = parsed.lot
            val serial = parsed.serial
            val expiry = parsed.expiry
            val mfg = parsed.mfgDate

            // Fields whose value already sits in a core column (first occurrence only).
            val gtinKey = if (parsed.standard == Standard.PLAIN) PlainCodeParser.KEY_GTIN else "01"
            val consumed = listOf(gtinKey to gtin, "10" to lot, "21" to serial, "17" to expiry, "11" to mfg)
                .filter { (_, value) -> value != null }
                .map { (key, _) -> parsed.fields.indexOfFirst { it.key == key } }
                .toSet()

            val unparsed = LinkedHashMap<String, String>()
            parsed.fields.forEachIndexed { i, f ->
                if (i in consumed) return@forEachIndexed
                val base = if (f.key == Gs1ElementStringParser.UNASSIGNED) KEY_REMAINDER else f.key
                var key = base
                var n = 2
                while (key in unparsed) key = "$base#${n++}"
                unparsed[key] = f.rawValue
            }
            if (parsed.warnings.isNotEmpty()) unparsed[KEY_WARNINGS] = parsed.warnings.joinToString("; ")

            return LegacyScanColumns(gtin, lot, serial, expiry, mfg, unparsed)
        }
    }
}
