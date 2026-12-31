package dev.msritian.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import android.content.SharedPreferences
import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs

internal const val UNLOCK_REMINDERS = "dev.msritian.reminders.UNLOCK"
internal const val RETRY_REMINDERS = "dev.msritian.reminders.RETRY"
internal const val RETRY_ATTEMPT = "attempt"
private const val RECOVERY_PREFS = "planner_recovery_state"
private const val KEY_DUE = "latest_due_local_minute"
private const val KEY_NEXT = "retry_elapsed"
private const val KEY_ATTEMPT = "attempt"
private const val KEY_CLEANUP_PENDING = "cleanup_pending"

// Serialize alarm replacement with private timing metadata. No account or item identifiers.
internal object PlannerRecovery {
    private var listening = false
    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                context.sendBroadcast(Intent(context, PlannerReminderReceiver::class.java)
                    .setAction(UNLOCK_REMINDERS))
            }
        }
    }

    private fun statePrefs(context: Context) =
        context.applicationContext.getSharedPreferences(RECOVERY_PREFS, Context.MODE_PRIVATE)

    // A failed commit still updates the in-process map. Keep the live alarm and
    // listener usable, report degraded durability and try flushing once more.
    private fun persist(context: Context, write: SharedPreferences.Editor.() -> Unit) {
        val prefs = statePrefs(context)
        if (!prefs.edit().apply(write).commit() && !prefs.edit().apply(write).commit()) {
            AppLogs.event(context, AppEvent.REMINDER_STATE_WRITE_ERROR)
        }
    }

    @Synchronized fun savedAttempt(context: Context): Int =
        statePrefs(context).getInt(KEY_ATTEMPT, 0).coerceIn(0, MAX_RECOVERY_ATTEMPTS)

    // The saved index belongs to the scheduled alarm. Until it fires, recompute
    // the same step (including the final step) instead of consuming it on unrelated events.
    @Synchronized fun completedAttempts(context: Context): Int {
        val scheduled = statePrefs(context).getLong(KEY_NEXT, 0) > 0
        return (savedAttempt(context) - if (scheduled) 1 else 0).coerceAtLeast(0)
    }

    @Synchronized fun isCleanupPending(context: Context): Boolean =
        statePrefs(context).getBoolean(KEY_CLEANUP_PENDING, false)

    @Synchronized fun setCleanupPending(context: Context, pending: Boolean) {
        persist(context) {
            if (pending) putBoolean(KEY_CLEANUP_PENDING, true) else remove(KEY_CLEANUP_PENDING)
        }
    }

    @Synchronized fun listen(context: Context, enabled: Boolean) {
        if (enabled == listening) return
        if (enabled) {
            // SystemUI can have a separate UID. Keep this filter limited to protected USER_PRESENT.
            ContextCompat.registerReceiver(context, unlock, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_EXPORTED)
        } else {
            context.unregisterReceiver(unlock)
        }
        listening = enabled
    }

    @Synchronized fun previousDue(context: Context): Long? =
        statePrefs(context).getLong(KEY_DUE, Long.MIN_VALUE).takeUnless { it == Long.MIN_VALUE }

    // A PendingIntent can outlive a consumed alarm. Always replace the watchdog on retry
    // receipt or reboot. This provisional alarm must not consume another backoff step.
    @Synchronized fun scheduleIfAbsent(context: Context, attempt: Int, consumed: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val prefs = statePrefs(context)
        val existingAt = prefs.getLong(KEY_NEXT, 0)
        if (!consumed && existingAt > 0) {
            // A token alone cannot prove AlarmManager still has an entry.
            install(context, savedAttempt(context), existingAt)
            return
        }
        val index = if (consumed && attempt > 0) attempt else completedAttempts(context)
        recoveryDelayMillis(index)?.let { install(context, index + 1, now + it) }
        persist(context) {
            remove(KEY_NEXT)
            putInt(KEY_ATTEMPT, index)
        }
    }

    private fun install(context: Context, next: Int, at: Long) {
        val operation = requireNotNull(pending(context, next))
        requireNotNull(context.getSystemService(AlarmManager::class.java))
            .set(AlarmManager.ELAPSED_REALTIME, at, operation)
    }

    @Synchronized fun schedule(context: Context, attempt: Int, delay: Long, newestDue: Long?) {
        val prefs = statePrefs(context)
        val now = SystemClock.elapsedRealtime()
        val existingAt = prefs.getLong(KEY_NEXT, 0)
        val previous = previousDue(context)
        val newer = newestDue != null && (previous == null || newestDue > previous)
        // Replace by identity even when the token survived cancellation.
        // Preserve the absolute deadline, including a parked non-waking alarm.
        val at = if (keepPendingRetry(existingAt, now, delay)) existingAt else now + delay
        val next = attempt + 1
        install(context, next, at)
        persist(context) {
            putInt(KEY_ATTEMPT, next)
            putLong(KEY_NEXT, at)
            if (newer) putLong(KEY_DUE, requireNotNull(newestDue))
            remove("latest_due")
        }
    }

    @Synchronized fun cancelAlarmOnly(context: Context, resetAttempt: Boolean = true) {
        pending(context, null)?.let { operation ->
            context.getSystemService(AlarmManager::class.java)?.cancel(operation)
            operation.cancel()
        }
        val completed = completedAttempts(context)
        persist(context) {
            remove(KEY_NEXT)
            if (!resetAttempt) putInt(KEY_ATTEMPT, completed)
            if (resetAttempt) {
                remove(KEY_DUE)
                remove("latest_due")
                remove(KEY_ATTEMPT)
                remove(KEY_CLEANUP_PENDING)
            }
        }
    }

    @Synchronized fun cancel(context: Context, resetAttempt: Boolean = true) {
        listen(context, false)
        cancelAlarmOnly(context, resetAttempt)
    }

    private fun pending(context: Context, attempt: Int?): PendingIntent? =
        PendingIntent.getBroadcast(context, 0,
            Intent(context, PlannerReminderReceiver::class.java).setAction(RETRY_REMINDERS)
                .putExtra(RETRY_ATTEMPT, attempt ?: 0),
            PendingIntent.FLAG_IMMUTABLE or
                (if (attempt == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT))
}
