package com.example.gs1buffer.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.gs1buffer.di.AppContainer

class MainViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MainViewModel(
            repository = container.repository,
            settingsStore = container.settingsStore,
            sessionIdProvider = { container.sessionManager.sessionId },
            savedExportRepository = container.savedExportRepository
            ) as T
    }
}
