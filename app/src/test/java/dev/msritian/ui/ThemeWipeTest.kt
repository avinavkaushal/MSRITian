package dev.msritian.ui

import org.junit.Assert.*
import org.junit.Test

class ThemeWipeTest {
    @Test fun shortcutUsesRenderedThemeIncludingSystem() {
        for (mode in Appearance.entries) for (system in listOf(true, false)) {
            val dark = resolveDarkTheme(mode, system)
            val result = oppositeAppearance(dark)
            assertNotEquals(Appearance.SYSTEM, result)
            assertEquals(!dark, resolveDarkTheme(result, system))
        }
    }

    @Test fun radiusReachesEveryCornerFromAnyQuadrant() {
        for (x in listOf(0f, 50f, 100f)) for (y in listOf(0f, 120f, 240f)) {
            val r = revealRadius(100f, 240f, x, y)
            val distances = listOf(0f, 100f).flatMap { a ->
                listOf(0f, 240f).map { b -> kotlin.math.hypot(x - a, y - b) }
            }
            assertEquals(distances.max(), r, .001f)
        }
    }
}
