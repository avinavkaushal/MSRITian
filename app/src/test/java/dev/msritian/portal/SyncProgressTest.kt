package dev.msritian.portal

import org.junit.Assert.*
import org.junit.Test

class SyncProgressTest {
    @Test fun foregroundOnlyAndTerminalStagesHaveNoNotification() {
        for (stage in listOf(SyncStage.BROWSER, SyncStage.SIGNING_IN, SyncStage.CANCELLED, SyncStage.FAILED))
            assertNull(syncProgress(stage, 0, 0, ""))
    }

    @Test fun cancellationStopsAtCommitAndOnlyKnownLabelsAreShown() {
        assertTrue(syncProgress(SyncStage.VERIFYING_ACCOUNT, 0, 0, "")!!.cancellable)
        val reading = syncProgress(SyncStage.READING, 4, 9, "private")!!
        assertEquals(SyncProgress("Syncing · Courses", 4, 9, true), reading)
        assertFalse(syncProgress(SyncStage.SAVING, 9, 9, "")!!.cancellable)
    }
}
