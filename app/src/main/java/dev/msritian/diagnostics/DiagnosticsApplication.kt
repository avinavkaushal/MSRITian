package dev.msritian.diagnostics

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors

class DiagnosticsApplication : Application(), Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private var visible = 0
    private var expected = 0L
    private val pulse = object : Runnable {
        override fun run() {
            if (visible == 0 || !AppLogs.enabled(this@DiagnosticsApplication)) return
            val now = SystemClock.uptimeMillis()
            val late = now - expected
            if (late >= 1000) AppLogs.event(this@DiagnosticsApplication, AppEvent.MAIN_THREAD_STALL, late)
            expected = now + 1000
            main.postAtTime(this, expected)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        registerActivityLifecycleCallbacks(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous != null) Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                runCatching { if (AppLogs.enabled(this)) AppLogs.crash(this, error) }
            } finally {
                previous.uncaughtException(thread, error)
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        executor.execute {
            runCatching {
                AppLogs.report(this)
                if (!AppLogs.enabled(this)) return@runCatching
                val latest = getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return@runCatching
                val kind = when (latest.reason) {
                    ApplicationExitInfo.REASON_ANR -> AppEvent.ANR
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> AppEvent.NATIVE_CRASH
                    else -> return@runCatching
                }
                AppLogs.previousExit(this, kind, latest.timestamp)
            }
        }
        executor.shutdown()
    }

    fun updateMonitor() {
        main.removeCallbacks(pulse)
        if (visible > 0 && AppLogs.enabled(this)) {
            expected = SystemClock.uptimeMillis() + 1000
            main.postAtTime(pulse, expected)
        }
    }

    override fun onActivityResumed(activity: Activity) { visible++; updateMonitor() }
    override fun onActivityPaused(activity: Activity) { visible--; updateMonitor() }
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
