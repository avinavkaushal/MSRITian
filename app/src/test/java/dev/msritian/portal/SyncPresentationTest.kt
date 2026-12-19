package dev.msritian.portal

import dev.msritian.ui.ActionHapticKind
import dev.msritian.ui.ActionHaptics
import dev.msritian.ui.hapticPatternFor
import org.junit.Assert.*
import org.junit.Test

class SyncPresentationTest {
    @Test fun mapsOnlyReportedStages() {
        assertEquals(PillStage.SIGNING_IN, pillStage(SyncStage.SIGNING_IN, "", false))
        assertEquals(PillStage.SIGNING_IN, pillStage(SyncStage.VERIFYING_ACCOUNT, "", false))
        assertEquals(PillStage.CIE, pillStage(SyncStage.READING, "CIE", false))
        assertEquals(PillStage.FETCHING, pillStage(SyncStage.READING, "Attendance", false))
        assertEquals(PillStage.SAVING, pillStage(SyncStage.SAVING, "CIE", false))
    }

    @Test fun promptsAndRecoveryRequireFullUi() {
        for (stage in SyncStage.entries) assertNull(pillStage(stage, "", true))
        for (stage in listOf(SyncStage.BROWSER, SyncStage.FAILED, SyncStage.CANCELLED))
            assertNull(pillStage(stage, "", false))
    }

    @Test fun successFiresOnceAndErrorHasDistinctFeedback() {
        val calls = mutableListOf<ActionHapticKind>()
        val feedback = ActionHaptics { calls.add(it) }
        val completion = RefreshCompletion()
        var updates = 0
        repeat(3) { completion.success(feedback) { updates++ } }
        assertEquals(1, updates)
        assertEquals(listOf(ActionHapticKind.SYNC_SUCCESS), calls)
        assertNotEquals(hapticPatternFor(ActionHapticKind.SYNC_SUCCESS, false).composeFallback,
            hapticPatternFor(ActionHapticKind.SYNC_ERROR, false).composeFallback)
    }
}
