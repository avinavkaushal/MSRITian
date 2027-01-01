package dev.msritian.widget

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs

internal const val RETRY_WIDGETS = "dev.msritian.widget.RETRY_LOCAL"

internal const val WIDGET_RETRY_INDEX = "widget_retry_index"

internal fun widgetRetryDelay(index: Int): Long? =
    listOf(1L, 5L, 15L, 30L).getOrNull(index)?.times(60_000L)

internal data class WidgetRetry(val index: Int, val deadline: Long)

internal fun nextWidgetRetry(saved: WidgetRetry?, received: Int, now: Long): WidgetRetry {
    if (received == 0 && saved != null) return saved
    val delay = widgetRetryDelay(received) ?: return WidgetRetry(received, 0)
    return WidgetRetry(received + 1, now + delay)
}

// Called under the widget refresh mutex. The alarm survives process death and never wakes the device.
internal object WidgetRecovery {
    private var listening = false
    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                context.sendBroadcast(Intent(context, TimetableWidgetActionReceiver::class.java)
                    .setAction(TimetableWidgetIntents.ACTION_TICK_TIMETABLE))
            }
        }
    }

    fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true

    fun update(context: Context, hidden: Boolean, retryIndex: Int = 0): Boolean {
        val prefs = context.getSharedPreferences("widget_recovery_state", Context.MODE_PRIVATE)
        val hadState = listening || retryIndex != 0 || prefs.contains("index") || pending(context, null) != null
        if (!hidden && !hadState) return false
        if (hidden && !listening) {
            // SystemUI can have a separate UID. Keep this filter limited to protected USER_PRESENT.
            ContextCompat.registerReceiver(context, unlock, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_EXPORTED)
            listening = true
        } else if (!hidden && listening) {
            context.unregisterReceiver(unlock)
            listening = false
        }
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return true
        // Elapsed deadlines and exhaustion belong to this boot and hidden episode.
        val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        val saved = if (prefs.contains("index") && prefs.getInt("boot", -2) == boot)
            WidgetRetry(prefs.getInt("index", 0), prefs.getLong("deadline", 0)) else null
        val retry = if (hidden) nextWidgetRetry(saved, retryIndex, SystemClock.elapsedRealtime()) else null
        if (retry != null && retry.deadline > 0) {
            val operation = pending(context, retry.index) ?: return true
            alarms.set(AlarmManager.ELAPSED_REALTIME, retry.deadline, operation)
        } else {
            pending(context, null)?.let { alarms.cancel(it); it.cancel() }
        }
        if (retry == saved && hidden) return true
        val editor = prefs.edit().clear()
        if (retry != null) editor.putInt("boot", boot).putInt("index", retry.index)
            .putLong("deadline", retry.deadline)
        if (!editor.commit()) AppLogs.event(context, AppEvent.WIDGET_READ_ERROR)
        AppLogs.event(context, when {
            !hidden -> AppEvent.WIDGET_RECOVERED
            locked(context) -> AppEvent.WIDGET_LOCKED
            else -> AppEvent.WIDGET_READ_ERROR
        })
        return true
    }

    private fun pending(context: Context, index: Int?): PendingIntent? =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, TimetableWidgetActionReceiver::class.java).setAction(RETRY_WIDGETS)
                .putExtra(WIDGET_RETRY_INDEX, index ?: 0),
            PendingIntent.FLAG_IMMUTABLE or (if (index == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT))
}
