package dev.msritian.data

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class AttendanceReliabilityTest {
    @Test fun generatedIntervalsHaveStableIdentityAndPreserveEachUnit() {
        val random = Random(713)
        repeat(2_000) {
            val rows = List(random.nextInt(1, 101)) {
                val start = 540 + random.nextInt(6) * 55
                AttendanceSlot("synthetic", "2026-02-02", start, start + 55, random.nextBoolean())
            }
            val numbered = numberAttendance(rows)
            assertEquals(rows.size, numbered.distinctBy { it.identity() }.size)
            assertEquals(rows.count { it.present }, numbered.count { it.present })
            assertEquals(numbered.toSet(), numberAttendance(rows.shuffled(random)).toSet())
        }
    }

    @Test fun staleCountsAreNeverUsedForTargetsOrAutomaticSimulation() {
        val course = Course("sample", "demo", "LAB", "Sample", CourseType.LAB,
            present = 3, absent = 1, conducted = 4, reportedPercent = 75.0, attendanceIssue = "ATT_STATUS")
        assertEquals(75.0, course.shownPercent!!, 0.0)
        assertFalse(course.hasConsistentPositiveCounts())
        assertNull(computeCourseTargetStats(course))
        assertNull(classesNeededToReachTarget(course))
    }
}
