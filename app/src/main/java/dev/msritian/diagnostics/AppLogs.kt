package dev.msritian.diagnostics

import android.content.Context
import androidx.core.content.edit
import dev.msritian.BuildConfig
import dev.msritian.portal.PortalBridgePolicy.FailureReason
import dev.msritian.portal.SyncLimit
import dev.msritian.portal.SyncDiagnostics
import java.time.Instant
import org.json.JSONObject

internal enum class AppEvent {
    DASHBOARD_ERROR, ACCOUNT_LOAD_ERROR, RECORDS_LOAD_ERROR, TIMETABLE_ERROR, UPDATE_ERROR,
    BACKUP_EXPORT_ERROR, RESTORE_ERROR, PDF_EXPORT_ERROR, RESOURCE_ERROR,
    WIDGET_LOCKED, WIDGET_READ_ERROR, WIDGET_RECOVERED,
    REMINDER_STATE_WRITE_ERROR, REMINDER_LOCKED, REMINDER_DEFERRED, REMINDER_EXHAUSTED, REMINDER_DELIVERED,
    SYNC_LAUNCH_ERROR, SYNC_COOLDOWN, GLITCH_MARKED, MAIN_THREAD_STALL, CRASH, ANR, NATIVE_CRASH
}

internal const val RETENTION = 7 * 86_400_000L
private const val MAX_REPORT = 96_000

// Only fixed labels and bounded numbers can cross from the bridge into a report.
internal class RequestTrace private constructor(val summary: String) {
    companion object {
        private val stages = setOf("Attendance", "CIE", "Timetable", "Timetable next week",
            "Timetable previous week", "Events", "Exam History")
        private val phases = setOf("fetch", "body", "parse", "done", "cancelled", "timeout", "http")

        private val causes = setOf("REDIRECT", "HTTP_401", "HTTP_403", "RATE_LIMITED", "HTTP_ERROR",
            "INCOMPLETE_DATA", "TIMEOUT", "ABORTED", "TYPE_ERROR", "EXCEPTION", "CANCELLED")
        private val choices = setOf("inline", "reuse", "no-link", "ambiguous", "timing-required", "eligible")

        private fun decisions(source: JSONObject): String {
            val fields = source.optJSONObject("decisions") ?: return ""
            val hints = fields.optString("hints").takeIf { it in setOf("received", "none", "late") } ?: return ""
            val sections = listOf("timetable", "events", "history", "previous", "next").mapNotNull { key ->
                fields.optString(key).takeIf { it in choices }?.let { "$key=$it" }
            }
            val page = fields.optString("timetablePage").takeIf { it in setOf("blank", "no-dated-rows", "conflict") }
            return " | Reader hints=$hints " + sections.joinToString(" ") +
                page?.let { " timetablePage=$it" }.orEmpty()
        }

        fun from(source: JSONObject): RequestTrace? {
            val rows = source.optJSONArray("trace") ?: return null
            if (rows.length() !in 1..53) return null
            val peak = source.optInt("peak").takeIf { it in 1..2 } ?: return null
            val items = (0 until rows.length()).map { index ->
                val row = rows.optJSONObject(index) ?: return null
                val stage = row.optString("stage").takeIf { it in stages } ?: return null
                val phase = row.optString("phase").takeIf { it in phases } ?: return null
                val start = row.optInt("start", -1).takeIf { it in 0..240_000 } ?: return null
                val duration = row.optInt("ms", -1).takeIf { it in 0..240_000 } ?: return null
                val http = row.optInt("http").takeIf { it in 100..599 }?.toString() ?: "-"
                val cause = row.optString("cause").takeIf { it in causes }?.let { " $it" }.orEmpty()
                "+${start}ms $stage ${duration}ms HTTP $http $phase$cause"
            }
            return RequestTrace("requests=${items.size} peak=$peak${decisions(source)} | Academic requests (from read start) | " + items.joinToString(" | "))
        }
    }
}

internal fun retainedLogs(raw: String, now: Long): String {
    var size = 0
    return raw.lineSequence().filter { line ->
        val at = line.substringBefore(' ').toLongOrNull() ?: return@filter false
        at in (now - RETENTION + 1)..now
    }.takeWhile { size += it.length + 1; size <= MAX_REPORT }.joinToString("\n")
}

