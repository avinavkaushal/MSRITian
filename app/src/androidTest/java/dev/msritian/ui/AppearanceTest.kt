package dev.msritian.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun paletteAndMaterialRolesAgreeInBothModes() {
        for (dark in listOf(false, true)) {
            val palette = if (dark) msritianDarkColors() else msritianLightColors()
            val scheme = msritianMaterialColorScheme(dark)
            assertEquals(if (dark) Color.Black else Color(0xFFF2F2F7), scheme.background)
            assertEquals(if (dark) Color(0xFF1C1C1E) else Color.White, scheme.surface)
            assertEquals(if (dark) Color(0xFF5C90FF) else Color(0xFF1B4ED8), scheme.primary)
            assertEquals(palette.action, scheme.primary)
            assertEquals(palette.onAccent, scheme.onPrimary)
            assertEquals(palette.onAccent, palette.onAction)
            assertEquals(palette.text, scheme.onSurface)
            assertEquals(palette.muted, scheme.onSurfaceVariant)
            assertEquals(palette.border, scheme.outlineVariant)
            assertEquals(palette.input, scheme.outline)
            assertEquals(palette.error, scheme.error)
            assertEquals(Color(0xFFFE9A00), palette.warning)
            for ((foreground, background) in listOf(
                scheme.onPrimary to scheme.primary,
                palette.accentText to palette.surfaceElevated,
                scheme.onSurfaceVariant to scheme.surface,
                scheme.onSurfaceVariant to scheme.background,
                scheme.onBackground to scheme.background,
            )) {
                val a = foreground.luminance()
                val b = background.luminance()
                assertTrue((maxOf(a, b) + .05) / (minOf(a, b) + .05) >= 4.5)
            }
        }
    }
}
