package com.example.parsley.datawedge

import com.example.parsley.CodeRouter
import com.example.parsley.data.ScanRepository
import com.example.parsley.data.toEntities
import com.example.parsley.settings.SettingsStore
import kotlinx.coroutines.flow.first

class ScanIngestor(
    private val repository: ScanRepository,
    private val settingsStore: SettingsStore,
    private val sessionIdProvider: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Returns false when the scan was skipped as a duplicate. */
    suspend fun ingest(rawFromDw: String, labelType: String?): Boolean {
        val settings = settingsStore.settingsFlow.first()

        // Stored with visible GS tokens turned into ASCII 29, as since v1. All other
        // normalisation happens inside CodeRouter.
        val raw = CodeRouter.normalizeGsTokens(rawFromDw)
        val parsed = CodeRouter.parse(raw, labelType)

        // Same label = same content, however the scanner delivered it (AIM prefix, (AI) form).
        if (settings.preventDuplicates && repository.existsDedupeKey(parsed.dedupeKey())) return false

        val (scan, fields) = parsed.toEntities(
            sessionId = sessionIdProvider(),
            timestampEpochMillis = clock(),
            rawData = raw,
            labelType = labelType,
        )
        repository.insert(scan, fields)
        return true
    }
}
