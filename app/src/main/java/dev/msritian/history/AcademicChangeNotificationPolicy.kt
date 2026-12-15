package dev.msritian.history

import kotlin.math.min

internal data class AcademicNotificationPayload(
    val notificationTag: String,
    val profileId: String,
    val title: String,
    val summaryText: String,
    val detailLines: List<String>,
    val eventIds: List<String>,
    val whenMillis: Long,
)

internal sealed interface NotificationDecision {
    data class Dispatch(val payload: AcademicNotificationPayload) : NotificationDecision
    data class Suppress(val status: ChangeDeliveryStatus) : NotificationDecision
}

internal fun evaluateAcademicChangeNotification(
    diff: DetectedImportDiff,
    activeAccountId: String?,
    optedIn: Boolean,
    systemCanPost: Boolean,
    hasContext: Boolean,
): NotificationDecision {
    if (diff.syncRecord.status == AcademicSyncStatus.INITIAL_IMPORT || diff.events.isEmpty()) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.SKIPPED_INITIAL_IMPORT)
    }

    val notifiableEvents = diff.events.filter {
        it.category == AcademicChangeCategory.MARKS || it.category == AcademicChangeCategory.ATTENDANCE
    }
    if (notifiableEvents.isEmpty()) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.SKIPPED_OPT_OUT)
    }

    if (activeAccountId == null || activeAccountId != diff.syncRecord.accountId) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.SKIPPED_INACTIVE_ACCOUNT)
    }
    if (!optedIn) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.SKIPPED_OPT_OUT)
    }
    if (!hasContext) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.PENDING_CONTEXT)
    }
    if (!systemCanPost) {
        return NotificationDecision.Suppress(ChangeDeliveryStatus.SKIPPED_PERMISSION)
    }

    val payload = formatAcademicNotificationPayload(
        syncRecord = diff.syncRecord,
        events = notifiableEvents,
    )
    return NotificationDecision.Dispatch(payload)
}

internal fun formatAcademicNotificationPayload(
    syncRecord: AcademicSyncRecord,
    events: List<AcademicChangeEvent>,
): AcademicNotificationPayload {
    require(events.isNotEmpty()) { "Notification payload requires at least one academic change event." }

    val distinctCourses = events.map { it.courseCode }.distinct()
    val marksCount = events.count { it.category == AcademicChangeCategory.MARKS }
    val attendanceCount = events.count { it.category == AcademicChangeCategory.ATTENDANCE }

    val title: String
    val summaryText: String
    if (events.size == 1) {
        val single = events.single()
        title = when (single.kind) {
            AcademicChangeKind.MARK_PUBLISHED -> "${single.courseCode} · New mark published"
            AcademicChangeKind.MARK_CORRECTED -> "${single.courseCode} · Mark updated"
            AcademicChangeKind.FINAL_CIE_PUBLISHED -> "${single.courseCode} · Final CIE published"
            AcademicChangeKind.FINAL_CIE_CORRECTED -> "${single.courseCode} · Final CIE updated"
            AcademicChangeKind.ATTENDANCE_SLOT_ADDED -> "${single.courseCode} · Attendance updated"
            AcademicChangeKind.ATTENDANCE_SLOT_CORRECTED -> "${single.courseCode} · Attendance corrected"
            AcademicChangeKind.ATTENDANCE_SUMMARY_UPDATED -> "${single.courseCode} · Attendance updated"
            AcademicChangeKind.COURSE_ADDED -> "${single.courseCode} · Course updated"
        }
        summaryText = formatSingleEventLine(single, includeCourseCode = false)
    } else {
        title = if (distinctCourses.size == 1) {
            "${distinctCourses.single()} · ${events.size} updates"
        } else {
            "${events.size} academic updates"
        }
        summaryText = buildList {
            if (marksCount > 0) {
                add(if (marksCount == 1) "1 mark update" else "$marksCount mark updates")
            }
            if (attendanceCount > 0) {
                add(if (attendanceCount == 1) "1 attendance update" else "$attendanceCount attendance updates")
            }
        }.joinToString(" · ")
    }

    val maxLines = min(events.size, 5)
    val detailLines = events.take(maxLines).map { event ->
        formatSingleEventLine(event, includeCourseCode = distinctCourses.size > 1)
    }

    return AcademicNotificationPayload(
        notificationTag = "academic_changes:${syncRecord.profileId}:${syncRecord.syncId}",
        profileId = syncRecord.profileId,
        title = title,
        summaryText = summaryText,
        detailLines = detailLines,
        eventIds = events.map { it.eventId },
        whenMillis = syncRecord.committedAtMillis,
    )
}

private fun formatSingleEventLine(event: AcademicChangeEvent, includeCourseCode: Boolean): String {
    val body = when (event.kind) {
        AcademicChangeKind.MARK_PUBLISHED -> "${event.title}: ${event.newValue}"
        AcademicChangeKind.MARK_CORRECTED,
        AcademicChangeKind.FINAL_CIE_CORRECTED,
        AcademicChangeKind.ATTENDANCE_SLOT_CORRECTED,
        AcademicChangeKind.ATTENDANCE_SUMMARY_UPDATED,
        -> if (event.previousValue != null) {
            "${event.title}: ${event.previousValue} → ${event.newValue}"
        } else {
            "${event.title}: ${event.newValue}"
        }
        AcademicChangeKind.FINAL_CIE_PUBLISHED -> "${event.title}: ${event.newValue}"
        AcademicChangeKind.ATTENDANCE_SLOT_ADDED -> "${event.title} · ${event.newValue}"
        AcademicChangeKind.COURSE_ADDED -> "${event.title}: ${event.newValue}"
    }
    return if (includeCourseCode) "${event.courseCode} · $body" else body
}
