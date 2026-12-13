package com.example.gs1buffer.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gs1buffer.data.ScanEntity
import com.example.gs1buffer.data.ScanRepository
import com.example.gs1buffer.export.CsvExporter
import com.example.gs1buffer.settings.ExportScope
import com.example.gs1buffer.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val allScans: List<ScanEntity> = emptyList(),
    val filter: String = ""
) {
    val filtered: List<ScanEntity> =
        if (filter.isBlank()) allScans
        else allScans.filter {
            val f = filter.trim()
            (it.gtin?.contains(f, ignoreCase = true) == true) ||
                    (it.lot?.contains(f, ignoreCase = true) == true) ||
                    it.rawData.contains(f, ignoreCase = true)
        }
}

class MainViewModel(
    private val repository: ScanRepository,
    private val settingsStore: SettingsStore,
    private val sessionIdProvider: () -> String,
    private val savedExportRepository: com.example.gs1buffer.data.SavedExportRepository
) : ViewModel() {

    private val filter = MutableStateFlow("")

    val scans: StateFlow<UiState> = combine(
        repository.observeAll(),
        filter
    ) { list, f -> UiState(allScans = list, filter = f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun setFilter(value: String) { filter.value = value }

    fun delete(scan: ScanEntity) = viewModelScope.launch { repository.delete(scan) }
    fun clearAll() = viewModelScope.launch { repository.clearAll() }

    fun exportCsv(
        context: Context,
        fileProviderAuthority: String,
        saveExport: Boolean,
        onReadyToShare: (Uri, String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val settings = settingsStore.settingsFlow.first()

            val list = when (settings.exportScope) {
                ExportScope.ALL -> repository.listAll()
                ExportScope.SESSION_ONLY -> repository.listBySession(sessionIdProvider())
            }

            if (list.isEmpty()) {
                onError("Nothing to export.")
                return@launch
            }

            runCatching {
                val result = withContext(Dispatchers.IO) {
                    CsvExporter().export(
                        context = context,
                        authority = fileProviderAuthority,
                        scans = list,
                    )
                }

                if (saveExport) {
                    savedExportRepository.insert(
                        fileName = result.file.name,
                        filePath = result.file.absolutePath,
                        createdAtEpochMillis = System.currentTimeMillis()
                    )
                }
                // Remove only the scans that are in the written file. Scans from other
                // sessions (SESSION_ONLY scope) and scans that arrived during the export stay.
                repository.deleteByIds(list.map { it.id })

                onReadyToShare(result.uriString.toUri(), result.file.name)
            }.onFailure {
                onError("Export failed: ${it.message ?: "unknown error"}")
            }
        }
    }

    fun updateNote(id: Long, note: String) {
        viewModelScope.launch {
            repository.updateNote(id, note)
        }
    }
}
