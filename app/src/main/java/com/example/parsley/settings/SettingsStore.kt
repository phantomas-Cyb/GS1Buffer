package com.example.parsley.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ExportScope { SESSION_ONLY, ALL }

enum class AppLanguage { SYSTEM, EN, CS }

data class AppSettings(
    val preventDuplicates: Boolean = true,
    val exportScope: ExportScope = ExportScope.SESSION_ONLY,
    val language: AppLanguage = AppLanguage.SYSTEM,
)

class SettingsStore(private val context: Context) {
    companion object {
        /**
         * Intent action DataWedge must broadcast to. Fixed because the receiver is declared in
         * the manifest (so scans are buffered even when the app isn't open).
         * Must match the receiver's action in AndroidManifest.xml. Different from the old GS1
         * Buffer app's action, so one DataWedge profile can never feed both apps.
         */
        const val DEFAULT_ACTION = "dev.phantomas.parsley.SCAN"

        private val KEY_DEDUP = booleanPreferencesKey("dedup")
        private val KEY_SCOPE = stringPreferencesKey("export_scope")
        private val KEY_LANG = stringPreferencesKey("language")
        // Retired keys that may still exist on devices (ignored): "dw_action", "raw_mode".
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val defaults = AppSettings()
        AppSettings(
            preventDuplicates = prefs[KEY_DEDUP] ?: defaults.preventDuplicates,
            exportScope = prefs[KEY_SCOPE]
                ?.let { runCatching { ExportScope.valueOf(it) }.getOrNull() }
                ?: defaults.exportScope,
            language = prefs[KEY_LANG]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: defaults.language,
        )
    }

    suspend fun updateDedup(value: Boolean) = update { it[KEY_DEDUP] = value }
    suspend fun updateScope(value: ExportScope) = update { it[KEY_SCOPE] = value.name }
    suspend fun updateLanguage(value: AppLanguage) = update { it[KEY_LANG] = value.name }

    private suspend fun update(block: suspend (MutablePreferences) -> Unit) {
        context.dataStore.edit { prefs -> block(prefs) }
    }
}
