package dev.msritian.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import java.io.IOException
import java.time.Clock
import java.time.ZoneId

internal fun lastPortalSyncKey(accountId: String) = longPreferencesKey("last_portal_sync_$accountId")

internal object ForegroundSyncWindow {
    private val india = ZoneId.of("Asia/Kolkata")

    fun current(clock: Clock): Long {
        val now = clock.instant().atZone(india)
        return now.toLocalDate().atTime(if (now.hour < 12) 0 else 12, 0)
            .atZone(india).toInstant().toEpochMilli()
    }

    // Serialize with manual saves and persist before dispatch, even if Sync later fails.
    suspend fun claim(
        store: DataStore<Preferences>,
        accountId: String,
        openedWindow: Long,
        clock: Clock,
        lastSuccess: Long,
    ): Boolean {
        val attempt = longPreferencesKey("foreground_sync_window_$accountId")
        var claimed = false
        try {
            store.edit { values ->
                val success = maxOf(lastSuccess, values[lastPortalSyncKey(accountId)] ?: 0L)
                if (current(clock) == openedWindow && success < openedWindow &&
                    (values[attempt] ?: 0L) < openedWindow
                ) {
                    values[attempt] = openedWindow
                    claimed = true
                }
            }
        } catch (_: IOException) {
            return false
        }
        return claimed
    }
}
