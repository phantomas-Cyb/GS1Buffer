package com.example.gs1buffer.ui.screens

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
import com.example.gs1buffer.LocalAppContainer
import com.example.gs1buffer.R
import com.example.gs1buffer.data.SavedExportEntity
import com.example.gs1buffer.ui.viewmodel.ExportsViewModel
import com.example.gs1buffer.ui.viewmodel.ExportsViewModelFactory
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
    val items by vm.exports.collectAsState(initial = emptyList())

    var confirmDelete by remember { mutableStateOf<SavedExportEntity?>(null) }

    val titleTxt = stringResource(R.string.exports_title)
    val backTxt = stringResource(R.string.back_button)
    val openChooserTxt = stringResource(R.string.open_csv_chooser)
    val deleteTitleTxt = stringResource(R.string.delete_export_title)
    val deleteBodyPrefixTxt = stringResource(R.string.delete_export_body_prefix)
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
            items(items, key = { it.id }) { item ->
                ExportCard(
                    item = item,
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
                text = { Text("$deleteBodyPrefixTxt\n\n${itemToDelete.fileName}") },
                confirmButton = {
                    TextButton(onClick = {
                        vm.deleteExport(itemToDelete)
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
    item: SavedExportEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val ts = Instant.ofEpochMilli(item.createdAtEpochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))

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