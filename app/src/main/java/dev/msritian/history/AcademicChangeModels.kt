package dev.msritian.history

enum class AcademicSyncStatus {
    INITIAL_IMPORT,
    UPDATED,
    UP_TO_DATE,
}

enum class AcademicChangeCategory {
    MARKS,
    ATTENDANCE,
    COURSE,
}

enum class AcademicChangeKind {
    MARK_PUBLISHED,
    MARK_CORRECTED,
    FINAL_CIE_PUBLISHED,
    FINAL_CIE_CORRECTED,
    ATTENDANCE_SLOT_ADDED,
    ATTENDANCE_SLOT_CORRECTED,
    ATTENDANCE_SUMMARY_UPDATED,
    COURSE_ADDED,
}

enum class ChangeDeliveryStatus {
    SKIPPED_INITIAL_IMPORT,
    SKIPPED_OPT_OUT,
    SKIPPED_PERMISSION,
    SKIPPED_INACTIVE_ACCOUNT,
    PENDING_CONTEXT,
    DELIVERED,
}

data class AcademicSyncRecord(
    val syncId: String,
    val accountId: String,
    val profileId: String,
    val semester: Int,
    val committedAtMillis: Long,
    val readAtMillis: Long,
    val sourceDate: String?,
    val status: AcademicSyncStatus,
    val courseCount: Int,
    val totalChangeCount: Int,
    val marksChangeCount: Int,
    val attendanceChangeCount: Int,
)

data class AcademicChangeEvent(
    val eventId: String,
    val syncId: String,
    val accountId: String,
    val profileId: String,
    val semester: Int,
    val courseId: String,
    val courseCode: String,
    val courseName: String,
    val category: AcademicChangeCategory,
    val kind: AcademicChangeKind,
    val entityKey: String,
    val title: String,
    val previousValue: String?,
    val newValue: String,
    val detailNote: String?,
    val transitionKey: String,
    val revision: Int,
    val detectedAtMillis: Long,
    val deliveryStatus: ChangeDeliveryStatus,
    val acknowledged: Boolean = false,
)

data class AcademicHistorySnapshot(
    val syncRecords: List<AcademicSyncRecord> = emptyList(),
    val changeEvents: List<AcademicChangeEvent> = emptyList(),
    val unreadCount: Int = 0,
    val lastViewedAtMillis: Long? = null,
)

data class ScopedPortalIdentity(
    val accountId: String,
    val semester: Int,
)

private val SCOPED_PORTAL_PROFILE_REGEX = Regex("^portal-([a-f0-9]{32})-([1-9]|1[0-2])$")

internal fun parseScopedPortalIdentity(profileId: String): ScopedPortalIdentity? {
    val match = SCOPED_PORTAL_PROFILE_REGEX.matchEntire(profileId) ?: return null
    val accountId = match.groupValues[1]
    val semester = match.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
    return ScopedPortalIdentity(accountId = accountId, semester = semester)
}
