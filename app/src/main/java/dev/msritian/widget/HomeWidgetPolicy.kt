package dev.msritian.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.PlanItem
import dev.msritian.data.Profile
import dev.msritian.data.TimetableEntry
import dev.msritian.data.TimelineStatus
import dev.msritian.data.buildDayTimeline
import dev.msritian.data.computeOverallAttendanceSummary
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.partitionAttendance
import dev.msritian.ui.activeProfileForAccount
import dev.msritian.ui.number
import dev.msritian.ui.visibleProfilesForAccount
import java.time.LocalDate
import java.time.LocalDateTime

internal object HomeWidgetPrefs {
    fun detailsEnabledForAccount(accountId: String) =
        booleanPreferencesKey("home_widget_details_enabled_$accountId")

    fun isDetailsEnabled(prefs: Preferences, accountId: String?): Boolean {
        if (accountId == null) return false
        return prefs[detailsEnabledForAccount(accountId)] == true
    }
}

internal sealed interface HomeWidgetSnapshot {
    data object SignedOut : HomeWidgetSnapshot

    data object DeviceLocked : HomeWidgetSnapshot

    data object PrivateHidden : HomeWidgetSnapshot

    data class AcademicSummary(
        val semester: Int?,
        val overallPercent: Double?,
        val compatibleCourseCount: Int,
        val totalCourseCount: Int,
        val belowTargetCount: Int?,
        val todayClassCount: Int,
        val nextClassLabel: String?,
        val openPlansCount: Int,
        val hasSyncedSemester: Boolean,
    ) : HomeWidgetSnapshot
}

internal data class HomeWidgetDisplayModel(
    val headerLabel: String,
    val badgeText: String,
    val primaryText: String,
    val secondaryText: String,
    val footerText: String,
    val showPrivacyNotice: Boolean,
)

/**
 * Resolves the widget state strictly respecting active account isolation, signout, keystore lock
 * state, and opt-in home-screen privacy (personal academic details are hidden by default).
 * Never exposes student name, USN, DOB, or raw assessment scores.
 */
internal fun buildHomeWidgetSnapshot(
    accountId: String?,
    accountLockedOrError: Boolean,
    detailsOptedIn: Boolean,
    profiles: List<Profile>,
    selectedProfileId: String?,
    courses: List<CourseSnapshot>,
    timetable: List<TimetableEntry>,
    plans: List<PlanItem>,
    today: LocalDate,
    now: LocalDateTime,
): HomeWidgetSnapshot {
    if (accountLockedOrError) return HomeWidgetSnapshot.DeviceLocked
    if (accountId == null) return HomeWidgetSnapshot.SignedOut
    if (!detailsOptedIn) return HomeWidgetSnapshot.PrivateHidden

    val visible = visibleProfilesForAccount(profiles, accountId)
    val active = activeProfileForAccount(visible, selectedProfileId)
        ?: return HomeWidgetSnapshot.AcademicSummary(
            semester = null,
            overallPercent = null,
            compatibleCourseCount = 0,
            totalCourseCount = 0,
            belowTargetCount = null,
            todayClassCount = 0,
            nextClassLabel = null,
            openPlansCount = 0,
            hasSyncedSemester = false,
        )

    val scopedCourses = courses.filter { it.course.profileId == active.id }
    val scopedTimetable = timetable.filter { it.profileId == active.id }
    val scopedPlans = plans.filter { it.profileId == active.id }

    val summary = computeOverallAttendanceSummary(scopedCourses, today)
    val throughTodayCourses = scopedCourses.map { it.partitionAttendance(today).throughTodayCourse }
    val coursesById = throughTodayCourses.associateBy { it.id }
    val timeline = buildDayTimeline(today, now, scopedTimetable, coursesById)

    val inProgress = timeline.firstOrNull { it.status == TimelineStatus.IN_PROGRESS }
    val next = timeline.firstOrNull { it.status == TimelineStatus.NEXT }
    val nextLabel = when {
        scopedTimetable.isEmpty() -> null
        timeline.isEmpty() -> "No classes today"
        inProgress != null -> "${inProgress.course.code} now"
        next != null -> "Next ${formatTimeMinute(next.entry.startMinute)} · ${next.course.code}"
        else -> "Classes done today"
    }

    return HomeWidgetSnapshot.AcademicSummary(
        semester = active.semester,
        overallPercent = summary.overallPercent,
        compatibleCourseCount = summary.compatibleCourseCount,
        totalCourseCount = summary.totalCourseCount,
        belowTargetCount = summary.belowTargetCount,
        todayClassCount = timeline.size,
        nextClassLabel = nextLabel,
        openPlansCount = scopedPlans.count { !it.completed },
        hasSyncedSemester = true,
    )
}

