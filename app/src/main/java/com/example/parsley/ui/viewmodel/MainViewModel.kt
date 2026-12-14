package com.example.parsley.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.parsley.data.ScanRecord
import com.example.parsley.data.ScanRepository
import com.example.parsley.data.groupHibcPairs
import com.example.parsley.export.CsvExporter
import com.example.parsley.export.UnsavedExports
import com.example.parsley.settings.ExportScope
import com.example.parsley.settings.SettingsStore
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
    val allScans: List<ScanRecord> = emptyList(),
    val filter: String = ""
) {
    val filtered: List<ScanRecord> =
        if (filter.isBlank()) allScans
        else allScans.filter {
            val f = filter.trim()
            (it.productId?.contains(f, ignoreCase = true) == true) ||
                    (it.lot?.contains(f, ignoreCase = true) == true) ||
                    (it.serial?.contains(f, ignoreCase = true) == true) ||
                    it.allRawData.contains(f, ignoreCase = true)
        }
}

class MainViewModel(
    private val repository: ScanRepository,
    private val settingsStore: SettingsStore,
    private val sessionIdProvider: () -> String,
    private val savedExportRepository: com.example.parsley.data.SavedExportRepository
) : ViewModel() {

    private val filter = MutableStateFlow("")

    val scans: StateFlow<UiState> = combine(
        repository.observeAll(),
        filter
    ) { list, f -> UiState(allScans = list.groupHibcPairs(), filter = f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    fun setFilter(value: String) { filter.value = value }

    /** Deletes the item: both rows of an HIBC pair. */
    fun delete(scan: ScanRecord) = viewModelScope.launch { repository.deleteByIds(scan.ids) }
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
            }.groupHibcPairs() // an HIBC pair is one row in the file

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
                repository.deleteByIds(list.flatMap { it.ids })

                // Unsaved ("Export only") files are listed for 7 days, then removed.
                val savedPaths = savedExportRepository.observeAll().first().map { it.filePath }
                withContext(Dispatchers.IO) {
                    UnsavedExports.purgeExpired(result.file.parentFile ?: result.file, savedPaths, System.currentTimeMillis())
                }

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
