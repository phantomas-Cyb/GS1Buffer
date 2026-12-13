package com.example.parsley.di

import android.content.Context
import com.example.parsley.data.AppDatabase
import com.example.parsley.data.ScanRepository
import com.example.parsley.settings.SettingsStore
import com.example.parsley.session.SessionManager
import com.example.parsley.datawedge.ScanIngestor
import com.example.parsley.data.SavedExportRepository

class AppContainer(appContext: Context) {
    private val context = appContext.applicationContext

    val sessionManager = SessionManager()

    val db: AppDatabase = AppDatabase.build(context)
    val repository = ScanRepository(db.scanDao())

    val settingsStore = SettingsStore(context)

    val ingestor = ScanIngestor(
        repository = repository,
        settingsStore = settingsStore,
        sessionIdProvider = { sessionManager.sessionId }
    )

    val savedExportRepository = SavedExportRepository(db.savedExportDao())
}
