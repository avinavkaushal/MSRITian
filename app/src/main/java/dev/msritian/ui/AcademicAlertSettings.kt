package dev.msritian.ui

import android.Manifest
import android.os.Build
import dev.msritian.reminders.openNotificationSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.msritian.history.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val SettingsNotificationRowHeight = 58.dp

@Composable
internal fun AcademicAlertSettings(account: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var optedIn by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(checkAcademicNotificationStatus(context)) }
    var denied by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        status = checkAcademicNotificationStatus(context)
        onPauseOrDispose {}
    }
    LaunchedEffect(retry) {
        try {
            val store = AcademicChangeManager.resolveStoreForContext(context)
            optedIn = withContext(Dispatchers.IO) { store.isNotificationsOptedIn(account) }
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    fun save(enabled: Boolean) {
        saving = true
        scope.launch {
            try {
                AcademicChangeManager.setNotificationsOptedIn(context, account, enabled)
                optedIn = enabled
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        status = checkAcademicNotificationStatus(context)
        denied = !granted
        if (granted && status.canPost) save(true)
    }
    if (failed) {
        NoticeBanner(tone = NoticeTone.ERROR) {
            Text("Couldn’t load academic alert settings.")
            TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { failed = false; retry++ }) { Text("Retry") }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = SettingsNotificationRowHeight).toggleable(
            value = optedIn, enabled = loaded && !saving, role = Role.Switch,
            interactionSource = null, indication = null,
            onValueChange = tactileToggle { enable ->
                when {
                    !enable || status.canPost -> save(enable)
                    Build.VERSION.SDK_INT >= 33 && !status.permissionGranted ->
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> denied = true
                }
            },
        ).padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InfoLabel("Academic alerts",
            "Get notified when a refresh finds new or corrected marks or attendance for this account.",
            Modifier.weight(1f))
        if (loaded) {
            Switch(checked = optedIn, onCheckedChange = null, colors = settingsSwitchColors())
        } else {
            Spacer(Modifier.size(52.dp, 48.dp))
        }
    }
    if (!status.canPost && (denied || optedIn || status.permissionGranted)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 5.dp)) {
            Text("Android is blocking academic alerts.")
            TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = {
                openNotificationSettings(context, ACADEMIC_CHANGES_CHANNEL_ID)
            }) { Text("Open notification settings") }
        }
    }
}

@Composable
internal fun settingsSwitchColors(): SwitchColors {
    val colors = MsritianTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = colors.onAccent,
        checkedTrackColor = colors.accent,
        uncheckedThumbColor = colors.text,
        uncheckedTrackColor = colors.controls,
        uncheckedBorderColor = colors.muted,
    )
}