internal fun formatHomeWidgetDisplayModel(snapshot: HomeWidgetSnapshot): HomeWidgetDisplayModel =
    when (snapshot) {
        HomeWidgetSnapshot.SignedOut -> HomeWidgetDisplayModel(
            headerLabel = "MSRITian",
            badgeText = "Signed out",
            primaryText = "Not signed in",
            secondaryText = "Open MSRITian to connect your portal account.",
            footerText = "Offline records stay hidden until sign-in.",
            showPrivacyNotice = true,
        )
        HomeWidgetSnapshot.DeviceLocked -> HomeWidgetDisplayModel(
            headerLabel = "MSRITian",
            badgeText = "Locked",
            primaryText = "Details hidden",
            secondaryText = "Unlock your device and open MSRITian.",
            footerText = "Protected by device lock",
            showPrivacyNotice = true,
        )
        HomeWidgetSnapshot.PrivateHidden -> HomeWidgetDisplayModel(
            headerLabel = "MSRITian",
            badgeText = "Private",
            primaryText = "Summary hidden",
            secondaryText = "Personal attendance and classes are hidden by default.",
            footerText = "Tap to open · Opt in under Profile → Home widget",
            showPrivacyNotice = true,
        )
        is HomeWidgetSnapshot.AcademicSummary -> {
            if (!snapshot.hasSyncedSemester) {
                HomeWidgetDisplayModel(
                    headerLabel = "MSRITian",
                    badgeText = "Ready",
                    primaryText = "No synced semester",
                    secondaryText = "Open MSRITian to sync your courses.",
                    footerText = "Tap to open dashboard",
                    showPrivacyNotice = false,
                )
            } else {
                val badge = snapshot.semester?.let { "Sem $it" } ?: "Summary"
                val pct = snapshot.overallPercent?.let { "${number(it)}%" } ?: "—"
                val coverage = when {
                    snapshot.totalCourseCount == 0 -> "No courses saved"
                    snapshot.compatibleCourseCount > 0 ->
                        "${snapshot.compatibleCourseCount}/${snapshot.totalCourseCount} courses pooled"
                    else -> "Attendance counts unavailable"
                }
                val attention = when (val below = snapshot.belowTargetCount) {
                    null -> null
                    0 -> "All courses on target"
                    1 -> "1 course below target"
                    else -> "$below courses below target"
                }
                val secondary = listOfNotNull(coverage, attention).joinToString(" · ")
                val scheduleText = snapshot.nextClassLabel
                    ?: if (snapshot.todayClassCount > 0) "${snapshot.todayClassCount} classes today" else "No timetable"
                val plansText = when (snapshot.openPlansCount) {
                    0 -> "0 open plans"
                    1 -> "1 open plan"
                    else -> "${snapshot.openPlansCount} open plans"
                }
                HomeWidgetDisplayModel(
                    headerLabel = "MSRITian",
                    badgeText = badge,
                    primaryText = pct,
                    secondaryText = secondary,
                    footerText = "$scheduleText · $plansText",
                    showPrivacyNotice = false,
                )
            }
        }
    }
