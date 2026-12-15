package dev.msritian.export

import dev.msritian.data.Assessment
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.applicableMarksComponents
import dev.msritian.data.computeOverallAttendanceSummary
import dev.msritian.data.defaultMarksScenario
import dev.msritian.data.partitionAttendance
import dev.msritian.data.usesThreeTests
import dev.msritian.ui.belongsToAccount
import dev.msritian.ui.courseCountsSummary
import dev.msritian.ui.number
import dev.msritian.ui.realPortalName
import dev.msritian.ui.score
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal data class PdfReportOptions(
    val includeUsn: Boolean = false,
)

internal data class PdfAssessmentLine(
    val label: String,
    val scoreText: String,
    val classAverageText: String?,
)

internal data class PdfCourseSection(
    val code: String,
    val name: String,
    val typeLabel: String,
    val attendanceText: String,
    val countsText: String,
    val thresholdText: String,
    val finalCieText: String,
    val sourceDateText: String?,
    val assessments: List<PdfAssessmentLine>,
)

internal data class PdfReportDocument(
    val title: String,
    val studentName: String,
    val usnLine: String?,
    val semesterLabel: String,
    val metadataLine: String?,
    val generatedLabel: String,
    val overallPercentText: String,
    val overallCoverageText: String,
    val belowTargetText: String,
    val courses: List<PdfCourseSection>,
    val footerDisclaimer: String,
)

internal object AcademicPdfReportBuilder {
    fun build(
        accountId: String?,
        accountUsn: String?,
        profile: Profile?,
        snapshots: List<CourseSnapshot>,
        today: LocalDate,
        generatedAtMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        options: PdfReportOptions = PdfReportOptions(),
    ): PdfReportDocument {
        require(!accountId.isNullOrBlank()) { "Sign in before exporting a PDF report." }
        val activeProfile = requireNotNull(profile) { "Select a semester before exporting a PDF report." }
        require(!activeProfile.demo && activeProfile.belongsToAccount(accountId)) {
            "Only active account semesters can be exported."
        }

        val scopedSnapshots = snapshots
            .filter { it.course.profileId == activeProfile.id }
            .sortedBy { it.course.code }

        val overall = computeOverallAttendanceSummary(scopedSnapshots, today)
        val overallPercentText = overall.overallPercent?.let { "${number(it)}%" } ?: "Unavailable"
        val advanceTotal = scopedSnapshots.sumOf { it.partitionAttendance(today).advanceCount }
        val overallCoverageText = buildString {
            when {
                overall.totalCourseCount == 0 -> append("No courses saved")
                overall.compatibleCourseCount > 0 ->
                    append("Based on ${overall.compatibleCourseCount} of ${overall.totalCourseCount} courses")
                overall.missingAttendanceCount == overall.totalCourseCount ->
                    append("Attendance counts unavailable")
                else -> append("No comparable class counts")
            }
            if (advanceTotal > 0) append(" · $advanceTotal recorded in advance")
        }
        val belowTargetText = when (val count = overall.belowTargetCount) {
            null -> "Below target: Unavailable"
            0 -> "Below target: 0 courses"
            1 -> "Below target: 1 course"
            else -> "Below target: $count courses"
        }

        val studentName = activeProfile.realPortalName() ?: "MSRITian Student"
        val cleanUsn = accountUsn?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val usnLine = if (options.includeUsn && cleanUsn != null) "USN: $cleanUsn" else null
        val semesterLabel = "Semester ${activeProfile.semester}"
        val metadataLine = listOfNotNull(
            activeProfile.branch?.takeIf { it.isNotBlank() }?.let { "Branch $it" },
            activeProfile.section?.takeIf { it.isNotBlank() }?.let { "Section $it" },
        ).joinToString(" · ").takeIf { it.isNotEmpty() }

        val generatedFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        val generatedLabel = "Generated ${generatedFormatter.format(Instant.ofEpochMilli(generatedAtMillis).atZone(zoneId))}"

        val courseSections = scopedSnapshots.map { snapshot ->
            val partition = snapshot.partitionAttendance(today)
            val course = partition.throughTodayCourse
            val shownPct = course.shownPercent
            val attendanceText = shownPct?.let { "${number(it)}%" } ?: "Unavailable"
            val countsText = courseCountsSummary(partition)
            val thresholdText = "Target ${number(course.threshold)}%"
            val finalCieText = when {
                course.finalCie != null -> "Final CIE: ${score(course.finalCie, course.maxCie)}"
                course.maxCie != null -> "Final CIE: Pending / ${number(course.maxCie)}"
                else -> "Final CIE: Pending"
            }
            val sourceDateText = course.sourceDate?.takeIf { it.isNotBlank() }?.let { "Source date $it" }

            val scenario = defaultMarksScenario(snapshot.assessments)
            val components = applicableMarksComponents(
                assessments = snapshot.assessments,
                includeCie3 = scenario.usesThreeTests(),
            )
            val assessments = components.map { item -> formatAssessmentLine(item.assessment) }

            PdfCourseSection(
                code = course.code,
                name = course.name,
                typeLabel = course.type.label,
                attendanceText = attendanceText,
                countsText = countsText,
                thresholdText = thresholdText,
                finalCieText = finalCieText,
                sourceDateText = sourceDateText,
                assessments = assessments,
            )
        }

        return PdfReportDocument(
            title = "Academic Summary",
            studentName = studentName,
            usnLine = usnLine,
            semesterLabel = semesterLabel,
            metadataLine = metadataLine,
            generatedLabel = generatedLabel,
            overallPercentText = overallPercentText,
            overallCoverageText = overallCoverageText,
            belowTargetText = belowTargetText,
            courses = courseSections,
            footerDisclaimer = "Generated from offline MSRITian records. Official portal records remain authoritative.",
        )
    }

    private fun formatAssessmentLine(assessment: Assessment): PdfAssessmentLine {
        val scoreText = when (assessment.publication) {
            Publication.PUBLISHED -> score(assessment.marks, assessment.maximum)
            Publication.PENDING -> assessment.maximum?.let { "Pending / ${number(it)}" } ?: "Pending"
            Publication.UNAVAILABLE -> assessment.maximum?.let { "Unavailable / ${number(it)}" } ?: "Unavailable"
            Publication.INAPPLICABLE -> "Does not apply"
        }
        val avgText = assessment.average?.let { "Avg ${number(it)}" }
        return PdfAssessmentLine(
            label = assessment.label,
            scoreText = scoreText,
            classAverageText = avgText,
        )
    }
}
