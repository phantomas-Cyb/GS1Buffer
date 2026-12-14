package com.example.parsley.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.parsley.LocalAppContainer
import com.example.parsley.R
import androidx.compose.material3.MaterialTheme
import com.example.parsley.ui.viewmodel.ExportItem
import com.example.parsley.ui.viewmodel.ExportsViewModel
import com.example.parsley.ui.viewmodel.ExportsViewModelFactory
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val vm: ExportsViewModel = viewModel(factory = ExportsViewModelFactory(container))
    val items by vm.exports.collectAsState()

    var confirmDelete by remember { mutableStateOf<ExportItem?>(null) }

    val titleTxt = stringResource(R.string.exports_title)
    val backTxt = stringResource(R.string.back_button)
    val openChooserTxt = stringResource(R.string.open_csv_chooser)
    val deleteTitleTxt = stringResource(R.string.delete_export_title)
    val deleteBodyPrefixTxt = stringResource(R.string.delete_export_body_prefix)
    val deleteUnsavedBodyPrefixTxt = stringResource(R.string.delete_unsaved_export_body_prefix)
    val deleteBtnTxt = stringResource(R.string.delete_button)
    val cancelBtnTxt = stringResource(R.string.cancel_button)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titleTxt) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(backTxt)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items, key = { it.key }) { item ->
                ExportCard(
                    item = item,
                    onKeep = { if (item is ExportItem.Unsaved) vm.keep(item) },
                    onOpen = {
                        val file = File(item.filePath)
                        if (!file.exists()) return@ExportCard

                        val uri = FileProvider.getUriForFile(
                            context,
                            context.packageName + ".fileprovider",
                            file
                        )

                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "text/csv")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, openChooserTxt))
                    },
                    onDelete = { confirmDelete = item }
                )
            }
        }

        val itemToDelete = confirmDelete
        if (itemToDelete != null) {
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text(deleteTitleTxt) },
                text = {
                    val prefix = if (itemToDelete is ExportItem.Unsaved) deleteUnsavedBodyPrefixTxt else deleteBodyPrefixTxt
                    Text("$prefix\n\n${itemToDelete.fileName}")
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.delete(itemToDelete)
                        confirmDelete = null
                    }) {
                        Text(deleteBtnTxt)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = null }) {
                        Text(cancelBtnTxt)
                    }
                }
            )
        }
    }
}

@Composable
private fun ExportCard(
    item: ExportItem,
    onKeep: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    fun format(millis: Long, pattern: String) = Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern))
    val ts = format(item.createdAtEpochMillis, "yyyy-MM-dd HH:mm:ss")

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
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
                Text(item.fileName)
                Text(ts)
                if (item is ExportItem.Unsaved) {
                    // The scans of this file may exist nowhere else: say clearly when it goes.
                    Text(
                        stringResource(
                            R.string.export_unsaved_note,
                            format(item.deleteAfterEpochMillis, "yyyy-MM-dd"),
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .wrapContentSize(),
                horizontalAlignment = Alignment.End,
            ) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.delete_button))
                }
                if (item is ExportItem.Unsaved) {
                    TextButton(onClick = onKeep) {
                        Text(stringResource(R.string.keep_export_button))
                    }
                }
            }
        }
    }
}