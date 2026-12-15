package dev.msritian.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.msritian.DemoShareActivity
import dev.msritian.data.isPortal
import dev.msritian.portal.LinkState
import dev.msritian.portal.SyncLink
import dev.msritian.portal.SyncService
import dev.msritian.portal.SyncVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun PortalSyncFallback(model: DashboardModel, busy: Boolean) {
    val context = LocalContext.current
    val vault = remember { SyncVault(context) }
    val link by SyncLink.state.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    var setup by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(vault.configured) }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val service = Intent(context, SyncService::class.java)
    fun launch(code: String? = null) {
        error = ""
        val semester = state.profile?.takeIf { it.isPortal }?.semester ?: 0
        service.putExtra("setup", code).putExtra("semester", semester)
            .putExtra("omit", context.getSharedPreferences("sync-options", 0).getBoolean("omit", false))
        runCatching { context.startForegroundService(service) }.onFailure { error = "Could not start sync" }
    }
    LaunchedEffect(link.ready) {
        val id = link.ready ?: return@LaunchedEffect
        SyncLink.state.value = link.copy(ready = null)
        try {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://parents.msrit.edu/newparents/#msritian-sync=$id"),
                ).setPackage("org.mozilla.firefox").addCategory(Intent.CATEGORY_BROWSABLE),
            )
        } catch (_: Exception) {
            context.stopService(service)
            error = "Install Firefox to use semester sync."
        }
    }
    val life by lifecycle.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(link.pending, life) {
        if (life != Lifecycle.State.RESUMED) return@LaunchedEffect
        val pending = link.pending ?: return@LaunchedEffect
        SyncLink.state.value = LinkState()
        context.startActivity(
            Intent(context, DemoShareActivity::class.java).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, pending),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (link.running) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            TertiaryButton(onClick = { context.stopService(service) }) { Text("Cancel Firefox sync") }
        } else {
            SecondaryButton(
                enabled = !busy,
                onClick = {
                    when {
                        !configured -> setup = true
                        !vault.paired -> pairCode = SyncLink.code()
                        else -> launch()
                    }
                },
            ) {
                Text(if (configured) "Firefox sync (fallback)" else "Set up Firefox fallback")
            }
            if (configured) TertiaryButton(onClick = { setup = true }, enabled = !busy) { Text("Manage") }
        }
    }
    if (link.message.isNotEmpty()) Text(link.message, style = MaterialTheme.typography.bodySmall)
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
    if (setup) {
        var editing by remember { mutableStateOf(false) }
        var usn by remember { mutableStateOf("") }
        var dob by remember { mutableStateOf("") }
        var warning by remember { mutableStateOf("") }
        val prefs = remember { context.getSharedPreferences("sync-options", 0) }
        var omit by remember { mutableStateOf(prefs.getBoolean("omit", false)) }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) setup = false },
            properties = secure,
            title = { Text("Firefox sync") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!configured || editing) {
                        Text("Save your USN and date of birth encrypted on this phone. Firefox fills them only when you start sync. Complete both checks on the portal.")
                        AppTextField(
                            usn, { usn = it.trim().take(16) }, singleLine = true,
                            label = { Text("USN · match portal case") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        )
                        AppTextField(
                            dob, { dob = it.filter(Char::isDigit).take(8) }, singleLine = true,
                            label = { Text("Date of birth · DDMMYYYY") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                    } else {
                        Text("Your login details are encrypted on this phone. Forgetting them leaves saved courses intact.")
                        TertiaryButton(onClick = { editing = true }) { Text("Update login details") }
                        TertiaryButton(onClick = { vault.unpair(); setup = false; pairCode = SyncLink.code() }) { Text("Pair Firefox again") }
                        TertiaryButton(onClick = { vault.forget(); prefs.edit().clear().apply(); configured = false; setup = false }) { Text("Forget login details") }
                    }
                    Text("Matching semester records update automatically. A changed course list opens a review.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(omit, { omit = it })
                        Text("Skip future dates automatically. Keep the reported percentage.")
                    }
                    if (warning.isNotEmpty()) Text(warning, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TertiaryButton(
                    enabled = !saving,
                    onClick = {
                        val first = !configured
                        saving = true
                        scope.launch {
                            val ok = runCatching {
                                if (first || editing) {
                                    require(dob.length == 8)
                                    val date = LocalDate.of(dob.takeLast(4).toInt(), dob.substring(2, 4).toInt(), dob.take(2).toInt())
                                    withContext(Dispatchers.IO) { vault.configure(usn, date) }
                                }
                            }.isSuccess
                            saving = false
                            if (ok) {
                                prefs.edit().putBoolean("omit", omit).apply()
                                configured = true
                                setup = false
                                if (first) pairCode = SyncLink.code()
                            } else {
                                warning = "Check your USN and date of birth, then try again."
                            }
                        }
                    },
                ) { Text(if (editing) "Update details" else if (configured) "Done" else "Save and pair") }
            },
            dismissButton = { TertiaryButton(onClick = { setup = false }) { Text("Cancel") } },
        )
    }
    pairCode?.let { code ->
        AlertDialog(
            onDismissRequest = { pairCode = null },
            properties = secure,
            title = { Text("Pair once with Firefox") },
            text = {
                Column(Modifier.padding(top = 4.dp)) {
                    Text("Remember this temporary pairing code. Enter it only in the MSRITian panel on parents.msrit.edu.")
                    Text(code, style = MaterialTheme.typography.headlineLarge)
                    Text("This is separate from the portal verification code.")
                }
            },
            confirmButton = { TertiaryButton(onClick = { pairCode = null; launch(code) }) { Text("Open Firefox") } },
            dismissButton = { TertiaryButton(onClick = { pairCode = null }) { Text("Cancel") } },
        )
    }
}