internal object AppLogs {
    private fun store(context: Context) = context.getSharedPreferences("local_diagnostics", Context.MODE_PRIVATE)
    fun enabled(context: Context) = store(context).getBoolean("enabled", false)

    @Synchronized fun enable(context: Context, value: Boolean) {
        store(context).edit {
            putBoolean("enabled", value)
            putLong("since", System.currentTimeMillis())
        }
    }

    @Synchronized fun clear(context: Context) {
        store(context).edit {
            remove("entries")
            putLong("since", System.currentTimeMillis())
        }
    }

    @Synchronized private fun append(context: Context, line: String, at: Long = System.currentTimeMillis(),
                                     sync: Boolean = false) {
        if (!enabled(context)) return
        val prefs = store(context)
        if (at < prefs.getLong("since", 0)) return
        val raw = prefs.getString("entries", "").orEmpty()
        // Only the fatal crash path needs a blocking write before process termination.
        prefs.edit(commit = sync) {
            putString("entries", retainedLogs("$at $line\n$raw", System.currentTimeMillis()))
        }
    }

    fun event(context: Context, event: AppEvent, duration: Long = 0) {
        append(context, event.name + if (duration > 0) " ${duration}ms" else "")
    }

    fun crash(context: Context, error: Throwable) {
        val kind = when (error) {
            is IllegalArgumentException -> "argument"
            is IllegalStateException -> "state"
            is NullPointerException -> "null"
            is OutOfMemoryError -> "memory"
            is java.io.IOException -> "io"
            is SecurityException -> "permission"
            else -> "other"
        }
        // No exception text, thread names, file paths, or stack dumps.
        val frame = error.stackTrace.firstOrNull { it.className.startsWith("dev.msritian.") }
        val location = frame?.className?.takeIf { it.matches(Regex("[a-zA-Z0-9_.$]{1,140}")) }
        append(context, "CRASH $kind " + (location?.let { "$it line ${frame.lineNumber}" } ?: ""), sync = true)
    }

    @Synchronized fun previousExit(context: Context, event: AppEvent, at: Long) {
        val prefs = store(context)
        if (!enabled(context) || at <= prefs.getLong("exit", 0)) return
        append(context, event.name, at)
        prefs.edit { putLong("exit", at) }
    }

    fun setupEnded(context: Context, auto: Boolean, failure: FailureReason?, session: SyncDiagnostics) {
        val trigger = if (auto) "automatic" else "manual"
        append(context, "SYNC_SETUP $trigger ${failure?.name ?: "INTERRUPTED"}" + session.summary())
    }

    fun sync(context: Context, auto: Boolean, duration: Long, limit: SyncLimit, trace: RequestTrace?,
             failure: FailureReason?, saved: Boolean, partial: Boolean, retryAfter: Int, warning: String?, session: SyncDiagnostics? = null) {
        val trigger = if (auto) "automatic" else "manual"
        val safeWarning = warning?.takeIf {
            it.matches(Regex("""(Timetable( next week| previous week)?|Events|Exam History) \((NETWORK|TIMEOUT|HTTP_ERROR|INCOMPLETE_DATA)\)"""))
        }
        append(context, "SYNC $trigger ${duration}ms ${limit.outcome.name} saved=$saved partial=$partial " +
            "wait=${limit.seconds}s retryAfter=${retryAfter}s " +
            (failure?.name ?: safeWarning.orEmpty()) + " " + (trace?.summary ?: "request trace unavailable") +
            session?.summary().orEmpty())
    }

    @Synchronized fun report(context: Context): String {
        val prefs = store(context)
        val raw = prefs.getString("entries", "").orEmpty()
        val entries = retainedLogs(raw, System.currentTimeMillis())
        if (entries != raw) prefs.edit { putString("entries", entries) }
        if (entries.isEmpty()) return ""
        return "MSRITian ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.SDK_INT}\n" +
            entries.lines().joinToString("\n\n") { line ->
                Instant.ofEpochMilli(line.substringBefore(' ').toLong()).toString() + " " +
                    line.substringAfter(' ').replace(" | ", "\n  ")
            }
    }
}
