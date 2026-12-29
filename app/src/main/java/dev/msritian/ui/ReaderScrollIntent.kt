package dev.msritian.ui

internal class ReaderScrollIntent(private val distance: Float) {
    var progress = 0f
        private set

    fun reset(value: Float) { progress = value.coerceIn(0f, 1f) }

    fun scrollBy(consumed: Float, blocked: Boolean = false, user: Boolean = true): Float {
        if (blocked) reset(0f)
        else if (user) reset(progress - consumed / distance)
        return progress
    }

    fun target() = if (progress >= .5f) 1f else 0f
}
