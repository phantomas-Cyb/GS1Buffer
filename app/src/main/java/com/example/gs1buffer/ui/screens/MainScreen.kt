package com.example.gs1buffer.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gs1buffer.LocalAppContainer
import com.example.gs1buffer.R
import com.example.gs1buffer.data.ScanEntity
import com.example.gs1buffer.ui.viewmodel.MainViewModel
import com.example.gs1buffer.ui.viewmodel.MainViewModelFactory
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@SuppressLint("CoroutineCreationDuringComposition")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenExports: () -> Unit,
    shareCsv: (Uri, String) -> Unit
) {
    val container = LocalAppContainer.current
    val vm: MainViewModel = viewModel(factory = MainViewModelFactory(container))
    val state by vm.scans.collectAsState()

    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var confirmClear by remember { mutableStateOf(false) }
    var showExportChoice by remember { mutableStateOf(false) }

    // stringResource() must NOT be called inside semantics { }
    val cdExport = stringResource(R.string.cd_export_csv)
    val cdClear = stringResource(R.string.cd_clear_all)
    val cdSettings = stringResource(R.string.cd_settings)
    val cdHelp = stringResource(R.string.cd_help)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_title)) },
                actions = {
                    IconButton(
                        onClick = { showExportChoice = true },
                        modifier = Modifier.semantics { contentDescription = cdExport }
                    ) { Icon(Icons.Filled.FileUpload, contentDescription = null) }

                    IconButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.semantics { contentDescription = cdClear }
                    ) { Icon(Icons.Filled.DeleteSweep, contentDescription = null) }

                    IconButton(
                        onClick = onOpenExports,
                        modifier = Modifier.semantics { contentDescription = cdHelp }
                    ) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.semantics { contentDescription = cdSettings }
                    ) { Icon(Icons.Filled.Settings, contentDescription = null) }

                    IconButton(
                        onClick = onOpenHelp,
                        modifier = Modifier.semantics { contentDescription = cdHelp }
                    ) { Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null) }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->

        // One LazyColumn for the whole screen => scrolling always works, no weight() needed.
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val last = state.filtered.firstOrNull()

                Text(stringResource(R.string.scans_count, state.filtered.size))

                if (last != null) {
                    val preview = listOfNotNull(
                        last.gtin?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.preview_gtin, it) },
                        last.lot?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.preview_lot, it) },
                        last.serial?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.preview_sn, it) },
                        last.expiry?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.preview_exp, it) }
                    ).joinToString(" • ")

                    Text(
                        text = if (preview.isBlank()) stringResource(R.string.last_unparsed)
                        else stringResource(R.string.last_preview, preview),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = state.filter,
                    onValueChange = vm::setFilter,
                    label = { Text(stringResource(R.string.search_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))
            }

            items(state.filtered, key = { it.id }) { scan ->
                ScanCard(
                    scan = scan,
                    onDelete = { vm.delete(scan) },
                    onNoteChange = { id, note -> vm.updateNote(id, note) }
                )
            }
        }

        if (confirmClear) {
            val clearedMsg = stringResource(R.string.cleared_toast)
            val clearBtn = stringResource(R.string.clear_button)
            val cancelBtn = stringResource(R.string.cancel_button)
            val titleTxt = stringResource(R.string.clear_title)
            val bodyTxt = stringResource(R.string.clear_body)

            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text(titleTxt) },
                text = { Text(bodyTxt) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        vm.clearAll()
                        scope.launch { snackbar.showSnackbar(clearedMsg) }
                    }) { Text(clearBtn) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClear = false }) { Text(cancelBtn) }
                }
            )
        }

        if (showExportChoice) {
            val titleTxt = stringResource(R.string.export_choice_title)
            val bodyTxt = stringResource(R.string.export_choice_body)
            val exportOnlyTxt = stringResource(R.string.export_only_button)
            val saveAndExportTxt = stringResource(R.string.save_and_export_button)
            val cancelTxt = stringResource(R.string.cancel_button)

            AlertDialog(
                onDismissRequest = { showExportChoice = false },
                title = { Text(titleTxt) },
                text = { Text(bodyTxt) },
                confirmButton = {
                    TextButton(onClick = {
                        showExportChoice = false
                        vm.exportCsv(
                            context = context,
                            fileProviderAuthority = context.packageName + ".fileprovider",
                            saveExport = true,
                            onReadyToShare = { uri, name -> shareCsv(uri, name) },
                            onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                        )
                    }) { Text(saveAndExportTxt) }
                },
                dismissButton = {
                        TextButton(onClick = {
                            showExportChoice = false
                            vm.exportCsv(
                                context = context,
                                fileProviderAuthority = context.packageName + ".fileprovider",
                                saveExport = false,
                                onReadyToShare = { uri, name -> shareCsv(uri, name) },
                                onError = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                            )
                        }) { Text(exportOnlyTxt) }

                        TextButton(onClick = { showExportChoice = false }) {
                            Text(cancelTxt)
                        }
                }
            )
        }
    }
}

