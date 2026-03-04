package com.example.gs1buffer.di

import android.content.Context
import com.example.gs1buffer.data.AppDatabase
import com.example.gs1buffer.data.ScanRepository
import com.example.gs1buffer.settings.SettingsStore
import com.example.gs1buffer.session.SessionManager
import com.example.gs1buffer.datawedge.ScanIngestor
import com.example.gs1buffer.data.SavedExportRepository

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
