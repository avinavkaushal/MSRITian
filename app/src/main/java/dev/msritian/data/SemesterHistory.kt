package dev.msritian.data

import dev.msritian.ui.portalAccountId
import dev.msritian.ui.visibleProfilesForAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Read-only academic summary for one saved semester belonging to the active portal account.
 */
data class SemesterHistorySummary(
    val profile: Profile,
    val isSelected: Boolean,
    val isLatest: Boolean,
    val courseCount: Int,
    val overallAttendance: OverallAttendanceSummary,
    val publishedCieCount: Int,
    val totalCieCourses: Int,
    val lastSavedAt: Long?,
    val openPlansCount: Int,
    val timetableCount: Int,
)

/**
 * Resolves [targetProfileId] only if it belongs to [accountId] and is a non-demo scoped portal
 * profile. Returns null when signed out or when targeting demo/manual/legacy/foreign records.
 */
fun resolveSafeSemesterSwitchTarget(
    profiles: List<Profile>,
    accountId: String?,
    targetProfileId: String,
): Profile? {
    if (accountId == null) return null
    return visibleProfilesForAccount(profiles, accountId).firstOrNull { it.id == targetProfileId }
}

/**
 * Builds ordered semester history summaries (newest semester first) from existing Room data.
 * Filters strictly to non-demo scoped portal profiles; if [accountId] is supplied, isolates
 * strictly to that account.
 */
fun buildSemesterHistorySummaries(
    profiles: List<Profile>,
    accountId: String?,
    activeProfileId: String?,
    coursesByProfile: Map<String, List<CourseSnapshot>>,
    plansByProfile: Map<String, List<PlanItem>> = emptyMap(),
    timetableByProfile: Map<String, List<TimetableEntry>> = emptyMap(),
    today: LocalDate,
): List<SemesterHistorySummary> {
    val scoped = visibleProfilesForAccount(profiles, accountId)
        .filter { !it.demo && it.isPortal && portalAccountId(it.id) == accountId }
        .sortedWith(compareByDescending<Profile> { it.semester }.thenBy { it.id })
    if (scoped.isEmpty()) return emptyList()

    val latestSemester = scoped.maxOf { it.semester }
    val resolvedSelectedId = scoped.firstOrNull { it.id == activeProfileId }?.id
        ?: scoped.first().id

    return scoped.map { profile ->
        val snapshots = coursesByProfile[profile.id].orEmpty()
        val plans = plansByProfile[profile.id].orEmpty()
        val timetable = timetableByProfile[profile.id].orEmpty()
        val attendance = computeOverallAttendanceSummary(snapshots, today)
        val lastSavedAt = snapshots.maxOfOrNull { it.course.savedAt }?.takeIf { it > 0L }
        SemesterHistorySummary(
            profile = profile,
            isSelected = profile.id == resolvedSelectedId,
            isLatest = profile.semester == latestSemester,
            courseCount = snapshots.size,
            overallAttendance = attendance,
            publishedCieCount = snapshots.count { it.course.finalCie != null },
            totalCieCourses = snapshots.size,
            lastSavedAt = lastSavedAt,
            openPlansCount = plans.count { !it.completed && it.source != EntrySource.PORTAL },
            timetableCount = timetable.size,
        )
    }
}

private data class SemesterChildren(
    val profileId: String,
    val courses: List<CourseSnapshot>,
    val plans: List<PlanItem>,
    val timetable: List<TimetableEntry>,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeAccountSemesterHistory(
    database: AcademicDatabase,
    accountIdFlow: Flow<String?>,
    activeProfileIdFlow: Flow<String?>,
    todayProvider: () -> LocalDate,
): Flow<List<SemesterHistorySummary>> {
    val dao = database.academicDao()
    return combine(
        dao.observeProfiles(),
        accountIdFlow.distinctUntilChanged(),
        activeProfileIdFlow.distinctUntilChanged(),
    ) { allProfiles, accountId, selectedId ->
        Triple(visibleProfilesForAccount(allProfiles, accountId), accountId, selectedId)
    }.distinctUntilChanged().flatMapLatest { (visible, accountId, selectedId) ->
        if (accountId == null || visible.isEmpty()) {
            flowOf(emptyList())
        } else {
            val childFlows = visible.map { profile ->
                combine(
                    dao.observeCourses(profile.id),
                    dao.observePlans(profile.id),
                    dao.observeTimetable(profile.id),
                ) { courses, plans, timetable ->
                    SemesterChildren(
                        profileId = profile.id,
                        courses = courses,
                        plans = plans,
                        timetable = timetable,
                    )
                }
            }
            combine(childFlows) { childrenArray ->
                val coursesMap = HashMap<String, List<CourseSnapshot>>(childrenArray.size)
                val plansMap = HashMap<String, List<PlanItem>>(childrenArray.size)
                val timetableMap = HashMap<String, List<TimetableEntry>>(childrenArray.size)
                for (child in childrenArray) {
                    coursesMap[child.profileId] = child.courses
                    plansMap[child.profileId] = child.plans
                    timetableMap[child.profileId] = child.timetable
                }
                buildSemesterHistorySummaries(
                    profiles = visible,
                    accountId = accountId,
                    activeProfileId = selectedId,
                    coursesByProfile = coursesMap,
                    plansByProfile = plansMap,
                    timetableByProfile = timetableMap,
                    today = todayProvider(),
                )
            }
        }
    }
}
