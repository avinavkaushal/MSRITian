package dev.msritian.ui

import dev.msritian.R
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {
    @Test
    fun choosesGreetingAtEachLocalHourBoundary() {
        val expected = mapOf(
            0 to R.string.home_empty_title,
            4 to R.string.home_empty_title,
            5 to R.string.home_good_morning,
            11 to R.string.home_good_morning,
            12 to R.string.home_good_afternoon,
            16 to R.string.home_good_afternoon,
            17 to R.string.home_good_evening,
            20 to R.string.home_good_evening,
            21 to R.string.home_empty_title,
            23 to R.string.home_empty_title,
        )
        expected.forEach { (hour, greeting) ->
            assertEquals("Hour $hour", greeting, homeGreetingResource(hour))
        }
    }
}