@Composable
private fun ScanCard(
    scan: ScanEntity,
    onDelete: () -> Unit,
    onNoteChange: (Long, String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    // keep local editable text, reset if DB value changes or item reused
    var noteText by remember(scan.id, scan.note) { mutableStateOf(scan.note) }

    val ts = Instant.ofEpochMilli(scan.timestampEpochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))

    val noteLabel = stringResource(R.string.note_label)

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 88.dp)
            ) {
                Text(
                    text = stringResource(R.string.field_gtin, scan.gtin ?: "—"),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(stringResource(R.string.field_lot, scan.lot ?: "—"))
                Text(stringResource(R.string.field_sn, scan.serial ?: "—"))
                Text(stringResource(R.string.field_exp, scan.expiry ?: "—"))
                Text(stringResource(R.string.field_mfg, scan.mfgDate ?: "—"))

                TextField(
                    value = noteText,
                    onValueChange = { new ->
                        noteText = new
                        onNoteChange(scan.id, new)
                    },
                    label = { Text(noteLabel) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .width(200.dp)
                        .height(48.dp)
                )

                Text(ts, style = MaterialTheme.typography.bodySmall)

                if (expanded) {
                    Spacer(Modifier.height(8.dp))
                    val pretty = buildGs1PrettyCode(scan)
                    Text(stringResource(R.string.gs1_code_label), style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = pretty.ifBlank { stringResource(R.string.last_unparsed) },
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (scan.unparsedAIs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.unparsed_label), style = MaterialTheme.typography.labelMedium)
                        for ((k, v) in scan.unparsedAIs) {
                            Text("$k = $v", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            TextButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .wrapContentSize()
            ) {
                Text(stringResource(R.string.delete_button))
            }


        }
    }
}

private fun buildGs1PrettyCode(scan: ScanEntity): String {
    val sb = StringBuilder()

    val gtin = scan.gtin?.trim().orEmpty()
    if (gtin.isNotEmpty()) sb.append("(01)").append(gtin)

    val lot = scan.lot?.trim().orEmpty()
    if (lot.isNotEmpty()) sb.append("(10)").append(lot)

    val mfgYYMMDD = toYYMMDD(scan.mfgDate)
    if (mfgYYMMDD != null) sb.append("(11)").append(mfgYYMMDD)

    val expYYMMDD = toYYMMDD(scan.expiry)
    if (expYYMMDD != null) sb.append("(17)").append(expYYMMDD)

    val serial = scan.serial?.trim().orEmpty()
    if (serial.isNotEmpty()) sb.append("(21)").append(serial)

    return sb.toString()
}

private fun toYYMMDD(isoDate: String?): String? {
    if (isoDate.isNullOrBlank()) return null
    if (isoDate.length != 10 || isoDate[4] != '-' || isoDate[7] != '-') return null
    val yyyy = isoDate.substring(0, 4)
    val mm = isoDate.substring(5, 7)
    val dd = isoDate.substring(8, 10)
    if (!yyyy.all(Char::isDigit) || !mm.all(Char::isDigit) || !dd.all(Char::isDigit)) return null
    return yyyy.substring(2, 4) + mm + dd
}