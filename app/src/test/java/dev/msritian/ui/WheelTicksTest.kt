package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelTicksTest {
    @Test
    fun ignoresInitialAndUnchangedIndex() {
        val ticks = WheelTicks(initialIndex = 600_009)
        assertFalse(ticks.onIndex(600_009, nowMs = 0L))
        assertFalse(ticks.onIndex(600_009, nowMs = 200L))
    }

    @Test
    fun coalescesMultiRowJumpIntoSingleTick() {
        val ticks = WheelTicks(initialIndex = 600_000)
        assertTrue(ticks.onIndex(600_045, nowMs = 100L))
        assertFalse(ticks.onIndex(600_045, nowMs = 200L))
    }

    @Test
    fun throttlesBurstWithoutStarvingContinuousScroll() {
        val ticks = WheelTicks(initialIndex = 0, minIntervalMs = 35L)
        val emittedAt = mutableListOf<Long>()
        val events = listOf(
            1 to 16L,
            2 to 32L,
            3 to 48L,
            4 to 64L,
            10 to 80L,
            15 to 100L,
        )
        for ((index, nowMs) in events) {
            if (ticks.onIndex(index, nowMs)) emittedAt += nowMs
        }
        assertEquals(listOf(16L, 64L, 100L), emittedAt)
    }

    @Test
    fun preservesEveryTickDuringSlowPrecisionScrolling() {
        val ticks = WheelTicks(initialIndex = 10, minIntervalMs = 35L)
        assertTrue(ticks.onIndex(11, nowMs = 100L))
        assertTrue(ticks.onIndex(12, nowMs = 135L))
        assertTrue(ticks.onIndex(11, nowMs = 250L))
        assertTrue(ticks.onIndex(10, nowMs = 400L))
    }

    @Test
    fun alwaysTicksForBinaryPeriodChanges() {
        val ticks = WheelTicks(initialIndex = 0, minIntervalMs = 35L)
        assertTrue(ticks.onIndex(1, nowMs = 10L, alwaysTick = true))
        assertTrue(ticks.onIndex(0, nowMs = 20L, alwaysTick = true))
    }
}
