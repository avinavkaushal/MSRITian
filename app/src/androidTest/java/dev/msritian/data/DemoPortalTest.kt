package dev.msritian.data

import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.sync.DemoPortal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DemoPortalTest {
    private val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets

    @Test fun readsAllLinkedPagesAndAppliesOnlyCompleteSnapshots() = runBlocking {
        var interrupt = false
        val visited = mutableListOf<String>()
        val portal = DemoPortal {
            visited += it
            if (interrupt && it == "CSL302-marks.xhtml") throw IOException()
            assets.open("sync_demo/$it")
        }
        var snapshot = portal.read(false) { _, _ -> }
        assertEquals(7, visited.distinct().size)
        assertEquals(3, snapshot.courses.size)
        val initial = snapshot
        interrupt = true
        assertTrue(runCatching { snapshot = portal.read(true) { _, _ -> } }.exceptionOrNull() is IOException)
        assertSame(initial, snapshot)
        interrupt = false
        snapshot = portal.read(true) { _, _ -> }
        val tests = snapshot.courses.first().assessments
        assertEquals(26.0, tests.single { it.key == "t1" }.marks!!, 0.0)
        assertEquals(27.0, tests.single { it.key == "t2" }.marks!!, 0.0)
        assertEquals(snapshot, portal.read(true) { _, _ -> })
    }
}
