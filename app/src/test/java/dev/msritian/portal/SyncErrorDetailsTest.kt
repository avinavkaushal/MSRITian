package dev.msritian.portal

import dev.msritian.portal.PortalBridgePolicy.FailureReason
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncErrorDetailsTest {
    @Test fun onlyShowsKnownAttendanceReasons() {
        fun details(code: String) = syncErrorDetails(
            FailureReason.UNEXPECTED_PAYLOAD, SyncStage.READING, 2, 10, code, "Attendance", "14",
        )
        assertTrue(details("ATT_DUPLICATE").startsWith("Error: ATT_DUPLICATE\n"))
        assertTrue(details("ATT_UNKNOWN").startsWith("Error: UNEXPECTED_PAYLOAD\n"))
    }

    @Test fun rejectsUntrustedTextAndInvalidCounts() {
        val details = syncErrorDetails(
            FailureReason.UNEXPECTED_PAYLOAD, SyncStage.READING, 99, 45,
            "HTTP_ERROR\nprivate", "Attendance/private", "14",
        )
        assertTrue(details.startsWith("Error: UNEXPECTED_PAYLOAD\nStage: READING\nCourse progress: unavailable\nMSRITian "))
        assertTrue(details.endsWith("Android 14"))
    }

    @Test fun preservesFailedPageAndProgressBeyondTenCourses() {
        val details = syncErrorDetails(
            FailureReason.UNEXPECTED_PAYLOAD, SyncStage.READING, 11, 12,
            "HTTP_ERROR", "Attendance", "15",
        )
        assertTrue(details.startsWith("Error: HTTP_ERROR\nStage: Attendance\nCourse progress: 11/12\n"))
    }
}
