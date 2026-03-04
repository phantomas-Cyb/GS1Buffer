package com.example.gs1buffer.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class RawExportMode { PRESERVE, REPLACE_GS, REMOVE_GS }
enum class ExportScope { SESSION_ONLY, ALL }

// New
enum class AppLanguage { SYSTEM, EN, CS }

data class AppSettings(
    val dataWedgeAction: String,
    val preventDuplicates: Boolean,
    val rawExportMode: RawExportMode,
    val exportScope: ExportScope,
    val language: AppLanguage // New
)

class SettingsStore(private val context: Context) {
    companion object {
        const val DEFAULT_ACTION = "com.example.gs1buffer.SCAN"

        private val KEY_ACTION = stringPreferencesKey("dw_action")
        private val KEY_DEDUP = booleanPreferencesKey("dedup")
        private val KEY_RAW_MODE = stringPreferencesKey("raw_mode")
        private val KEY_SCOPE = stringPreferencesKey("export_scope")

        // New
        private val KEY_LANG = stringPreferencesKey("language")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            dataWedgeAction = prefs[KEY_ACTION] ?: DEFAULT_ACTION,
            preventDuplicates = prefs[KEY_DEDUP] ?: true,
            rawExportMode = runCatching {
                RawExportMode.valueOf(prefs[KEY_RAW_MODE] ?: RawExportMode.REPLACE_GS.name)
            }.getOrDefault(RawExportMode.REPLACE_GS),
            exportScope = runCatching {
                ExportScope.valueOf(prefs[KEY_SCOPE] ?: ExportScope.SESSION_ONLY.name)
            }.getOrDefault(ExportScope.ALL),

            // New
            language = runCatching {
                AppLanguage.valueOf(prefs[KEY_LANG] ?: AppLanguage.SYSTEM.name)
            }.getOrDefault(AppLanguage.SYSTEM)
        )
    }

    suspend fun updateAction(value: String) = update { it[KEY_ACTION] = value.trim() }
    suspend fun updateDedup(value: Boolean) = update { it[KEY_DEDUP] = value }
    suspend fun updateRawMode(value: RawExportMode) = update { it[KEY_RAW_MODE] = value.name }
    suspend fun updateScope(value: ExportScope) = update { it[KEY_SCOPE] = value.name }

    // New
    suspend fun updateLanguage(value: AppLanguage) = update { it[KEY_LANG] = value.name }

    private suspend fun update(block: suspend (MutablePreferences) -> Unit) {
        context.dataStore.edit { prefs -> block(prefs) }
    }
}