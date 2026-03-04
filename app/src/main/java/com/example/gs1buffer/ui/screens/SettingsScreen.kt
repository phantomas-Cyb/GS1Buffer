package com.example.gs1buffer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gs1buffer.Gs1BufferApp
import com.example.gs1buffer.R
import com.example.gs1buffer.settings.AppLanguage
import com.example.gs1buffer.settings.AppSettings
import com.example.gs1buffer.settings.ExportScope
import com.example.gs1buffer.settings.RawExportMode
import com.example.gs1buffer.settings.SettingsStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as Gs1BufferApp).container
    val store = container.settingsStore

    val settings by store.settingsFlow.collectAsState(
        initial = AppSettings(
            dataWedgeAction = SettingsStore.DEFAULT_ACTION,
            preventDuplicates = true,
            rawExportMode = RawExportMode.REPLACE_GS,
            exportScope = ExportScope.SESSION_ONLY,
            language = AppLanguage.SYSTEM
        )
    )

    val scope = rememberCoroutineScope()
    var actionText by remember(settings.dataWedgeAction) { mutableStateOf(settings.dataWedgeAction) }

    // Precompute strings (avoid calling stringResource inside non-composable lambdas)
    val title = stringResource(R.string.settings_title)
    val back = stringResource(R.string.back_button)
    val dwLabel = stringResource(R.string.settings_dw_action_label)
    val save = stringResource(R.string.save_button)
    val dwHint = stringResource(R.string.settings_dw_action_hint)

    val dedupLabel = stringResource(R.string.settings_dedup_label)

    val rawTitle = stringResource(R.string.settings_raw_export_title)
    val rawPreserve = stringResource(R.string.settings_raw_preserve)
    val rawReplace = stringResource(R.string.settings_raw_replace)
    val rawRemove = stringResource(R.string.settings_raw_remove)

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
            Text(dwLabel, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = actionText,
                onValueChange = { actionText = it },
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch { store.updateAction(actionText) } }) {
                    Text(save)
                }
            }
            Text(dwHint)

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dedupLabel)
                Switch(
                    checked = settings.preventDuplicates,
                    onCheckedChange = { v -> scope.launch { store.updateDedup(v) } }
                )
            }

            HorizontalDivider()

            Text(rawTitle, style = MaterialTheme.typography.titleMedium)
            RawExportMode.entries.forEach { mode ->
                val label = when (mode) {
                    RawExportMode.PRESERVE -> rawPreserve
                    RawExportMode.REPLACE_GS -> rawReplace
                    RawExportMode.REMOVE_GS -> rawRemove
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label)
                    RadioButton(
                        selected = settings.rawExportMode == mode,
                        onClick = { scope.launch { store.updateRawMode(mode) } }
                    )
                }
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