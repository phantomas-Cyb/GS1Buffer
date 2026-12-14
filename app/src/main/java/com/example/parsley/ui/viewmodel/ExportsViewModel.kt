package com.example.parsley.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.parsley.data.SavedExportEntity
import com.example.parsley.di.AppContainer
import com.example.parsley.export.UnsavedExports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One row of the Exports screen. */
sealed interface ExportItem {
    val key: String
    val fileName: String
    val filePath: String
    val createdAtEpochMillis: Long

    data class Saved(val entity: SavedExportEntity) : ExportItem {
        override val key get() = "saved:${entity.id}"
        override val fileName get() = entity.fileName
        override val filePath get() = entity.filePath
        override val createdAtEpochMillis get() = entity.createdAtEpochMillis
    }

    /** "Export only" file, deleted automatically after [deleteAfterEpochMillis]. */
    data class Unsaved(val unsaved: UnsavedExports.Unsaved) : ExportItem {
        override val key get() = "file:${unsaved.file.absolutePath}"
        override val fileName: String get() = unsaved.file.name
        override val filePath: String get() = unsaved.file.absolutePath
        override val createdAtEpochMillis get() = unsaved.createdAtEpochMillis
        val deleteAfterEpochMillis get() = unsaved.deleteAfterEpochMillis
    }
}

class ExportsViewModel(
    private val container: AppContainer
) : ViewModel() {

    /** Bumped whenever files change outside the database (delete / keep). */
    private val filesChanged = MutableStateFlow(0)

    val exports: StateFlow<List<ExportItem>> =
        combine(container.savedExportRepository.observeAll(), filesChanged) { saved, _ ->
            val dir = container.exportDir()
            val unsaved = if (dir == null) emptyList()
            else UnsavedExports.purgeExpired(dir, saved.map { it.filePath }, System.currentTimeMillis())
            (saved.map { ExportItem.Saved(it) } + unsaved.map { ExportItem.Unsaved(it) })
                .sortedByDescending { it.createdAtEpochMillis }
        }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(item: ExportItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { File(item.filePath).delete() } }
            when (item) {
                is ExportItem.Saved -> container.savedExportRepository.deleteById(item.entity.id)
                is ExportItem.Unsaved -> filesChanged.value++
            }
        }
    }

    /** Turns an unsaved export into a saved one, so it is no longer deleted automatically. */
    fun keep(item: ExportItem.Unsaved) {
        viewModelScope.launch {
            container.savedExportRepository.insert(
                fileName = item.fileName,
                filePath = item.filePath,
                createdAtEpochMillis = item.createdAtEpochMillis,
            )
        }
    }
}

class ExportsViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return ExportsViewModel(container) as T
    }
}
