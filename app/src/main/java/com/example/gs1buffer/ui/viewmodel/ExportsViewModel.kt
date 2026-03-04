package com.example.gs1buffer.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.gs1buffer.di.AppContainer
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import java.io.File
import com.example.gs1buffer.data.SavedExportEntity

class ExportsViewModel(
    private val container: AppContainer
) : ViewModel() {
    val exports = container.savedExportRepository.observeAll()

    fun deleteExport(item: SavedExportEntity) {
        viewModelScope.launch {
            runCatching { File(item.filePath).delete() }
            container.savedExportRepository.deleteById(item.id)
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