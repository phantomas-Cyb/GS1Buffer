package com.example.gs1buffer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.gs1buffer.Gs1BufferApp
import com.example.gs1buffer.R
import com.example.gs1buffer.settings.AppLanguage
import com.example.gs1buffer.settings.AppSettings
import com.example.gs1buffer.settings.ExportScope
import com.example.gs1buffer.settings.SettingsStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as Gs1BufferApp).container
    val store = container.settingsStore

    val settings by store.settingsFlow.collectAsState(initial = AppSettings())

    val scope = rememberCoroutineScope()

    // Precompute strings (avoid calling stringResource inside non-composable lambdas)
    val title = stringResource(R.string.settings_title)
    val back = stringResource(R.string.back_button)
    val dwTitle = stringResource(R.string.settings_dw_action_title)
    val dwInfo = stringResource(R.string.settings_dw_action_info)

    val dedupLabel = stringResource(R.string.settings_dedup_label)

    val scopeTitle = stringResource(R.string.settings_export_scope_title)
    val scopeSession = stringResource(R.string.settings_scope_session_only)
    val scopeAll = stringResource(R.string.settings_scope_all)

    val langTitle = stringResource(R.string.settings_language_title)
    val langSystem = stringResource(R.string.settings_language_system)
    val langEn = stringResource(R.string.settings_language_en)
    val langCs = stringResource(R.string.settings_language_cs)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { TextButton(onClick = onBack) { Text(back) } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Read-only: the receiver is declared in the manifest with this fixed action, so
            // an editable value here would only let people break scanning.
            Text(dwTitle, style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Text(
                    SettingsStore.DEFAULT_ACTION,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
                )
            }
            Text(dwInfo, style = MaterialTheme.typography.bodyMedium)

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dedupLabel)
                Switch(
                    checked = settings.preventDuplicates,
                    onCheckedChange = { v -> scope.launch { store.updateDedup(v) } }
                )
            }

            HorizontalDivider()

            Text(scopeTitle, style = MaterialTheme.typography.titleMedium)
            ExportScope.entries.forEach { s ->
                val label = if (s == ExportScope.SESSION_ONLY) scopeSession else scopeAll
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label)
                    RadioButton(
                        selected = settings.exportScope == s,
                        onClick = { scope.launch { store.updateScope(s) } }
                    )
                }
            }

            HorizontalDivider()

            Text(langTitle, style = MaterialTheme.typography.titleMedium)
            AppLanguage.entries.forEach { lang ->
                val label = when (lang) {
                    AppLanguage.SYSTEM -> langSystem
                    AppLanguage.EN -> langEn
                    AppLanguage.CS -> langCs
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label)
                    RadioButton(
                        selected = settings.language == lang,
                        onClick = { scope.launch { store.updateLanguage(lang) } }
                    )
                }
            }
        }
    }
}