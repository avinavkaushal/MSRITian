package dev.msritian.ui

import androidx.compose.animation.core.FloatTweenSpec
import androidx.compose.ui.geometry.Offset
import dev.msritian.data.Course
import dev.msritian.data.CourseType
import dev.msritian.portal.PortalBridgePolicy.FailureReason
import dev.msritian.portal.SyncStage
import dev.msritian.portal.recordsUnchanged
import dev.msritian.portal.syncFraction
import dev.msritian.portal.syncSteps
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UiPolishTest {
    @Test fun dockHostsReuseTheInFlightPositionInBothDirections() = runBlocking {
        val motion = DockMotion()
        val home = motion.position(50f)
        home.snapTo(126f)
        val profile = motion.position(350f)
        assertSame(home, profile)
        assertEquals(126f, profile.value, 0f)
        profile.snapTo(290f)
        assertEquals(290f, motion.position(150f).value, 0f)
    }

    @Test fun zoomKeepsTheSamePagePointThroughIntermediateFramesAndReversal() {
        val spec = FloatTweenSpec(readerZoomSpec.durationMillis, easing = readerZoomSpec.easing)
        fun frame(ms: Long, from: Float, to: Float) = spec.getValueFromNanos(ms * 1_000_000, from, to, 0f)
        val frames = (0L..275L step 25).map { frame(it, 1f, 2f) }
        assertTrue(frames.zipWithNext().all { (a, b) -> b > a })
        assertEquals(2f, frames.last(), 0f)
        val interrupted = frames[3]
        assertEquals(interrupted, frame(0, interrupted, 1f), 0f)
        assertTrue(frame(75, interrupted, 1f) in 1.001f..(interrupted - .001f))
        for (x in listOf(0f, 186f, 800f)) {
            val tap = Offset(x, 210f)
            val anchor = ZoomAnchor(4, Offset(x, 310f))
            frames.forEach { zoom ->
                assertEquals(x, x * zoom - anchor.panAt(tap, zoom, 800), .51f)
                assertEquals(tap.y, 310f * zoom - anchor.scrollAt(tap, zoom, -48) + 48, .51f)
            }
        }
        assertEquals(0, ZoomAnchor(0, Offset.Zero).panAt(Offset(200f, 0f), 2f, 800))
    }

    @Test fun batchFallbackIsIndependentOfSavedChoice() {
        val defaults = listOf("1", "2", "3")
        for (choice in defaults + null) assertEquals(defaults, labBatchOptions(listOf(null, "Lecture"), choice))
        assertEquals(defaults + "A4", labBatchOptions(emptyList(), "A4"))
        assertEquals(listOf("2", "5", "10", "A1", "B3"),
            labBatchOptions(listOf("Batch 10", "2", "Batch 5", "a1 batch", "Batch A1"), "B3"))
    }

    @Test fun onlyMeasuredReadProgressIsDeterminate() {
        assertEquals(listOf(SyncStage.SIGNING_IN, SyncStage.VERIFYING_ACCOUNT, SyncStage.READING, SyncStage.SAVING), syncSteps)
        for (stage in syncSteps - SyncStage.READING) assertNull(syncFraction(stage, 2, 8))
        assertNull(syncFraction(SyncStage.READING, 0, 0))
        assertEquals(0f, syncFraction(SyncStage.READING, 0, 8))
        assertEquals(.25f, syncFraction(SyncStage.READING, 2, 8))
        assertEquals(1f, syncFraction(SyncStage.READING, 8, 8))
    }

    @Test fun ambiguousFailuresNeverPromiseUnchangedRecords() {
        assertTrue(FailureReason.VERIFICATION_REQUIRED.recordsUnchanged())
        assertFalse(FailureReason.ACCOUNT_CHANGED.recordsUnchanged())
        assertFalse(FailureReason.UNEXPECTED_PAYLOAD.recordsUnchanged())
        assertFalse(FailureReason.SESSION_CRASHED.recordsUnchanged())
        assertFalse(null.recordsUnchanged())
    }

    @Test fun attendanceComparisonSuppressesDifferencesFromDisplayRounding() {
        val course = Course("test", "fixture", "ZZ101", "Synthetic course", CourseType.THEORY,
            present = 10, absent = 3, conducted = 13, reportedPercent = 77.0)
        assertNull(attendanceCountMismatch(course))
        assertNull(attendanceCountMismatch(course.copy(reportedPercent = 76.9)))
        assertNull(attendanceCountMismatch(course.copy(reportedPercent = 76.92)))
        assertNull(attendanceCountMismatch(course.copy(present = null)))
        val mismatch = attendanceCountMismatch(course.copy(reportedPercent = 80.0))
        assertEquals("Portal shows ${number(80.0)}%, your class count gives ${number(1000.0 / 13)}%", mismatch)
    }

    @Test fun clockCoversEveryStoredMinute() {
        assertEquals(ClockTime(9, 0, false), ClockTime.from(DefaultPlannerTime))
        assertEquals(0, ClockTime(12, 0, false).minutes())
        assertEquals(720, ClockTime(12, 0, true).minutes())
        assertEquals(60, ClockTime(1, 0, false).minutes())
        assertEquals(780, ClockTime(1, 0, true).minutes())
        assertEquals(1439, ClockTime(11, 59, true).minutes())
        for (minute in 0..1439) assertEquals(minute, ClockTime.from(minute).minutes())
    }

    @Test fun wheelBoundariesAndTypedInput() {
        val hour = ClockWheel.Hour
        val minute = ClockWheel.Minute
        assertEquals(12, hour.value(hour.index(1) - 1))
        assertEquals(1, hour.value(hour.index(12) + 1))
        assertEquals(0, minute.value(minute.index(59) + 1))
        assertEquals(59, minute.value(minute.index(0) - 1))
        assertFalse(ClockWheel.Period.looping)
        assertEquals(7, hour.parse("", 7))
        assertEquals(0, minute.parse("00", 59))
        assertEquals(59, minute.parse("59", 0))
        assertNull(minute.parse("60", 0))
        for (text in listOf("0", "13", "123", "-1", "x")) assertNull(hour.parse(text, 9))
    }
}
