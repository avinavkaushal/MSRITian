package dev.msritian.ui

import org.junit.Assert.*
import org.junit.Test

class SliderTicksTest {
    @Test fun halfMarksThrottleAndAlwaysLandOnEndpoints() {
        val ticks = SliderTicks()
        fun move(next: Float, time: Long) = ticks.move(1f, next, 0f..50f, .5f, time)
        assertNull(move(1.24f, 1))
        assertEquals(ActionHapticKind.SLIDER_TICK, move(1.26f, 2))
        assertNull(move(2f, 10))
        assertNull(move(2f, 50))
        assertEquals(ActionHapticKind.SLIDER_TICK, move(2.5f, 55))
        assertEquals(ActionHapticKind.SLIDER_EDGE, move(50f, 56))
        assertNull(move(50f, 90))
        assertEquals(ActionHapticKind.SLIDER_EDGE, move(0f, 95))
    }

    @Test fun attendanceUsesWholePercentsAndRestartsFromCurrentValue() {
        val ticks = SliderTicks()
        fun move(value: Float) = ticks.move(80f, value, 75f..100f, 1f, 10)
        assertNull(move(80.4f))
        assertEquals(ActionHapticKind.SLIDER_TICK, move(80.6f))
        ticks.finish()
        assertNull(move(80f))
        assertEquals(ActionHapticKind.SLIDER_TICK, move(81f))
    }
}
