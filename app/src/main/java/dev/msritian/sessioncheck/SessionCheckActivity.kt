package dev.msritian.sessioncheck

import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.TertiaryButton
import dev.msritian.R
import dev.msritian.openPortal
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.msritian.ui.DashboardTheme
import dev.msritian.ui.AccentColor
import dev.msritian.ui.SharedPreferencesThemeCache
import dev.msritian.ui.BrandHeader
import dev.msritian.ui.Title

class SessionCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val accent = SharedPreferencesThemeCache(applicationContext).readAccent()?.value ?: AccentColor.DEFAULT
        setContent {
            val dark = intent.getBooleanExtra("dark", isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            DashboardTheme(dark, accent) {
                var showError by remember { mutableStateOf(false) }
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        BrandHeader(false)
                        TertiaryButton(onClick = ::finish) { Text("Back") }
                        Title(stringResource(R.string.title))
                        Text(stringResource(R.string.intro))
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.instructions))
                                Text(stringResource(R.string.privacy), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        PrimaryButton(onClick = { showError = !openPortal() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.action))
                        }
                        if (showError) Text(stringResource(R.string.browser_needed), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
