package dev.msritian.portal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

private const val CHANNEL = "academic_sync"
private const val ID = 50823

internal data class SyncProgress(val title: String, val current: Int, val total: Int, val cancellable: Boolean)

internal fun syncProgress(stage: SyncStage, current: Int, total: Int, kind: String): SyncProgress? =
    when (stage) {
        SyncStage.VERIFYING_ACCOUNT -> SyncProgress("Verifying account", 0, 0, true)
        SyncStage.READING -> {
            val label = when (kind) {
                "Attendance", "CIE", "Timetable", "Events" -> kind
                else -> "Courses"
            }
            SyncProgress("Syncing · $label", current.coerceIn(0, total.coerceAtLeast(0)), total.coerceAtLeast(0), true)
        }
        SyncStage.SAVING -> SyncProgress("Saving courses", 0, 0, false)
        else -> null
    }

// Main thread only. Keep the authenticated browser in its original activity.
// Neither a restarted service nor an old notification can create a portal read.
internal class SyncNotice(private val cancel: () -> Unit) {
    private var token = ""
    private var progress: SyncProgress? = null
    private var unavailable = false

    fun update(context: Context, stage: SyncStage, current: Int, total: Int, kind: String) {
        val next = syncProgress(stage, current, total, kind) ?: return close(context)
        if (next == progress || unavailable) return
        progress = next
        if (owner !== this) {
            token = java.util.UUID.randomUUID().toString()
            if (owner != null) return
            owner = this
            try {
                context.startForegroundService(Intent(context, PortalSyncService::class.java))
            } catch (_: RuntimeException) {
                // Android can deny foreground service starts. Preserve ordinary in-app sync.
                owner = null
                unavailable = true
            }
        } else service?.render(next, token)
    }

    fun close(context: Context) {
        progress = null
        unavailable = false
        if (owner === this) {
            owner = null
            context.stopService(Intent(context, PortalSyncService::class.java))
        }
    }

    fun attach(instance: PortalSyncService, action: String?) {
        val value = progress ?: return
        if (action != null) {
            if (action == token && value.cancellable) cancel()
            return
        }
        service = instance
        instance.render(value, token)
    }

    companion object {
        var owner: SyncNotice? = null
            private set
        var service: PortalSyncService? = null
    }
}

class PortalSyncService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val owner = SyncNotice.owner
        if (owner == null) stopSelf() else owner.attach(this, intent?.action)
        return START_NOT_STICKY
    }

    private var started = false
    internal fun render(value: SyncProgress, token: String) {
        val manager = getSystemService(NotificationManager::class.java)
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(value.title)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true).setOngoing(true)
            .setProgress(value.total, value.current, value.total == 0)
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (value.total > 0) builder.setContentText("Step ${value.current} of ${value.total}")
        if (value.cancellable) {
            val intent = Intent(this, PortalSyncService::class.java).setAction(token)
            builder.addAction(Notification.Action.Builder(null, "Cancel",
                PendingIntent.getService(this, ID, intent, PendingIntent.FLAG_IMMUTABLE)).build())
        }
        try {
            if (!started) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Academic sync", NotificationManager.IMPORTANCE_LOW))
                startForeground(ID, builder.build())
                started = true
            } else if (manager.areNotificationsEnabled()) manager.notify(ID, builder.build())
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        if (SyncNotice.service === this) SyncNotice.service = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
