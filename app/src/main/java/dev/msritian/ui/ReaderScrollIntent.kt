package dev.msritian.ui

import kotlin.math.abs

/** Distinguishes document travel from taps, scroll jitter and programmatic page jumps. */
internal class ReaderScrollIntent(private val threshold: Float) {
    private var travel = 0f
    private var active = false

    fun scrollBy(consumed: Float): Boolean {
        travel += consumed
        active = active || abs(travel) >= threshold
        return active
    }

    fun settled() {
        travel = 0f
        active = false
    }
}

internal fun readerChromeVisible(manuallyVisible: Boolean, scrolling: Boolean, keepVisible: Boolean): Boolean =
    manuallyVisible && (!scrolling || keepVisible)
