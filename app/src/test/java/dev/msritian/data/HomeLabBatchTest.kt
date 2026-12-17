package dev.msritian.data

import org.junit.Assert.*
import org.junit.Test

class HomeLabBatchTest {
    private fun slot(id: String, label: String?, source: EntrySource = EntrySource.PORTAL) =
        TimetableEntry(id, "sample", "lab", 1, 600, 720, source = source, batch = label)

    @Test fun filterKeepsLecturesUnknownLabelsAndManualEntriesWithoutChangingPlanner() {
        val week = listOf(slot("lecture", null), slot("one", "BATCH 1"), slot("two", "Batch: 2"),
            slot("shared", "1 / 2"), slot("manual", "Batch 1", EntrySource.MANUAL))
        assertSame(week, homeBatchEntries(week, null))
        assertEquals(listOf("lecture", "two", "shared", "manual"), homeBatchEntries(week, "2").map { it.id })
        assertEquals(5, week.size)
    }

    @Test fun groupCodesDoNotMatchBySubstring() {
        val week = listOf(slot("a", "a1 batch"), slot("b", "Batch B1"), slot("long", "Batch A10"))
        assertEquals(listOf("a"), homeBatchEntries(week, "A1").map { it.id })
        assertEquals("3", labBatchId(" batch – 3 "))
    }
}
