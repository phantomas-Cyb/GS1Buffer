package com.example.parsley.datawedge

import com.example.parsley.data.ScanEntity
import com.example.parsley.data.ScanRepository
import com.example.parsley.gs1.Gs1Parser
import com.example.parsley.settings.SettingsStore
import kotlinx.coroutines.flow.first

class ScanIngestor(
    private val repository: ScanRepository,
    private val settingsStore: SettingsStore,
    private val sessionIdProvider: () -> String
) {
    private val parser = Gs1Parser()

    suspend fun ingest(rawFromDw: String, labelType: String?) {
        val settings = settingsStore.settingsFlow.first()

        val normalized = rawFromDw
            .replace("<GS>", Gs1Parser.GS.toString())
            .replace("[GS]", Gs1Parser.GS.toString())

        if (settings.preventDuplicates && repository.existsRaw(normalized)) return

        val parsed = parser.parse(normalized)
        val now = System.currentTimeMillis()

        repository.insert(
            ScanEntity(
                sessionId = sessionIdProvider(),
                timestampEpochMillis = now,
                rawData = normalized,
                gtin = parsed.gtin,
                lot = parsed.lot,
                serial = parsed.serial,      // <-- ADD THIS
                expiry = parsed.expiry,
                mfgDate = parsed.mfgDate,
                note = "",
                unparsedAIs = parsed.unparsedAIs,
                labelType = labelType
            )
        )
    }
}