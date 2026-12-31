package dev.msritian.portal

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalSyncStatus
import dev.msritian.ui.DashboardModel
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject

internal data class SectionCache(
    val timetable: Boolean = false,
    val events: Boolean = false,
    val history: Boolean = false,
    val previous: Boolean = false,
    val next: Boolean = false,
    val rosterSemester: Int? = null,
) {
    fun flags(): JSONObject = JSONObject().put("timetable", timetable).put("events", events).put("history", history)
        .put("previous", previous).put("next", next).put("rosterSemester", rosterSemester)

    companion object {
        private fun hints(app: Application, profile: String) =
            app.getSharedPreferences("section_hints_$profile", Context.MODE_PRIVATE)

        fun remember(app: Application, profile: String, preview: PortalPreview, absent: Set<String>) {
            val prefs = hints(app, profile)
            val codes = preview.courses.map { it.course.code }.toSet()
            val sameRoster = prefs.getStringSet("roster", null) == codes
            prefs.edit {
                if (!sameRoster) clear().putStringSet("roster", codes)
                val tt = preview.timetable
                val now = preview.readAt
                fun absence(name: String, present: Boolean) {
                    if (present) remove(name) else if (name in absent) putLong(name, now)
                }
                absence("Timetable", tt.status != PortalSectionStatus.UNAVAILABLE)
                absence("Events", preview.events.status != PortalSectionStatus.UNAVAILABLE)
                absence("Exam History", preview.examHistory != null)
                if (tt.status == PortalSectionStatus.AVAILABLE) {
                    // Use exact validated ranges. The Room display envelope may span gaps.
                    val recent = prefs.getStringSet("ranges", emptySet()).orEmpty().filter {
                        sameRoster && now - (it.substringBefore('|').toLongOrNull() ?: 0) in 0 until 604_800_000L
                    }
                    putStringSet("ranges", (recent + tt.weekRanges.map { (a, b) -> "$now|$a|$b" })
                        .sortedDescending().take(48).toSet())
                    putLong("latest", now)
                }
            }
        }

        suspend fun load(app: Application, account: String, semester: Int, codes: List<String>,
                         log: SyncDiagnostics? = null, missingLabel: Boolean = false): SectionCache {
            fun miss(reason: CacheMiss): SectionCache {
                log?.miss(reason)
                return SectionCache()
            }
            val repo = DashboardModel.sharedRepository(app)
            val resolved = when {
                semester in 1..12 -> semester
                semester == 0 && missingLabel -> {
                    val matches = repo.cacheRosterMatches(account, codes)
                    if (matches.isEmpty()) return miss(CacheMiss.NO_ROSTER_MATCH)
                    val match = matches.singleOrNull() ?: return miss(CacheMiss.AMBIGUOUS_ROSTER)
                    if (match.id != "portal-$account-${match.semester}") return miss(CacheMiss.NO_ROSTER_MATCH)
                    log?.mark(SyncMark.CACHE_ROSTER_MATCH)
                    match.semester
                }
                else -> return miss(CacheMiss.UNKNOWN_SEMESTER)
            }
            val profile = "portal-$account-$resolved"
            val dao = repo.database.academicDao()
            val stored = dao.findCourseCodes(profile)
            if (stored.sorted() != codes.sorted()) return miss(
                if (stored.isEmpty()) CacheMiss.NO_COURSES else CacheMiss.ROSTER_CHANGED
            )
            val status = dao.findPortalSyncStatus(profile)
            val now = PortalSyncEnvironment.clock().millis()
            val prefs = hints(app, profile)
            val roster = prefs.getStringSet("roster", null)
            if (roster != codes.toSet()) return miss(
                if (roster == null) CacheMiss.NO_HINTS else CacheMiss.HINT_ROSTER_CHANGED
            )
            val matched = status?.timetableStatus == PortalSectionStatus.AVAILABLE &&
                status.timetableSyncedAt == prefs.getLong("latest", 0)
            val ranges = if (matched) prefs.getStringSet("ranges", emptySet()).orEmpty() else emptySet()
            val base = fresh(
                status,
                try { CreditsGpaStore.getAccountState(app, profile).examHistory?.readAt } catch (_: java.io.IOException) { null },
                now, ranges, log, matched,
            )
            fun absent(name: String) = recentlyAbsent(prefs.getLong(name, 0), now)
            val flags = base.copy(timetable = base.timetable || absent("Timetable"),
                events = base.events || absent("Events"), history = base.history || absent("Exam History"))
            log?.absence(base, flags)
            // The inferred semester can veto conflicting evidence, never supply a published term.
            return if (semester == 0 && (flags.timetable || flags.events)) flags.copy(rosterSemester = resolved) else flags
        }

        private val india = ZoneId.of("Asia/Kolkata")

        fun recentlyAbsent(at: Long, now: Long) = at > 0 && now - at in 0 until 21_600_000L &&
            Instant.ofEpochMilli(at).atZone(india).toLocalDate() == Instant.ofEpochMilli(now).atZone(india).toLocalDate()

        fun fresh(status: PortalSyncStatus?, historyAt: Long?, now: Long, ranges: Set<String> = emptySet(),
                  log: SyncDiagnostics? = null, matched: Boolean = true): SectionCache {
            val date = Instant.ofEpochMilli(now).atZone(india).toLocalDate()
            val today = date.toString()
            fun recent(time: Long?, hours: Int) =
                time != null && time > 0 && now - time in 0L until hours * 3_600_000L
            fun covers(start: String?, end: String?) = start != null && end != null && today in start..end
            fun covered(day: String, hours: Int) = ranges.any {
                val parts = it.split('|')
                parts.size == 3 && recent(parts[0].toLongOrNull(), hours) && day in parts[1]..parts[2]
            }
            val monday = date.minusDays(date.dayOfWeek.value - 1L)
            val next = covered(monday.plusWeeks(1).toString(), 12)
            return SectionCache(
                previous = covered(monday.minusWeeks(1).toString(), 168),
                next = next,
                timetable = status?.timetableStatus == PortalSectionStatus.AVAILABLE &&
                    recent(status.timetableSyncedAt, 12) && covered(today, 12) && next,
                events = status?.eventsStatus == PortalSectionStatus.AVAILABLE &&
                    recent(status.eventsSyncedAt, 24) && covers(status.eventsStartDate, status.eventsEndDate),
                history = recent(historyAt, 24),
            ).also { flags ->
                if (log != null) {
                    fun age(time: Long?, hours: Int) = when {
                        time == null || time <= 0 -> CacheReason.MISSING
                        time > now -> CacheReason.FUTURE
                        !recent(time, hours) -> CacheReason.EXPIRED
                        else -> CacheReason.FRESH
                    }
                    log.eligibility(
                        when {
                            flags.timetable -> CacheReason.FRESH
                            status == null -> CacheReason.MISSING
                            status.timetableStatus != PortalSectionStatus.AVAILABLE -> CacheReason.INCOMPLETE
                            !recent(status.timetableSyncedAt, 12) -> age(status.timetableSyncedAt, 12)
                            !matched -> CacheReason.RANGE_TIMESTAMP_MISMATCH
                            !covered(today, 12) -> CacheReason.TODAY_UNCOVERED
                            else -> CacheReason.NEXT_WEEK_UNCOVERED
                        },
                        when {
                            flags.events -> CacheReason.FRESH
                            status == null -> CacheReason.MISSING
                            status.eventsStatus != PortalSectionStatus.AVAILABLE -> CacheReason.INCOMPLETE
                            !recent(status.eventsSyncedAt, 24) -> age(status.eventsSyncedAt, 24)
                            else -> CacheReason.OUTSIDE_DATE_RANGE
                        },
                        age(historyAt, 24), flags,
                    )
                }
            }
        }
    }
}

// Room has already committed. Only the optional history section can fail here.
internal fun saveHistoryAfterCommit(save: () -> Unit): Boolean = try {
    save()
    true
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
