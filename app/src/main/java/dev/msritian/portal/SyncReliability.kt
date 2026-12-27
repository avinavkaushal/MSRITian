package dev.msritian.portal

import android.app.Application
import android.content.Context
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalSyncStatus
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.syncWaitSeconds
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject

// Separate from last successful import, which also drives dashboard freshness.
internal object FailedSync {
    private fun store(context: Context) = context.getSharedPreferences("failed_sync", Context.MODE_PRIVATE)

    fun record(context: Context, accountId: String) {
        store(context).edit().putLong(accountId, PortalSyncEnvironment.clock().millis()).apply()
    }

    fun waitSeconds(context: Context, accountId: String, now: Long) =
        syncWaitSeconds(store(context).getLong(accountId, 0L), now)
}

internal data class SectionCache(
    val timetable: Boolean = false,
    val events: Boolean = false,
    val history: Boolean = false,
) {
    fun flags(): JSONObject = JSONObject().put("timetable", timetable).put("events", events).put("history", history)

    companion object {
        suspend fun load(app: Application, account: String, semester: Int, codes: List<String>): SectionCache {
            if (semester <= 0) return SectionCache()
            val profile = "portal-$account-$semester"
            val dao = DashboardModel.sharedRepository(app).database.academicDao()
            if (dao.findCourseCodes(profile).sorted() != codes.sorted()) return SectionCache()
            return fresh(
                dao.findPortalSyncStatus(profile),
                CreditsGpaStore.getAccountState(app, profile).examHistory?.readAt,
                PortalSyncEnvironment.clock().millis(),
            )
        }

        fun fresh(status: PortalSyncStatus?, historyAt: Long?, now: Long): SectionCache {
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().toString()
            fun recent(time: Long?, hours: Int) =
                time != null && time > 0 && now - time in 0L until hours * 3_600_000L
            fun covers(start: String?, end: String?) = start != null && end != null && today in start..end
            return SectionCache(
                timetable = status?.timetableStatus == PortalSectionStatus.AVAILABLE &&
                    recent(status.timetableSyncedAt, 1) && covers(status.timetableScopeStart, status.timetableScopeEnd),
                events = status?.eventsStatus == PortalSectionStatus.AVAILABLE &&
                    recent(status.eventsSyncedAt, 6) && covers(status.eventsStartDate, status.eventsEndDate),
                history = recent(historyAt, 6),
            )
        }
    }
}
