package com.example.parsley.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.parsley.R
import com.example.parsley.settings.SettingsStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back_button)) } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.dw_setup_title), style = MaterialTheme.typography.titleMedium)

            Text(stringResource(R.string.dw_step_1))
            Text(stringResource(R.string.dw_step_2, LocalContext.current.packageName))
            Text(stringResource(R.string.dw_step_3))
            Text(stringResource(R.string.dw_step_4))
            Text(stringResource(R.string.dw_step_5))
            Text(stringResource(R.string.dw_step_5a))
            Text(stringResource(R.string.dw_step_5b))
            Text(stringResource(R.string.dw_step_5c, SettingsStore.DEFAULT_ACTION))
            Text(stringResource(R.string.dw_step_5d, LocalContext.current.packageName))
            Text(stringResource(R.string.dw_step_5e))

            HorizontalDivider()

            Text(stringResource(R.string.parsing_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.parsing_fixed))
            Text(stringResource(R.string.parsing_variable))
            Text(stringResource(R.string.parsing_dates))
            Text(stringResource(R.string.parsing_hibc))

            HorizontalDivider()

            Text(stringResource(R.string.example_raw_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.example_raw_value))
            Text(stringResource(R.string.example_expected))
            Text(stringResource(R.string.example_gtin))
            Text(stringResource(R.string.example_lot))
            Text(stringResource(R.string.example_exp))
            Text(stringResource(R.string.example_mfg))
        }
    }
}