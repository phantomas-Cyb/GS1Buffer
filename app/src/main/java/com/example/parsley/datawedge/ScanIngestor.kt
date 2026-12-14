package com.example.parsley.datawedge

import com.example.parsley.CodeRouter
import com.example.parsley.core.ParsedCode
import com.example.parsley.data.ScanRecord
import com.example.parsley.data.ScanRepository
import com.example.parsley.data.toEntities
import com.example.parsley.hibc.HibcPairs
import com.example.parsley.hibc.HibcParser.Structure
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ScanIngestor(
    private val repository: ScanRepository,
    /** Current value of the "prevent duplicates" setting. */
    private val preventDuplicates: suspend () -> Boolean,
    private val sessionIdProvider: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * Scans are ingested one at a time: duplicate detection and HIBC pairing both look at what
     * is already stored, and every broadcast runs on its own coroutine.
     */
    private val mutex = Mutex()

    /** Returns false when the scan was skipped as a duplicate. */
    suspend fun ingest(rawFromDw: String, labelType: String?): Boolean = mutex.withLock {
        val skipDuplicates = preventDuplicates()

        // Stored with visible GS tokens turned into ASCII 29, as since v1. All other
        // normalisation happens inside CodeRouter.
        val raw = CodeRouter.normalizeGsTokens(rawFromDw)
        val parsed = CodeRouter.parse(raw, labelType)
        val sessionId = sessionIdProvider()
        val now = clock()

        fun entities(note: String = "", linkedScanId: Long? = null, dedupeKey: String = parsed.dedupeKey()) =
            parsed.toEntities(sessionId, now, raw, labelType, note, linkedScanId, dedupeKey)

        // HIBC printed as two symbols: a primary and a secondary scanned one after the other
        // (either order) are stored linked and handled as one label.
        val structure = HibcPairs.structure(parsed)
        if (structure == Structure.PRIMARY || structure == Structure.SECONDARY) {
            val previous = repository.latestInSession(sessionId)
            if (previous != null && canPair(previous, parsed)) {
                val previousIsPrimary = HibcPairs.structure(previous.code) == Structure.PRIMARY
                val pairKey = if (previousIsPrimary) HibcPairs.combine(previous.code, parsed).dedupeKey()
                else HibcPairs.combine(parsed, previous.code).dedupeKey()

                if (skipDuplicates && repository.existsDedupeKey(pairKey)) {
                    // This label is already stored (as a pair or as one concatenated symbol), so
                    // the half scanned just before is a duplicate too. Its content stays in the
                    // stored label; only an annotated half is kept.
                    if (previous.note.isBlank()) repository.delete(previous.id)
                    return false
                }
                if (previousIsPrimary) {
                    val (scan, fields) = entities(linkedScanId = previous.id, dedupeKey = pairKey)
                    repository.insert(scan, fields)
                } else {
                    val (scan, fields) = entities(note = previous.note)
                    repository.insertPrimaryAndLink(scan, fields, secondaryId = previous.id, pairDedupeKey = pairKey)
                }
                return true
            }
            // A primary alone is not a whole label yet (its lot/serial usually follows), so it
            // is never skipped as a duplicate.
            if (structure == Structure.PRIMARY) {
                val (scan, fields) = entities()
                repository.insert(scan, fields)
                return true
            }
        }

        // Same label = same content, however the scanner delivered it (AIM prefix, (AI) form).
        if (skipDuplicates && repository.existsDedupeKey(parsed.dedupeKey())) return false

        val (scan, fields) = entities()
        repository.insert(scan, fields)
        true
    }

    /** [previous] is the other, still unlinked half of the same HIBC label as [new]. */
    private suspend fun canPair(previous: ScanRecord, new: ParsedCode): Boolean {
        if (previous.linkedScanId != null) return false
        if (!HibcPairs.isPair(previous.code, new) && !HibcPairs.isPair(new, previous.code)) return false
        return !repository.isLinkTarget(previous.id)
    }
}
