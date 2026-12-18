package dev.msritian.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DeletePlansTest {
    private val task = PlanItem("a", "one", PlanKind.STUDY, "Study", "2026-06-11", completed = true)
    private val second = task.copy(id = "two")
    private val writes = mutableListOf<List<String>>()

    private fun delete(vararg plans: PlanItem) = runBlocking {
        deleteManualPlans("a", setOf("one", "two"), plans.toList()) { writes.add(it) }
    }

    @Test fun deletesOnce() {
        delete(task, second)
        assertEquals(listOf(listOf("one", "two")), writes)
    }

    @Test fun validatesEntireBatchBeforeWriting() {
        assertThrows(IllegalArgumentException::class.java) { delete(task) }
        assertThrows(IllegalArgumentException::class.java) { delete(task, second.copy(profileId = "b")) }
        assertThrows(IllegalArgumentException::class.java) { delete(task, second.copy(source = EntrySource.PORTAL)) }
        assertEquals(0, writes.size)
    }
}
