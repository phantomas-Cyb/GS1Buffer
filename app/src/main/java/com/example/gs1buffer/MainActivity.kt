package com.example.gs1buffer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.gs1buffer.di.AppContainer
import com.example.gs1buffer.ui.AppNav
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.example.gs1buffer.settings.AppLanguage
import com.example.gs1buffer.ui.theme.GS1BufferTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer not provided")
}

class MainActivity : ComponentActivity() {

    private val container: AppContainer by lazy {
        (application as Gs1BufferApp).container
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Apply per-app language whenever it changes
        lifecycleScope.launch {
            container.settingsStore.settingsFlow
                .map { it.language }
                .distinctUntilChanged()
                .collect { lang ->
                    val locales = when (lang) {
                        AppLanguage.CS -> LocaleListCompat.forLanguageTags("cs")
                        AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
                        AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                    }
                    AppCompatDelegate.setApplicationLocales(locales)
                }
        }

        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                GS1BufferTheme {
                    Surface {
                        AppNav(
                            shareCsv = { uri, displayName ->
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "*/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, displayName)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(Intent.createChooser(send, "Share CSV"))
                            }
                        )
                    }
                }
            }
        }
    }
}
