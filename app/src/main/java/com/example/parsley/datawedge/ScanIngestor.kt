package com.example.parsley.datawedge

import com.example.parsley.CodeRouter
import com.example.parsley.data.ScanEntity
import com.example.parsley.data.ScanRepository
import com.example.parsley.settings.SettingsStore
import kotlinx.coroutines.flow.first

class ScanIngestor(
    private val repository: ScanRepository,
    private val settingsStore: SettingsStore,
    private val sessionIdProvider: () -> String
) {
    suspend fun ingest(rawFromDw: String, labelType: String?) {
        val settings = settingsStore.settingsFlow.first()

        // Stored and compared for duplicates exactly as before (GS tokens → ASCII 29), so
        // existing rows keep matching. All other normalisation happens inside CodeRouter.
        val raw = CodeRouter.normalizeGsTokens(rawFromDw)

        if (settings.preventDuplicates && repository.existsRaw(raw)) return

        val columns = LegacyScanColumns.from(CodeRouter.parse(raw, labelType))

        repository.insert(
            ScanEntity(
                sessionId = sessionIdProvider(),
                timestampEpochMillis = System.currentTimeMillis(),
                rawData = raw,
                gtin = columns.gtin,
                lot = columns.lot,
                serial = columns.serial,
                expiry = columns.expiry,
                mfgDate = columns.mfgDate,
                note = "",
                unparsedAIs = columns.unparsedAIs,
                labelType = labelType
            )
        )
    }
}
