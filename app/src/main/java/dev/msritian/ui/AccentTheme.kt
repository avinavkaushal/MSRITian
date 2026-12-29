package dev.msritian.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Accent colour role bundle tuned independently for light and dark surfaces.
 *
 * Separating [accent] (fills, bars, active borders, Material primary) from
 * [accentText] (small clickable text, links, inline icons) ensures every role
 * satisfies unrounded WCAG AA contrast without sacrificing vibrancy or ink legibility.
 */
@Immutable
data class AccentPalette(
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val focusRing: Color,
    val primaryFixedDim: Color,
    val onPrimaryFixed: Color,
)

/**
 * User-selectable app-wide accent presets.
 *
 * [storageKey] is the stable persisted identifier stored in preferences; changing an
 * enum entry name must not invalidate stored user preferences.
 */
enum class AccentColor(
    val storageKey: String,
    val label: String,
    val swatch: Color,
    internal val lightPalette: AccentPalette,
    internal val darkPalette: AccentPalette,
) {
    BLUE(
        storageKey = "BLUE",
        label = "Blue",
        swatch = Color(0xFF2563EB),
        lightPalette = AccentPalette(
            accent = Color(0xFF1B4ED8),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF1B4ED8),
            accentContainer = Color(0xFFEAF0FD),
            onAccentContainer = Color(0xFF12369E),
            focusRing = Color(0xFF1B4ED8),
            primaryFixedDim = Color(0xFFCBD9FB),
            onPrimaryFixed = Color(0xFF0D256E),
        ),
        // Lifted from #346BF1 (2.99921:1 vs #2C2C2E) to #5C90FF (4.57:1 vs #2C2C2E, 5.81:1 ink).
        darkPalette = AccentPalette(
            accent = Color(0xFF5C90FF),
            onAccent = Color(0xFF06163B),
            accentText = Color(0xFF7CA6FF),
            accentContainer = Color(0xFF11224D),
            onAccentContainer = Color(0xFFD8E4FF),
            focusRing = Color(0xFF7CA6FF),
            primaryFixedDim = Color(0xFFCBD9FB),
            onPrimaryFixed = Color(0xFF0D256E),
        ),
    ),
    PINK(
        storageKey = "PINK",
        label = "Pink",
        swatch = Color(0xFFEC4899),
        lightPalette = AccentPalette(
            accent = Color(0xFFC01F6B),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFFB81D66),
            accentContainer = Color(0xFFFCEAF3),
            onAccentContainer = Color(0xFF8C134C),
            focusRing = Color(0xFFB81D66),
            primaryFixedDim = Color(0xFFF7C7DE),
            onPrimaryFixed = Color(0xFF6B0E3B),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFF464AB),
            onAccent = Color(0xFF1F0411),
            accentText = Color(0xFFFF7AB8),
            accentContainer = Color(0xFF441028),
            onAccentContainer = Color(0xFFFFD9EA),
            focusRing = Color(0xFFFF7AB8),
            primaryFixedDim = Color(0xFFF7C7DE),
            onPrimaryFixed = Color(0xFF6B0E3B),
        ),
    ),
    RED(
        storageKey = "RED",
        label = "Red",
        swatch = Color(0xFFBE123C),
        lightPalette = AccentPalette(
            accent = Color(0xFF9F1239),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF9F1239),
            accentContainer = Color(0xFFFCECEF),
            onAccentContainer = Color(0xFF7A0B2B),
            focusRing = Color(0xFF9F1239),
            primaryFixedDim = Color(0xFFF4C3CE),
            onPrimaryFixed = Color(0xFF5E0821),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFF56480),
            onAccent = Color(0xFF1E040B),
            accentText = Color(0xFFFA849D),
            accentContainer = Color(0xFF3D0F1B),
            onAccentContainer = Color(0xFFFFE0E5),
            focusRing = Color(0xFFFA849D),
            primaryFixedDim = Color(0xFFF4C3CE),
            onPrimaryFixed = Color(0xFF5E0821),
        ),
    ),
    ORANGE(
        storageKey = "ORANGE",
        label = "Orange",
        swatch = Color(0xFFEA580C),
        lightPalette = AccentPalette(
            accent = Color(0xFFC2410C),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFFB83B0A),
            accentContainer = Color(0xFFFFF0E6),
            onAccentContainer = Color(0xFF8C2B05),
            focusRing = Color(0xFFC2410C),
            primaryFixedDim = Color(0xFFFCD2B8),
            onPrimaryFixed = Color(0xFF6C2004),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFF97316),
            onAccent = Color(0xFF1A0B00),
            accentText = Color(0xFFFB923C),
            accentContainer = Color(0xFF3E1E08),
            onAccentContainer = Color(0xFFFFE2CC),
            focusRing = Color(0xFFFB923C),
            primaryFixedDim = Color(0xFFFCD2B8),
            onPrimaryFixed = Color(0xFF6C2004),
        ),
    ),
    YELLOW(
        storageKey = "YELLOW",
        label = "Yellow",
        swatch = Color(0xFFEAB308),
        lightPalette = AccentPalette(
            accent = Color(0xFF8A5A00),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF8A5A00),
            accentContainer = Color(0xFFFEF7DC),
            onAccentContainer = Color(0xFF6B4400),
            focusRing = Color(0xFF8A5A00),
            primaryFixedDim = Color(0xFFF8E299),
            onPrimaryFixed = Color(0xFF4F3200),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFFACC15),
            onAccent = Color(0xFF1C1500),
            accentText = Color(0xFFFDE047),
            accentContainer = Color(0xFF382E05),
            onAccentContainer = Color(0xFFFEF3B8),
            focusRing = Color(0xFFFDE047),
            primaryFixedDim = Color(0xFFF8E299),
            onPrimaryFixed = Color(0xFF4F3200),
        ),
    ),
    GREEN(
        storageKey = "GREEN",
        label = "Green",
        swatch = Color(0xFF16A34A),
        lightPalette = AccentPalette(
            accent = Color(0xFF166534),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF166534),
            accentContainer = Color(0xFFE8F5EC),
            onAccentContainer = Color(0xFF104926),
            focusRing = Color(0xFF166534),
            primaryFixedDim = Color(0xFFBBE0C7),
            onPrimaryFixed = Color(0xFF0B361C),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFF4EB383),
            onAccent = Color(0xFF04190F),
            accentText = Color(0xFF6EE7A8),
            accentContainer = Color(0xFF0F3021),
            onAccentContainer = Color(0xFFCCF7DF),
            focusRing = Color(0xFF6EE7A8),
            primaryFixedDim = Color(0xFFBBE0C7),
            onPrimaryFixed = Color(0xFF0B361C),
        ),
    ),
    TEAL(
        storageKey = "TEAL",
        label = "Teal",
        swatch = Color(0xFF0D9488),
        lightPalette = AccentPalette(
            accent = Color(0xFF0F766E),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF0F766E),
            accentContainer = Color(0xFFE6F6F4),
            onAccentContainer = Color(0xFF0B544F),
            focusRing = Color(0xFF0F766E),
            primaryFixedDim = Color(0xFFB2E2DD),
            onPrimaryFixed = Color(0xFF073D39),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFF14B8A6),
            onAccent = Color(0xFF021C19),
            accentText = Color(0xFF4FD1C5),
            accentContainer = Color(0xFF0A312D),
            onAccentContainer = Color(0xFFCCF5F0),
            focusRing = Color(0xFF4FD1C5),
            primaryFixedDim = Color(0xFFB2E2DD),
            onPrimaryFixed = Color(0xFF073D39),
        ),
    ),
    PURPLE(
        storageKey = "PURPLE",
        label = "Purple",
        swatch = Color(0xFF7C3AED),
        lightPalette = AccentPalette(
            accent = Color(0xFF6D28D9),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF6D28D9),
            accentContainer = Color(0xFFF2ECFE),
            onAccentContainer = Color(0xFF4C1D95),
            focusRing = Color(0xFF6D28D9),
            primaryFixedDim = Color(0xFFDAC9FA),
            onPrimaryFixed = Color(0xFF3B1578),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFA47DF8),
            onAccent = Color(0xFF14072E),
            accentText = Color(0xFFC4B0FC),
            accentContainer = Color(0xFF27144D),
            onAccentContainer = Color(0xFFEAE0FF),
            focusRing = Color(0xFFC4B0FC),
            primaryFixedDim = Color(0xFFDAC9FA),
            onPrimaryFixed = Color(0xFF3B1578),
        ),
    ),
    MONOCHROME(
        storageKey = "MONOCHROME",
        label = "Monochrome",
        swatch = Color(0xFF52525B),
        lightPalette = AccentPalette(
            accent = Color(0xFF18181B),
            onAccent = Color(0xFFFFFFFF),
            accentText = Color(0xFF18181B),
            accentContainer = Color(0xFFE4E4E7),
            onAccentContainer = Color(0xFF18181B),
            focusRing = Color(0xFF18181B),
            primaryFixedDim = Color(0xFFD4D4D8),
            onPrimaryFixed = Color(0xFF09090B),
        ),
        darkPalette = AccentPalette(
            accent = Color(0xFFF4F4F5),
            onAccent = Color(0xFF09090B),
            accentText = Color(0xFFE4E4E7),
            accentContainer = Color(0xFF2F2F34),
            onAccentContainer = Color(0xFFF4F4F5),
            focusRing = Color(0xFFE4E4E7),
            primaryFixedDim = Color(0xFFD4D4D8),
            onPrimaryFixed = Color(0xFF09090B),
        ),
    ),
    ;

    fun palette(dark: Boolean): AccentPalette = if (dark) darkPalette else lightPalette

    companion object {
        val DEFAULT: AccentColor = BLUE
    }
}

internal fun parseAccent(raw: String?): AccentColor =
    AccentColor.entries.firstOrNull { it.storageKey == raw } ?: AccentColor.DEFAULT

internal fun parseCachedAccent(raw: String?): AccentColor? =
    raw?.let { value -> AccentColor.entries.firstOrNull { it.storageKey == value } }
