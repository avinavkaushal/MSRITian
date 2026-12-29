package dev.msritian.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import android.content.Context
import androidx.core.content.edit
import dev.msritian.portal.AUTO_INTERVAL
import dev.msritian.portal.FailedSync
import java.io.IOException
import java.time.Clock
import java.time.ZoneId

internal fun lastPortalSyncKey(accountId: String) = longPreferencesKey("last_portal_sync_$accountId")

internal object ForegroundSyncWindow {
    private val india = ZoneId.of("Asia/Kolkata")

    fun current(clock: Clock): Long {
        val now = clock.instant().atZone(india)
        return now.toLocalDate().atTime(now.hour / 12 * 12, 0)
            .atZone(india).toInstant().toEpochMilli()
    }

    private fun settings(context: Context) = context.getSharedPreferences("sync_settings", Context.MODE_PRIVATE)
    fun enabled(context: Context) = settings(context).getBoolean("automatic", true)
    fun setEnabled(context: Context, enabled: Boolean) = settings(context).edit { putBoolean("automatic", enabled) }

    fun eligible(context: Context, account: String, now: Long): Boolean {
        val limit = FailedSync.read(context, account)
        return enabled(context) && !limit.review && limit.remaining(now) == 0 &&
            (limit.at <= 0 || now - limit.at >= AUTO_INTERVAL)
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
                val latest = maxOf(success, values[attempt] ?: 0L)
                if (current(clock) == openedWindow && latest < openedWindow &&
                    clock.millis() - latest >= AUTO_INTERVAL
                ) {
                    values[attempt] = clock.millis()
                    claimed = true
                }
            }
        } catch (_: IOException) {
            return false
        }
        return claimed
    }
}
