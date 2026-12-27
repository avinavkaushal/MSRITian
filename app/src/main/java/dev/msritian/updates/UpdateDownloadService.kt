package dev.msritian.updates

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.compose.runtime.mutableStateOf
import dev.msritian.MainActivity
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

private const val CHANNEL = "app_downloads"
private const val ACTIVE = 50821
private const val RESULT = 50822
private val writer = kotlinx.coroutines.sync.Mutex()

// Main-thread state survives activity recreation. Persist only validated release metadata,
// never signed redirect URLs. A new process must verify any completed file again.
internal object Transfer {
    val state = mutableStateOf<UpdateState?>(null)
    private fun prefs(context: Context) = context.getSharedPreferences("update_transfer", Context.MODE_PRIVATE)

    fun pending(context: Context): Release? = runCatching {
        val p = prefs(context)
        val version = p.getString("version", null) ?: return null
        if (!newerRelease("v$version", requireNotNull(context.installedApp().versionName))) return null
        Release(version, "", p.getLong("size", 0), p.getString("digest", null).orEmpty())
    }.getOrNull()

    fun start(context: Context, release: Release) {
        prefs(context).edit().putString("version", release.version).putLong("size", release.size)
            .putString("digest", release.digest).apply()
        state.value = UpdateState.Downloading(0)
        try {
            context.startForegroundService(Intent(context, UpdateDownloadService::class.java))
        } catch (_: RuntimeException) {
            state.value = UpdateState.Failure("Couldn’t start the download. Reopen the app and try again.")
        }
    }

    fun dismiss(context: Context, paused: Boolean = false) {
        if (!paused) prefs(context).edit().clear().apply()
        context.stopService(Intent(context, UpdateDownloadService::class.java))
        context.getSystemService(NotificationManager::class.java).cancel(RESULT)
        state.value = null
    }
}

class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pauseToken = ""
    private var job: Job? = null
    private val manager by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notice(title: String, percent: Int? = null): Notification {
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(if (percent == null) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_download)
            .setContentIntent(PendingIntent.getActivity(this, ACTIVE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setContentTitle(title).setOnlyAlertOnce(true).setOngoing(percent != null)
            .setAutoCancel(percent == null)
            .apply { if (android.os.Build.VERSION.SDK_INT >= 31)
                setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .apply {
                if (percent != null) setProgress(100, percent, false)
                if (percent != null && percent < 100) {
                    val pause = Intent(this@UpdateDownloadService, UpdateDownloadService::class.java)
                        .setAction(pauseToken)
                    addAction(Notification.Action.Builder(null, "Pause", PendingIntent.getService(
                        this@UpdateDownloadService, ACTIVE, pause, PendingIntent.FLAG_IMMUTABLE)).build())
                }
            }
            .build()
    }

    @Suppress("MissingPermission")
    private fun post(id: Int, notification: Notification) {
        if (manager.areNotificationsEnabled()) manager.notify(id, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != null) {
            if (job?.isActive != true) stopSelf()
            else if (intent.action == pauseToken && (Transfer.state.value as? UpdateState.Downloading)?.percent != 100) {
                scope.cancel()
                Transfer.dismiss(this, paused = true)
            }
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_REDELIVER_INTENT
        pauseToken = java.util.UUID.randomUUID().toString()
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "App downloads", NotificationManager.IMPORTANCE_LOW))
        startForeground(ACTIVE, notice("Starting MSRITian download", 0))
        val release = Transfer.pending(this)
        if (release == null) {
            if (Transfer.state.value is UpdateState.Downloading) Transfer.state.value = null
            stopSelf()
            return START_NOT_STICKY
        }
        manager.cancel(RESULT)
        Transfer.state.value = UpdateState.Downloading(0)
        job = scope.launch {
            val result = try {
                val file = withContext(Dispatchers.IO) {
                    writer.withLock {
                        val root = File(cacheDir, "updates")
                        root.listFiles()?.filter { it.extension == "apk" && it.name != release.partialName() }
                            ?.forEach { it.delete() }
                        File(root, "verified").listFiles()?.filter { it.extension == "apk" &&
                            it.name != "MSRITian-v${release.version}.apk" }?.forEach { it.delete() }
                        fetch(release)
                    }
                }
                UpdateState.Ready(file, release.version)
            } catch (e: CancellationException) {
                throw e
            } catch (_: InvalidUpdate) {
                UpdateState.Failure("The APK failed verification. Nothing was installed.")
            } catch (_: Exception) {
                UpdateState.Failure("Download interrupted. Check your connection and storage, then try again to resume.")
            }
            Transfer.state.value = result
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            post(RESULT, notice(if (result is UpdateState.Ready) "Update verified · Tap to review" else "Update failed · Tap to retry"))
        }
        return START_REDELIVER_INTENT
    }

    private suspend fun fetch(release: Release): File {
        var last = 0L
        var percent = 0
        for (attempt in 0..4) {
            try {
                return downloadUpdate(this, release) { value ->
                    percent = value
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - last >= 500 || value == 100) {
                        last = now
                        scope.launch {
                            Transfer.state.value = UpdateState.Downloading(value)
                            post(ACTIVE, notice(if (value == 100) "Verifying update" else "Downloading MSRITian · $value%", value))
                        }
                    }
                }
            } catch (e: IOException) {
                if (attempt == 4) throw e
                post(ACTIVE, notice("Download interrupted · Retrying", percent))
                delay(2_000L shl attempt)
            }
        }
        error("Retry limit exceeded")
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.cancel()
        Transfer.state.value = UpdateState.Failure("Android stopped the download. Try again to resume.")
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
