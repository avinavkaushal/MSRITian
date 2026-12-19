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

    @Test fun completionAndDisposalShareOneCommit() {
        for (disposeFirst in listOf(true, false)) {
            val row = PlanCommit()
            val calls = mutableListOf<String>()
            row.flush { calls += "idle" }
            row.begin()
            if (disposeFirst) row.flush { calls += "dispose" }
            row.flush { calls += "animation" }
            row.flush { calls += "dispose" }
            assertEquals(listOf(if (disposeFirst) "dispose" else "animation"), calls)
        }
    }

    @Test fun independentRowsResetAndIgnoreReentrantFlushes() {
        val rows = List(3) { PlanCommit() }
        var count = 0
        rows.forEach { it.begin() }
        rows.forEach { row ->
            row.flush {
                count++
                row.flush { count++ }
            }
            row.reset()
            row.flush { count++ }
        }
        assertEquals(3, count)
        rows.first().begin()
        rows.first().flush { count++ }
        assertEquals(4, count)
    }
}
