package dev.msritian.ui

import dev.msritian.credits.AbsoluteGrade
import dev.msritian.credits.formatCreditValue
import dev.msritian.credits.gradeTargets
import org.junit.Assert.*
import org.junit.Test

class DashboardEntryTest {
    @Test fun onlyFreshOffscreenAcademicDetailsCanStageRows() {
        assertTrue(canStageDetail(true, 0, 0))
        assertFalse(canStageDetail(false, 0, 0))
        assertFalse(canStageDetail(true, 2, 0))
        assertFalse(canStageDetail(true, 0, 24))
    }

    @Test fun gpaTargetsKeepDisabledGradesAndOnePassThreshold() {
        val targets = gradeTargets(40.0)
        assertEquals(AbsoluteGrade.O to 50.0, targets.first())
        assertEquals(AbsoluteGrade.B to 17.5, targets.last())
        assertEquals(1, targets.count { it.second == 17.5 })
        assertNull(gradeTargets(20.0).first().second)
        assertEquals("0", formatCreditValue(-0.004))
        assertEquals("0.01", formatCreditValue(0.005))
        assertEquals("1000", formatCreditValue(1000.0))
        assertEquals("17.5", formatCreditValue(17.50))
        assertEquals("—", formatCreditValue(Double.NaN))
    }

    @Test fun homeReusesOnlyTheDefaultWeek() {
        assertTrue(canReuseHome(true, false, false, false))
        assertFalse(canReuseHome(false, false, false, false))
        assertFalse(canReuseHome(true, true, false, false))
        assertFalse(canReuseHome(true, false, true, false))
        assertFalse(canReuseHome(true, false, false, true))
    }
}
