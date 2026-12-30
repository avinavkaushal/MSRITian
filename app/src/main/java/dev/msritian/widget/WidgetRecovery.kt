package dev.msritian.widget

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs

internal const val RETRY_WIDGETS = "dev.msritian.widget.RETRY_LOCAL"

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

    fun update(context: Context, hidden: Boolean, retry: Boolean) {
        if (!hidden && !listening && !retry) {
            // A previous process may still have a pending retry.
            if (pending(context, false) == null) return
        }
        if (hidden && !listening) {
            ContextCompat.registerReceiver(context, unlock, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
        } else if (!hidden && listening) {
            context.unregisterReceiver(unlock)
            listening = false
        }
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        if (hidden && !retry) {
            val operation = pending(context, true) ?: return
            alarms.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 60_000L, operation)
        } else if (!hidden) {
            pending(context, false)?.let { alarms.cancel(it); it.cancel() }
        }
        AppLogs.event(context, when {
            !hidden -> AppEvent.WIDGET_RECOVERED
            locked(context) -> AppEvent.WIDGET_LOCKED
            else -> AppEvent.WIDGET_READ_ERROR
        })
    }

    private fun pending(context: Context, create: Boolean): PendingIntent? =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, TimetableWidgetActionReceiver::class.java).setAction(RETRY_WIDGETS),
            PendingIntent.FLAG_IMMUTABLE or (if (create) 0 else PendingIntent.FLAG_NO_CREATE))
}
