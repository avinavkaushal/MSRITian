package dev.msritian.export

import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class AcademicPdfReportTest {
    private val accountA = "1".repeat(32)
    private val accountB = "2".repeat(32)
    private val syntheticUsn = "1MS24ZZ001"
    private val today = LocalDate.of(2026, 9, 10)
    private val generatedAt = Instant.parse("2026-09-10T10:15:00Z").toEpochMilli()

    private fun profile(account: String = accountA, sem: Int = 4, demo: Boolean = false) = Profile(
        id = if (demo) DEMO_PROFILE else "portal-$account-$sem",
        name = "Synthetic Student",
        semester = sem,
        section = "B",
        demo = demo,
        branch = "CS",
    )

    @Test
    fun buildsReportExcludingUsnByDefaultAndPreservingZeroesPendingInapplicableAndAdvanceDates() {
        val prof = profile()
        val zeroCourse = Course(
            id = courseKey(prof.id, "CS401"),
            profileId = prof.id,
            code = "CS401",
            name = "Compiler Design",
            type = CourseType.THEORY,
            present = 0,
            absent = 2,
            conducted = 2,
            reportedPercent = 0.0,
            threshold = 85.0,
            equalWeight = true,
            finalCie = 0.0,
            maxCie = 40.0,
            sourceDate = "2026-09-10",
            savedAt = generatedAt,
        )
        val zeroSnapshot = CourseSnapshot(
            course = zeroCourse,
            assessments = listOf(
                Assessment(zeroCourse.id, "cie1", "CIE 1", "CIE", Publication.PUBLISHED, 0.0, 20.0, 12.5),
                Assessment(zeroCourse.id, "cie2", "CIE 2", "CIE", Publication.PENDING, null, 20.0, null),
                Assessment(zeroCourse.id, "quiz1", "Quiz 1", "Quiz", Publication.UNAVAILABLE, null, 10.0, null),
                Assessment(zeroCourse.id, "lab", "Lab Component", "Lab", Publication.INAPPLICABLE, null, null, null),
            ),
            slots = listOf(
                AttendanceSlot(zeroCourse.id, "2026-09-07", 540, 595, present = false),
                AttendanceSlot(zeroCourse.id, "2026-09-08", 540, 595, present = false),
            ),
        )
        val advanceCourse = Course(
            id = courseKey(prof.id, "CS402"),
            profileId = prof.id,
            code = "CS402",
            name = "Distributed Systems",
            type = CourseType.THEORY,
            present = 1,
            absent = 1,
            conducted = 2,
            reportedPercent = null,
            threshold = 85.0,
            equalWeight = true,
            finalCie = null,
            maxCie = 40.0,
            savedAt = generatedAt,
        )
        val advanceSnapshot = CourseSnapshot(
            course = advanceCourse,
            slots = listOf(
                AttendanceSlot(advanceCourse.id, "2026-09-09", 600, 655, present = true),
                AttendanceSlot(advanceCourse.id, "2026-09-15", 600, 655, present = false),
            ),
        )

        val defaultDoc = AcademicPdfReportBuilder.build(
            accountId = accountA,
            accountUsn = syntheticUsn,
            profile = prof,
            snapshots = listOf(zeroSnapshot, advanceSnapshot),
            today = today,
            generatedAtMillis = generatedAt,
            zoneId = ZoneOffset.UTC,
            options = PdfReportOptions(),
        )
        assertNull(defaultDoc.usnLine)
        assertEquals("Synthetic Student", defaultDoc.studentName)
        assertEquals("Semester 4", defaultDoc.semesterLabel)
        assertEquals("Branch CS · Section B", defaultDoc.metadataLine)
        assertEquals("33.33%", defaultDoc.overallPercentText)
        assertTrue(defaultDoc.overallCoverageText.contains("1 recorded in advance"))
        assertEquals(2, defaultDoc.courses.size)

        val secZero = defaultDoc.courses[0]
        assertEquals("CS401", secZero.code)
        assertEquals("0%", secZero.attendanceText)
        assertEquals("Final CIE: 0 / 40", secZero.finalCieText)
        assertEquals("Source date 2026-09-10", secZero.sourceDateText)
        assertEquals("0 / 20", secZero.assessments.first { it.label == "CIE 1" }.scoreText)
        assertEquals("Avg 12.5", secZero.assessments.first { it.label == "CIE 1" }.classAverageText)
        assertEquals("Pending / 20", secZero.assessments.first { it.label == "CIE 2" }.scoreText)
        assertEquals("Unavailable / 10", secZero.assessments.first { it.label == "Quiz 1" }.scoreText)
        assertTrue(secZero.assessments.none { it.label == "Lab Component" })

        val secAdv = defaultDoc.courses[1]
        assertEquals("CS402", secAdv.code)
        assertEquals("100%", secAdv.attendanceText)
        assertEquals("Final CIE: Pending / 40", secAdv.finalCieText)
        assertTrue(defaultDoc.footerDisclaimer.contains("Official portal records remain authoritative"))

        val withUsnDoc = AcademicPdfReportBuilder.build(
            accountId = accountA,
            accountUsn = syntheticUsn,
            profile = prof,
            snapshots = listOf(zeroSnapshot),
            today = today,
            generatedAtMillis = generatedAt,
            zoneId = ZoneOffset.UTC,
            options = PdfReportOptions(includeUsn = true),
        )
        assertEquals("USN: $syntheticUsn", withUsnDoc.usnLine)
    }

    @Test
    fun rejectsForeignAccountOrDemoProfile() {
        val foreign = profile(account = accountB)
        val demo = profile(demo = true)

        assertTrue(
            runCatching {
                AcademicPdfReportBuilder.build(
                    accountId = accountA,
                    accountUsn = syntheticUsn,
                    profile = foreign,
                    snapshots = emptyList(),
                    today = today,
                    generatedAtMillis = generatedAt,
                    zoneId = ZoneOffset.UTC,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )

        assertTrue(
            runCatching {
                AcademicPdfReportBuilder.build(
                    accountId = accountA,
                    accountUsn = syntheticUsn,
                    profile = demo,
                    snapshots = emptyList(),
                    today = today,
                    generatedAtMillis = generatedAt,
                    zoneId = ZoneOffset.UTC,
                )
            }.exceptionOrNull() is IllegalArgumentException,
        )
    }
}
