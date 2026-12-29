package dev.msritian.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.msritian.updates.UpdateModel
import dev.msritian.updates.UpdateState
import dev.msritian.updates.installerIntent
import java.util.Locale

@Composable
internal fun AppUpdateDialog(model: UpdateModel) {
    val state = model.state
    if (state == UpdateState.Idle) return
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        (model.state as? UpdateState.Available)?.let { model.download(it.release) }
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val allowed = remember(state, lifecycle) {
        state is UpdateState.Ready && context.packageManager.canRequestPackageInstalls()
    }
    val title = when (state) {
        is UpdateState.Available -> "Update available"
        is UpdateState.Current -> "You’re up to date"
        is UpdateState.Downloading -> if (state.percent == 100) "Verifying update…" else "Downloading update"
        is UpdateState.Failure -> "Update unavailable"
        is UpdateState.Ready -> "Update verified"
        else -> "Checking for updates…"
    }
    AppAlertDialog(
        onDismissRequest = { if (state !is UpdateState.Downloading) model.dismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    is UpdateState.Available -> {
                        val release = state.release
                        Text("MSRITian v${release.version} · " +
                            String.format(Locale.ROOT, "%.1f MB", release.size / 1_000_000.0),
                            style = MaterialTheme.typography.titleMedium)
                        if (release.notes.isNotBlank()) Text(release.notes)
                        Text("Download from GitHub. Android will ask you to confirm installation.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Downloading -> {
                        LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth(), trackColor = MsritianTheme.colors.control)
                        Text("${state.percent}% · You can switch apps. After pausing, resume from Profile → Settings → About → Check for updates.")
                        if (!context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) {
                            Text("Notifications are off. Return here to check progress.")
                        }
                    }
                    is UpdateState.Current -> Text("MSRITian v${state.version} is installed. No newer stable release is available.")
                    is UpdateState.Failure -> Text(state.message)
                    is UpdateState.Ready -> Text(if (allowed)
                        "MSRITian v${state.version} is ready. Confirm the update in Android to keep your saved data."
                        else "To install v${state.version}, allow installs from MSRITian in Android settings. Then come back and tap Install.")
                    else -> LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = MsritianTheme.colors.control)
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available -> PrimaryButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else model.download(state.release)
                }) { Text(if (state.resume) "Resume update" else "Update now") }
                is UpdateState.Ready -> PrimaryButton(onClick = {
                    try {
                        if (allowed) {
                            check(state.file.isFile)
                            context.startActivity(installerIntent(context, state.file))
                            model.dismiss()
                        } else {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${context.packageName}")))
                        }
                    } catch (_: Exception) {
                        model.installerFailed()
                    }
                }) { Text(if (allowed) "Install" else "Open settings") }
                is UpdateState.Failure -> TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = {
                    model.dismiss()
                    model.check(automatic = false)
                }) { Text("Try again") }
                is UpdateState.Current -> TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = model::dismiss) { Text("Done") }
                else -> Unit
            }
        },
        dismissButton = {
            if (state !is UpdateState.Current) {
                TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = model::dismiss) {
                    Text(when (state) {
                        is UpdateState.Available, is UpdateState.Ready -> "Later"
                        is UpdateState.Failure -> "Close"
                        is UpdateState.Downloading -> "Pause"
                        else -> "Cancel"
                    })
                }
            }
        },
    )
}
