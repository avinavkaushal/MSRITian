package dev.msritian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.TimetableEntry
import dev.msritian.portal.PortalAccount
import java.time.LocalDate
import java.time.ZoneId

@Preview(name = "Light · timetable", widthDp = 412, heightDp = 1400, fontScale = 1f)
@Preview(name = "Light · larger text", widthDp = 412, heightDp = 1800, fontScale = 1.3f)
@Preview(name = "Light · largest text", widthDp = 412, heightDp = 2500, fontScale = 2f)
@Composable
private fun HomeWithClassesPreview() = HomeFixture(dark = false, scheduled = true)

@Preview(name = "Dark · no timetable", widthDp = 412, heightDp = 1400, fontScale = 1f)
@Preview(name = "Dark · larger text", widthDp = 412, heightDp = 1800, fontScale = 1.3f)
@Preview(name = "Dark · largest text", widthDp = 412, heightDp = 2500, fontScale = 2f)
@Composable
private fun HomeWithoutClassesPreview() = HomeFixture(dark = true, scheduled = false)

@Composable
private fun HomeFixture(dark: Boolean, scheduled: Boolean) {
    val today = LocalDate.now()
    val id = "a".repeat(32)
    val profile = Profile("portal-$id-4", if (scheduled) "MIRA EXAMPLE" else "MSRIT", 4)
    val names = listOf("Power Electronics and Drives Laboratory with Advanced Instrumentation",
        "Environmental Studies", "Applied Mathematics", "Digital Systems")
    val attendance = listOf(if (scheduled) 14 else 15, 16, 16, 20)
    val courses = names.mapIndexed { index, name ->
        val attended = attendance[index]
        CourseSnapshot(Course("sample-$index", profile.id, "EX10$index", name, CourseType.THEORY,
            present = attended, absent = 20 - attended, conducted = 20,
            reportedPercent = attended * 5.0, equalWeight = true))
    }
    val state = DashboardState(
        account = AccountSummary(id, PortalAccount(id, "EXAMPLE", LocalDate.of(2000, 1, 1))),
        profile = profile,
        courses = courses,
        plans = listOf(
            PlanItem(profile.id, "exam", PlanKind.EXAM, "Practice exam", today.toString(), 540),
            PlanItem(profile.id, "study", PlanKind.STUDY, "Review notes", today.toString()),
            PlanItem(profile.id, "deadline", PlanKind.DEADLINE, "Submit report", today.plusDays(2).toString()),
        ),
        lastSyncAt = today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        timetable = if (scheduled) listOf(
            TimetableEntry("sample", profile.id, courses.last().course.id, today.dayOfWeek.value, 600, 660, "Room A")
        ) else emptyList(),
    )
    DashboardTheme(dark) {
        Column(Modifier.fillMaxSize().background(MsritianTheme.colors.background).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HomeScreen(state, busy = !scheduled, error = null, syncStatusMessage = null,
                today = today, onSyncClick = {}, openPlanner = {}, onAddClass = {}, onEditClass = {},
                attendanceTarget = 75, onAttendanceTargetChange = {}, onOpenBelowTargetCourses = {},
                onOpenCourse = {})
        }
    }
}
