package dev.msritian.ui

import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerResponsivenessTest {
    @Test fun velocitySwipeRespectsDistanceMinimumSignAndThreshold() {
        val threshold = 300f
        val minDistance = 80f
        val velocityThreshold = 1500f

        // Full distance still wins regardless of velocity.
        assertEquals(PlanSwipe.COMPLETE, planSwipeWithVelocity(300f, threshold, 0f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.EDIT, planSwipeWithVelocity(-300f, threshold, 0f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.COMPLETE, planSwipeWithVelocity(320f, threshold, -2000f, minDistance, velocityThreshold))

        // Fast intentional flick commits once past minimum distance with matching sign.
        assertEquals(PlanSwipe.COMPLETE, planSwipeWithVelocity(80f, threshold, 1500f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.COMPLETE, planSwipeWithVelocity(120f, threshold, 2400f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.EDIT, planSwipeWithVelocity(-80f, threshold, -1500f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.EDIT, planSwipeWithVelocity(-120f, threshold, -2400f, minDistance, velocityThreshold))

        // Tiny fast flick stays RESET so diagonal scrolls do not accidentally commit or open editor.
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(79f, threshold, 3000f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(-79f, threshold, -3000f, minDistance, velocityThreshold))

        // Slow short drag stays RESET.
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(180f, threshold, 1499f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(-180f, threshold, -1499f, minDistance, velocityThreshold))

        // Reversed flick (dragging out, flicking back) resets cleanly.
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(140f, threshold, -2500f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(-140f, threshold, 2500f, minDistance, velocityThreshold))

        // Non-positive threshold always resets.
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(140f, 0f, 3000f, minDistance, velocityThreshold))
        assertEquals(PlanSwipe.RESET, planSwipeWithVelocity(-140f, -10f, -3000f, minDistance, velocityThreshold))
    }

    @Test fun archiveTransitionTrackerIgnoresInitialLoadAndUnrelatedEmissions() {
        val tracker = ArchiveTransitionTracker()
        val taskA = PlanItem("sample", "a", PlanKind.STUDY, "Read notes", "2026-12-15")
        val taskB = PlanItem("sample", "b", PlanKind.DEADLINE, "Submit lab", "2026-12-16")
        val taskC = PlanItem("sample", "c", PlanKind.STUDY, "Practice quiz", "2026-12-17")
        val portal = PlanItem("sample", "p", PlanKind.EXAM, "College event", "2026-12-18", source = EntrySource.PORTAL)

        // Unloaded and initial load must not trigger archive feedback.
        assertFalse(tracker.update(loaded = false, plans = listOf(taskA.copy(completed = true))))
        assertFalse(tracker.update(loaded = true, plans = listOf(taskA, taskB, portal)))

        // Completing A triggers once.
        assertTrue(tracker.update(loaded = true, plans = listOf(taskA.copy(completed = true), taskB, portal)))

        // Unrelated edits, additions, deletions, and repeated emissions do not retrigger or reset.
        assertFalse(tracker.update(loaded = true, plans = listOf(taskA.copy(completed = true), taskB.copy(title = "Submit lab 2"), taskC, portal)))
        assertFalse(tracker.update(loaded = true, plans = listOf(taskA.copy(completed = true), taskC)))

        // Unarchiving does not trigger an archive pulse.
        assertFalse(tracker.update(loaded = true, plans = listOf(taskA, taskC)))

        // Completing C triggers normally, and losing loaded state resets tracking safely.
        assertTrue(tracker.update(loaded = true, plans = listOf(taskA, taskC.copy(completed = true))))
        assertFalse(tracker.update(loaded = false, plans = listOf(taskA, taskC.copy(completed = true))))
        assertFalse(tracker.update(loaded = true, plans = listOf(taskA.copy(completed = true), taskC.copy(completed = true))))
    }

    @Test fun archiveExitRemainingMatchesStaggeredLinearCurveAndClamps() {
        assertEquals(1f, archiveExitRemaining(selected = false, index = 0, exitTimeMs = 180f), 0.0001f)
        assertEquals(1f, archiveExitRemaining(selected = false, index = 5, exitTimeMs = 999f), 0.0001f)

        // Index 0 exits across 0..180 ms.
        assertEquals(1f, archiveExitRemaining(selected = true, index = 0, exitTimeMs = -20f), 0.0001f)
        assertEquals(1f, archiveExitRemaining(selected = true, index = 0, exitTimeMs = 0f), 0.0001f)
        assertEquals(0.5f, archiveExitRemaining(selected = true, index = 0, exitTimeMs = 90f), 0.0001f)
        assertEquals(0f, archiveExitRemaining(selected = true, index = 0, exitTimeMs = 180f), 0.0001f)
        assertEquals(0f, archiveExitRemaining(selected = true, index = 0, exitTimeMs = 500f), 0.0001f)

        // Stagger is 40 ms per row, capped at index 5 (200 ms).
        assertEquals(1f, archiveExitRemaining(selected = true, index = 2, exitTimeMs = 80f), 0.0001f)
        assertEquals(0.5f, archiveExitRemaining(selected = true, index = 2, exitTimeMs = 170f), 0.0001f)
        assertEquals(
            archiveExitRemaining(selected = true, index = 5, exitTimeMs = 290f),
            archiveExitRemaining(selected = true, index = 8, exitTimeMs = 290f),
            0.0001f,
        )
        assertEquals(0.5f, archiveExitRemaining(selected = true, index = 8, exitTimeMs = 290f), 0.0001f)
    }

    @Test fun planCommitPreservesExactlyOnceAcrossStopDisposalAndRollbackRetry() {
        // ON_STOP before animation flush still commits exactly once across later flush and disposal.
        val stopRow = PlanCommit()
        val events = mutableListOf<String>()
        stopRow.begin()
        stopRow.flush { events += "onStop" }
        stopRow.flush { events += "animation" }
        stopRow.flush { events += "onDispose" }
        stopRow.reset()
        stopRow.flush { events += "afterReset" }
        assertEquals(listOf("onStop"), events)

        // Simulated failed write rolls back via reset(), allowing a later retry to commit once more.
        val retryRow = PlanCommit()
        var commits = 0
        retryRow.begin()
        retryRow.flush { commits++ }
        retryRow.reset()
        retryRow.begin()
        retryRow.flush { commits++ }
        retryRow.flush { commits++ }
        assertEquals(2, commits)

        // Non-committing RESET/EDIT paths never call begin(), so disposal and stop never commit.
        val idleRow = PlanCommit()
        var idleCommits = 0
        idleRow.flush { idleCommits++ }
        idleRow.reset()
        idleRow.flush { idleCommits++ }
        assertEquals(0, idleCommits)
    }
}
