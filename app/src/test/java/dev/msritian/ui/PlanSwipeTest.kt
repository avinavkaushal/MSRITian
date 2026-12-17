package dev.msritian.ui

import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanSwipeTest {
    @Test fun completedTasksGoDirectlyToArchive() {
        val task = PlanItem("sample", "example", PlanKind.STUDY, "Read", "2026-09-01", completed = true)
        assertEquals(PlannerView.ARCHIVE, planDestination(task))
        assertEquals(PlannerView.AGENDA, planDestination(task.copy(completed = false)))
        assertEquals(PlannerView.WEEK, planDestination(task.copy(source = dev.msritian.data.EntrySource.PORTAL)))
    }

    @Test fun gesturesRequireThreshold() {
        assertEquals(PlanSwipe.RESET, planSwipe(99f, 100f))
        assertEquals(PlanSwipe.RESET, planSwipe(25f, 0f))
        assertEquals(PlanSwipe.COMPLETE, planSwipe(100f, 100f))
        assertEquals(PlanSwipe.EDIT, planSwipe(-100f, 100f))
    }
}
