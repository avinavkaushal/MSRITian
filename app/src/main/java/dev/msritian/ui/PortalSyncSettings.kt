package dev.msritian.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.msritian.portal.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
internal fun PortalSyncSettings(account: String, success: Long?, busy: Boolean) {
    val context = LocalContext.current
    var automatic by remember { mutableStateOf(ForegroundSyncWindow.enabled(context)) }
    var now by remember { mutableLongStateOf(PortalSyncEnvironment.clock().millis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = PortalSyncEnvironment.clock().millis()
        }
    }
    val limit = FailedSync.read(context, account)
    val remaining = maxOf(limit.remaining(now), syncWaitSeconds(success, now))
    val next = maxOf(success ?: 0, limit.at) + AUTO_INTERVAL
    val date = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm").withZone(ZoneId.systemDefault())
    val schedule = when {
        !automatic -> "Manual sync only"
        limit.review -> "Paused after a portal restriction. Check portal access before syncing manually to resume."
        success == null -> "Available after your first successful sync"
        else -> "On app open, at most every 12 hours"
    }
    GroupedListCard {
        SettingsToggle("Automatic sync", schedule, "automatic_sync", automatic, !busy, Modifier.tourAnchor(QuickTourStep.SYNC)) {
            ForegroundSyncWindow.setEnabled(context, it)
            automatic = it
        }
        HairlineDivider(startIndent = 16.dp)
        GroupedRow(if (remaining > 0) cooldownText(context, account, remaining) else "Manual sync available",
            subtitle = buildList {
                success?.let { add("Last saved · " + date.format(Instant.ofEpochMilli(it))) }
                if (automatic && !limit.review && success != null) {
                    val earliest = maxOf(next, now + remaining * 1000L)
                    add(if (earliest <= now) "Automatic sync eligible on next open"
                        else "Automatic sync after " + date.format(Instant.ofEpochMilli(earliest)))
                }
            }.joinToString("\n"))
    }
}

@Composable
internal fun SettingsToggle(title: String, subtitle: String, tag: String, checked: Boolean,
                            enabled: Boolean, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    GroupedRow(title, modifier.testTag(tag).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = tactileToggle(change)),
        subtitle = subtitle, enabled = enabled,
        trailing = { Switch(checked, null, enabled = enabled, colors = settingsSwitchColors()) })
}
