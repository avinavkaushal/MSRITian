package dev.msritian.ui

import androidx.compose.ui.geometry.Rect
import dev.msritian.data.*
import org.junit.Assert.*
import org.junit.Test

class QuickTourTest {
    @Test fun placementKeepsClearOfControlsAtBothEnds() {
        for (height in listOf(120, 280, 360)) {
            for (y in 60..860 step 10) {
                val rect = Rect(10f, y.toFloat(), 330f, y + 60f)
                val top = tourCardTop(40, 940, height, rect, 14)
                assertTrue(top >= 40 && top + height <= 940)
                assertTrue(top + height <= y - 14 || top >= y + 74)
            }
        }
    }

    @Test fun calculatorSampleHasAnOpenSlotAndChangingResults() {
        val scenario = defaultMarksScenario(tourCourse.assessments)
        val slots = buildMarksCalculatorSlots(tourCourse, scenario)
        assertEquals(50.0, scenarioMaxScore(slots, scenario), 0.001)
        for (target in listOf(29.0, 41.0)) {
            val needed = evaluateMarksTarget(slots, scenario, target).singleOpenSlotRequired
            assertEquals(target - 18.0, requireNotNull(needed), 0.00001)
        }
        assertTrue(computeAttendanceTargetStats(17, 20, 78.0)!!.meetsTarget)
        assertFalse(computeAttendanceTargetStats(17, 20, 92.0)!!.meetsTarget)
    }

    @Test fun academicAndPlannerDemosWaitForNext() {
        assertEquals("HOME ATTENDANCE MARKS GPA ADD SWIPE ARCHIVE BELL PROFILE WIDGET PDF",
            QuickTourStep.entries.joinToString(" ") { it.name })
        assertEquals(listOf(QuickTourStep.WIDGET), QuickTourStep.entries.filter { it.automatic })
    }
}

class TourOfferTest {
    @Test fun existingSessionEditAndRepeatedResultsDoNotArm() {
        val existing = TourOffer.IDLE
        assertEquals(existing, existing.syncFinished(true))
        assertEquals(existing, existing.accountSaved(false).syncFinished(true))
        assertEquals(existing, TourOffer.ONBOARDING.accountSaved(false).syncFinished(true))
    }

    @Test fun freshJourneyCanRetryButOnlyPresentsOnMatchingHome() {
        var offer = TourOffer.IDLE
        repeat(2) {
            offer = offer.accountSaved(true).syncFinished(false)
            assertFalse(offer.shouldPresent(true, "sample", "sample"))
            offer = offer.syncFinished(true)
            assertFalse(offer.shouldPresent(false, "sample", "sample"))
            assertFalse(offer.shouldPresent(true, "sample", "other"))
            assertTrue(offer.shouldPresent(true, "sample", "sample"))
            offer = TourOffer.IDLE
            assertFalse(offer.syncFinished(true).shouldPresent(true, "sample", "sample"))
        }
    }
}
