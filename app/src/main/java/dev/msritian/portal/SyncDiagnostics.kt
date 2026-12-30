package dev.msritian.portal

import android.os.SystemClock
import org.mozilla.geckoview.WebRequestError

// No free text, URLs, account data or portal values in the diagnostic event vocabulary.
internal enum class SyncMark {
    SETUP, SESSION_OPEN, NAVIGATE, PAGE_START, PAGE_READY, PAGE_FAILED, REDIRECT, PORT_REPLACED, PORT_DISCONNECTED,
    LOGIN_FORM, LOGIN_SUBMITTED, SECONDARY_READY, SECONDARY_SUBMIT, MANUAL_ENTRY,
    ROSTER, VERIFY, VERIFIED, READ_START, OPTIONAL, PAYLOAD, SAVE_START, SAVED,
    CACHE_ROSTER_MATCH, CACHE_READY, CACHE_SENT, CACHE_UNUSED, CACHE_WRITE_FAILED, CACHE_RECORDED,
    CANCELLED, DESTROYED, FAILED, SEMESTER_SELECTION,
    DNS_ERROR, CONNECTION_REFUSED, CONNECTION_RESET, CONNECTION_INTERRUPTED, LOAD_ERROR,
    OFFLINE, LOAD_TIMEOUT, REDIRECT_LOOP, SECURITY_ERROR;

    companion object {
        fun loadError(error: WebRequestError) = when (error.code) {
            WebRequestError.ERROR_UNKNOWN_HOST -> DNS_ERROR
            WebRequestError.ERROR_CONNECTION_REFUSED -> CONNECTION_REFUSED
            WebRequestError.ERROR_NET_RESET -> CONNECTION_RESET
            WebRequestError.ERROR_NET_INTERRUPT -> CONNECTION_INTERRUPTED
            WebRequestError.ERROR_OFFLINE -> OFFLINE
            WebRequestError.ERROR_NET_TIMEOUT -> LOAD_TIMEOUT
            WebRequestError.ERROR_REDIRECT_LOOP -> REDIRECT_LOOP
            else -> if (error.category == WebRequestError.ERROR_CATEGORY_SECURITY) SECURITY_ERROR else LOAD_ERROR
        }
    }
}

internal enum class CacheReason {
    MISSING, FUTURE, EXPIRED, FRESH, INCOMPLETE, RANGE_TIMESTAMP_MISMATCH,
    TODAY_UNCOVERED, NEXT_WEEK_UNCOVERED, OUTSIDE_DATE_RANGE
}

internal enum class CacheMiss {
    UNKNOWN_SEMESTER, NO_ROSTER_MATCH, AMBIGUOUS_ROSTER, NO_COURSES, ROSTER_CHANGED, NO_HINTS, HINT_ROSTER_CHANGED, LOOKUP_ERROR
}

internal class SyncDiagnostics(private val clock: () -> Long = { SystemClock.elapsedRealtime() }) {
    private val start = clock()
    private val marks = mutableListOf<String>()
    private var omitted = 0
    private var cache = "not started"
    private var parsed: String? = null
    private var progress: String? = null

    init { mark(SyncMark.SETUP) }

    @Synchronized fun mark(event: SyncMark) {
        // Preserve the start and the final stages even on a page that repeatedly navigates.
        if (marks.size == 48) {
            marks.removeAt(24)
            omitted++
        }
        marks.add("+${(clock() - start).coerceIn(0, 3_600_000)}ms $event")
    }

    @Synchronized fun course(current: Int, total: Int) {
        if (total in 1..24 && current in 0..total) progress = "$current/$total"
    }

    @Synchronized fun lookup() { cache = "pending" }
    @Synchronized fun miss(reason: CacheMiss) { cache = reason.name }

    @Synchronized fun eligibility(
        timetable: CacheReason, events: CacheReason, history: CacheReason, flags: SectionCache,
    ) {
        cache = "timetable=$timetable events=$events history=$history previous=${flags.previous} next=${flags.next}"
    }

    @Synchronized fun absence(base: SectionCache, result: SectionCache) {
        if (base.timetable != result.timetable) cache += " timetable=recent-absence"
        if (base.events != result.events) cache += " events=recent-absence"
        if (base.history != result.history) cache += " history=recent-absence"
    }

    @Synchronized fun parsed(preview: PortalPreview, absent: Set<String>) {
        parsed = "timetable=${preview.timetable.status} events=${preview.events.status} " +
            "history=${if (preview.examHistory == null) "unavailable" else "present"}" +
            listOf("Timetable", "Events", "Exam History").filter { it in absent }
                .joinToString(",").let { if (it.isEmpty()) "" else " confirmed-absent=$it" }
    }

    @Synchronized fun summary(): String = buildString {
        append(" | Session (from setup) ")
        append(marks.chunked(4).joinToString(" | ") { it.joinToString(" ") })
        if (omitted > 0) append(" omitted=$omitted")
        progress?.let { append(" progress=$it") }
        append(" | Cache $cache")
        parsed?.let { append(" | Parsed $it") }
    }
}
