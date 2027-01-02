package dev.msritian.ui

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R

/**
 * Semantic color palette for MSRITian across light and dark modes.
 *
 * Exposes every exact design token alongside derived accessible container,
 * foreground, status, and keyboard-focus roles.
 */
@Immutable
data class MsritianColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val control: Color,
    val selectedTab: Color,
    val cardBorder: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val inOverlay: Boolean = false,
    val accent: Color,
    val action: Color,
    val accentText: Color,
    val search: Color,
    val current: Color,
    val error: Color,
    val errorText: Color,
    val warning: Color,
    val warningText: Color,
    val onAccent: Color,
    val onAction: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val onSearch: Color,
    val onCurrent: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val focusRing: Color,
    val scrim: Color,
    val emptyArtStroke: Color,
) {
    val text get() = textPrimary
    val muted get() = textSecondary
    val border get() = divider
    val controls get() = control
    val input get() = control
    val selection get() = selectedTab
    val highlight get() = control
    val message get() = control
    val code get() = surface
    val raised get() = surfaceElevated
    val overlay get() = surfaceElevated
    val subtle get() = control
    val terminal get() = surface
    val sidebar get() = background
    val track get() = if (isDark && !inOverlay) surface else control
    // In dark sheets both control and surface inherit the selected tab color.
    val segmentTrack get() = if (track == selection) surfaceElevated else track
    val cardStroke get() = if (isDark) androidx.compose.foundation.BorderStroke(1.dp, cardBorder) else null
}

internal fun MsritianColors.readableInk(preferred: Color, fill: Color): Color {
    val base = fill.luminance() + .05f
    // Darken light-mode inks or lift dark-mode inks only as far as the tinted surface needs.
    for (step in 0..20) {
        val ink = lerp(preferred, textPrimary, step / 20f)
        val light = ink.luminance() + .05f
        if (maxOf(light, base) >= 4.5f * minOf(light, base)) return ink
    }
    return textPrimary
}

internal val GlassWhite = Color.White
internal val GlassBlack = Color.Black

internal fun MsritianColors.forOverlay(): MsritianColors =
    if (isDark) copy(
        surface = selectedTab,
        control = selectedTab,
        textSecondary = readableInk(textSecondary, selectedTab),
        inOverlay = true,
    )
    else copy(inOverlay = true)

internal fun MsritianColors.forDialog(): MsritianColors {
    if (!isDark) return this
    val button = Color(0xFF303032)
    return copy(
        surface = Color(0xFF28282A),
        surfaceElevated = Color(0xFF28282A),
        control = button,
        textSecondary = Color(0xFFC7C7CC),
        error = destructiveDialogText,
        errorText = destructiveDialogText,
        accentText = readableInk(accentText, button),
        inOverlay = true,
    )
}

@Composable
internal fun ElevatedTheme(dialog: Boolean = false, content: @Composable () -> Unit) {
    val overlay = MsritianTheme.colors.forOverlay()
    val nested = if (dialog) overlay.forDialog() else overlay
    val scheme = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalMsritianColors provides nested) {
        MaterialTheme(
            colorScheme = scheme.copy(
                surface = nested.surface,
                surfaceVariant = nested.control,
                surfaceContainerLow = nested.surface,
                surfaceContainer = nested.surfaceElevated,
                surfaceContainerHigh = nested.surfaceElevated,
                surfaceContainerHighest = nested.control,
                secondaryContainer = nested.control,
                outline = nested.control,
            ),
            content = content,
        )
    }
}

/**
 * SF Pro-inspired Inter semantic text roles using scalable [sp] units.
 */
@Immutable
data class MsritianTypography(
    val largeTitle: TextStyle,
    val title1: TextStyle,
    val title: TextStyle,
    val title2: TextStyle,
    val headline: TextStyle,
    val subheadline: TextStyle,
    val body: TextStyle,
    val bodySecondary: TextStyle,
    val caption: TextStyle,
    val captionMedium: TextStyle,
    val action: TextStyle,
    val micro: TextStyle,
    val numericHero: TextStyle,
    val numericTitle: TextStyle,
    val numericBody: TextStyle,
    val code: TextStyle,
    val terminal: TextStyle,
)

/**
 * Restrained, concentric corner radius tokens across controls, inputs, and grouped cards.
 */
@Immutable
data class MsritianShapes(
    val badge: CornerBasedShape = RoundedCornerShape(8.dp),
    val small: CornerBasedShape = RoundedCornerShape(12.dp),
    val button: CornerBasedShape = RoundedCornerShape(14.dp),
    val input: CornerBasedShape = RoundedCornerShape(14.dp),
    val card: CornerBasedShape = RoundedCornerShape(16.dp),
    val segmentedThumb: CornerBasedShape = RoundedCornerShape(14.dp),
    val sheet: CornerBasedShape = RoundedCornerShape(24.dp),
)

/** Returns the semantic light color palette for [accent]. */
fun msritianLightColors(accent: AccentColor = AccentColor.DEFAULT): MsritianColors =
    LightSemanticPalettes[accent.ordinal]

/** Returns the semantic dark color palette for [accent]. */
fun msritianDarkColors(accent: AccentColor = AccentColor.DEFAULT): MsritianColors =
    DarkSemanticPalettes[accent.ordinal]

/** Returns the complete Material 3 [ColorScheme] for [dark] and [accent]. */
fun msritianMaterialColorScheme(dark: Boolean, accent: AccentColor = AccentColor.DEFAULT): ColorScheme =
    if (dark) DarkMaterialColorSchemes[accent.ordinal] else LightMaterialColorSchemes[accent.ordinal]

private fun buildSemanticColors(dark: Boolean, accentPreset: AccentColor): MsritianColors {
    val palette = accentPreset.palette(dark)
    return if (dark) {
        MsritianColors(
            isDark = true,
            background = Color(0xFF000000),
            surface = Color(0xFF1C1C1E),
            surfaceElevated = Color(0xFF2C2C2E),
            control = Color(0xFF2C2C2E),
            selectedTab = Color(0xFF3A3A3C),
            cardBorder = Color(0xFF2C2C2E),
            divider = Color(0xFF38383A),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFF98989F),
            accent = palette.accent,
            action = palette.accent,
            accentText = palette.accentText,
            search = Color(0xFF8C6C1F),
            current = Color(0xFFEEA52B),
            error = Color(0xFFFB414A),
            errorText = Color(0xFFFF8086),
            warning = Color(0xFFFE9A00),
            warningText = Color(0xFFFE9A00),
            onAccent = palette.onAccent,
            onAction = palette.onAccent,
            accentContainer = palette.accentContainer,
            onAccentContainer = palette.onAccentContainer,
            onSearch = GlassWhite,
            onCurrent = GlassBlack,
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFF2C0B0E),
            onErrorContainer = Color(0xFFFFD6D8),
            onWarning = GlassBlack,
            warningContainer = Color(0xFF291B00),
            onWarningContainer = Color(0xFFFFD280),
            success = Color(0xFF22C55E),
            onSuccess = Color(0xFF052E16),
            successContainer = Color(0xFF072916),
            onSuccessContainer = Color(0xFFBBF7D0),
            focusRing = palette.focusRing,
            scrim = Color(0x80000000),
            emptyArtStroke = Color(0xFFD6D6DB),
        )
    } else {
        MsritianColors(
            isDark = false,
            background = Color(0xFFF2F2F7),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFFFFFFF),
            control = Color(0xFFE5E5EA),
            selectedTab = Color(0xFFFFFFFF),
            cardBorder = Color.Transparent,
            divider = Color(0xFFC6C6C8),
            textPrimary = Color(0xFF000000),
            textSecondary = Color(0xFF6C6C70),
            accent = palette.accent,
            action = palette.accent,
            accentText = palette.accentText,
            search = Color(0xFFFFDE8B),
            current = Color(0xFFEEA52B),
            error = Color(0xFFFB2C36),
            errorText = Color(0xFFA6131C),
            warning = Color(0xFFFE9A00),
            warningText = Color(0xFF8A5000),
            onAccent = palette.onAccent,
            onAction = palette.onAccent,
            accentContainer = palette.accentContainer,
            onAccentContainer = palette.onAccentContainer,
            onSearch = GlassBlack,
            onCurrent = GlassBlack,
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFEF2F2),
            onErrorContainer = Color(0xFFA6131C),
            onWarning = GlassBlack,
            warningContainer = Color(0xFFFFF6E5),
            onWarningContainer = Color(0xFF8A5000),
            success = Color(0xFF15803D),
            onSuccess = Color(0xFFFFFFFF),
            successContainer = Color(0xFFECFDF5),
            onSuccessContainer = Color(0xFF14532D),
            focusRing = palette.focusRing,
            scrim = Color(0x52000000),
            emptyArtStroke = Color(0xFF6E6E73),
        )
    }
}

private fun buildMaterialColorScheme(
    light: MsritianColors,
    dark: MsritianColors,
    isDark: Boolean,
    accentPreset: AccentColor,
): ColorScheme {
    val lightPalette = accentPreset.lightPalette
    return if (isDark) {
        darkColorScheme(
            primary = dark.accent,
            onPrimary = dark.onAccent,
            primaryContainer = dark.accentContainer,
            onPrimaryContainer = dark.onAccentContainer,
            inversePrimary = light.accent,
            secondary = dark.textSecondary,
            onSecondary = dark.background,
            secondaryContainer = dark.input,
            onSecondaryContainer = dark.text,
            tertiary = dark.current,
            onTertiary = GlassBlack,
            tertiaryContainer = dark.search,
            onTertiaryContainer = dark.onSearch,
            background = dark.background,
            onBackground = dark.text,
            surface = dark.surface,
            onSurface = dark.text,
            surfaceVariant = dark.control,
            onSurfaceVariant = dark.muted,
            surfaceTint = Color.Transparent,
            inverseSurface = dark.text,
            inverseOnSurface = dark.surface,
            error = dark.error,
            onError = dark.onError,
            errorContainer = dark.errorContainer,
            onErrorContainer = dark.onErrorContainer,
            outline = dark.input,
            outlineVariant = dark.border,
            scrim = dark.scrim,
            surfaceBright = dark.input,
            surfaceDim = dark.background,
            surfaceContainerLowest = dark.surface,
            surfaceContainerLow = dark.surfaceElevated,
            surfaceContainer = dark.surfaceElevated,
            surfaceContainerHigh = dark.surfaceElevated,
            surfaceContainerHighest = dark.control,
            primaryFixed = light.accentContainer,
            primaryFixedDim = lightPalette.primaryFixedDim,
            onPrimaryFixed = lightPalette.onPrimaryFixed,
            onPrimaryFixedVariant = light.accent,
            secondaryFixed = light.controls,
            secondaryFixedDim = light.border,
            onSecondaryFixed = light.text,
            onSecondaryFixedVariant = light.textSecondary,
            tertiaryFixed = light.search,
            tertiaryFixedDim = light.current,
            onTertiaryFixed = light.text,
            onTertiaryFixedVariant = Color(0xFF704A00),
        )
    } else {
        lightColorScheme(
            primary = light.accent,
            onPrimary = light.onAccent,
            primaryContainer = light.accentContainer,
            onPrimaryContainer = light.onAccentContainer,
            inversePrimary = dark.accent,
            secondary = light.textSecondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = light.controls,
            onSecondaryContainer = light.text,
            tertiary = Color(0xFF9A6300),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = light.search,
            onTertiaryContainer = light.onSearch,
            background = light.background,
            onBackground = light.text,
            surface = light.surface,
            onSurface = light.text,
            surfaceVariant = light.control,
            onSurfaceVariant = light.muted,
            surfaceTint = Color.Transparent,
            inverseSurface = light.text,
            inverseOnSurface = light.background,
            error = light.error,
            onError = light.onError,
            errorContainer = light.errorContainer,
            onErrorContainer = light.onErrorContainer,
            outline = light.input,
            outlineVariant = light.border,
            scrim = light.scrim,
            surfaceBright = light.surface,
            surfaceDim = light.controls,
            surfaceContainerLowest = light.surface,
            surfaceContainerLow = light.surfaceElevated,
            surfaceContainer = light.surfaceElevated,
            surfaceContainerHigh = light.surfaceElevated,
            surfaceContainerHighest = light.control,
            primaryFixed = light.accentContainer,
            primaryFixedDim = lightPalette.primaryFixedDim,
            onPrimaryFixed = lightPalette.onPrimaryFixed,
            onPrimaryFixedVariant = light.accent,
            secondaryFixed = light.controls,
            secondaryFixedDim = light.border,
            onSecondaryFixed = light.text,
            onSecondaryFixedVariant = light.textSecondary,
            tertiaryFixed = light.search,
            tertiaryFixedDim = light.current,
            onTertiaryFixed = light.text,
            onTertiaryFixedVariant = Color(0xFF704A00),
        )
    }
}

private val LightSemanticPalettes: List<MsritianColors> =
    AccentColor.entries.map { buildSemanticColors(dark = false, accentPreset = it) }

private val DarkSemanticPalettes: List<MsritianColors> =
    AccentColor.entries.map { buildSemanticColors(dark = true, accentPreset = it) }

private val LightMaterialColorSchemes: List<ColorScheme> =
    AccentColor.entries.mapIndexed { index, preset ->
        buildMaterialColorScheme(LightSemanticPalettes[index], DarkSemanticPalettes[index], isDark = false, accentPreset = preset)
    }

private val DarkMaterialColorSchemes: List<ColorScheme> =
    AccentColor.entries.mapIndexed { index, preset ->
        buildMaterialColorScheme(LightSemanticPalettes[index], DarkSemanticPalettes[index], isDark = true, accentPreset = preset)
    }

private val LightSemanticColors: MsritianColors = LightSemanticPalettes[AccentColor.DEFAULT.ordinal]

private val InterFontWeights: List<Pair<FontWeight, Int>> = listOf(
    FontWeight.Normal to 400,
    FontWeight.Medium to 500,
    FontWeight.SemiBold to 600,
    FontWeight.Bold to 700,
)

private fun interOpticalFamily(opticalSizeSp: Int): FontFamily {
    val clampedOpsz = opticalSizeSp.coerceIn(14, 32).sp
    return FontFamily(
        InterFontWeights.map { (composeWeight, axisWeight) ->
            Font(
                resId = R.font.inter,
                weight = composeWeight,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(axisWeight),
                    FontVariation.opticalSizing(clampedOpsz),
                ),
            )
        },
    )
}

private val Inter14 = interOpticalFamily(14)
private val Inter15 = interOpticalFamily(15)
private val Inter17 = interOpticalFamily(17)
private val Inter22 = interOpticalFamily(22)
private val Inter28 = interOpticalFamily(28)
private val Inter32 = interOpticalFamily(32)

private fun interStyle(
    family: FontFamily,
    sizeSp: Int,
    lineHeightSp: Int,
    trackingSp: Double,
    weight: FontWeight,
    features: String = "cv05",
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = sizeSp.sp,
    lineHeight = lineHeightSp.sp,
    letterSpacing = trackingSp.sp,
    fontFeatureSettings = features,
)

private val AppTypography = Typography(
    displayLarge = interStyle(Inter32, 40, 46, -0.65, FontWeight.Bold),
    displayMedium = interStyle(Inter32, 36, 42, -0.55, FontWeight.Bold),
    displaySmall = interStyle(Inter32, 32, 38, -0.45, FontWeight.Bold),
    headlineLarge = interStyle(Inter32, 34, 41, -0.40, FontWeight.Bold),
    headlineMedium = interStyle(Inter28, 28, 34, -0.30, FontWeight.Bold),
    headlineSmall = interStyle(Inter22, 22, 28, -0.26, FontWeight.Bold),
    titleLarge = interStyle(Inter22, 22, 28, -0.22, FontWeight.SemiBold),
    titleMedium = interStyle(Inter17, 17, 22, -0.18, FontWeight.SemiBold),
    titleSmall = interStyle(Inter15, 15, 20, -0.12, FontWeight.SemiBold),
    bodyLarge = interStyle(Inter17, 17, 24, -0.16, FontWeight.Normal),
    bodyMedium = interStyle(Inter15, 15, 21, -0.10, FontWeight.Normal),
    bodySmall = interStyle(Inter14, 13, 18, -0.04, FontWeight.Normal),
    labelLarge = interStyle(Inter15, 15, 20, -0.10, FontWeight.SemiBold),
    labelMedium = interStyle(Inter14, 13, 17, -0.02, FontWeight.Medium),
    labelSmall = interStyle(Inter14, 11, 14, 0.04, FontWeight.Medium),
)

private val SemanticTypography = MsritianTypography(
    largeTitle = AppTypography.headlineLarge,
    title1 = AppTypography.headlineMedium,
    title = AppTypography.headlineSmall,
    title2 = AppTypography.titleLarge,
    headline = AppTypography.titleMedium,
    subheadline = AppTypography.titleSmall,
    body = AppTypography.bodyLarge,
    bodySecondary = AppTypography.bodyMedium,
    caption = AppTypography.bodySmall,
    captionMedium = AppTypography.labelMedium,
    action = AppTypography.labelLarge,
    micro = AppTypography.labelSmall,
    numericHero = AppTypography.headlineLarge.copy(fontFeatureSettings = "tnum, cv05"),
    numericTitle = AppTypography.titleLarge.copy(fontFeatureSettings = "tnum, cv05"),
    numericBody = AppTypography.titleMedium.copy(fontFeatureSettings = "tnum, cv05"),
    code = interStyle(Inter14, 13, 18, 0.0, FontWeight.Medium, features = "tnum, cv05"),
    terminal = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
)

private val SemanticShapes = MsritianShapes()

private val AppMaterialShapes = Shapes(
    extraSmall = SemanticShapes.badge,
    small = SemanticShapes.small,
    medium = SemanticShapes.input,
    large = SemanticShapes.card,
    extraLarge = SemanticShapes.sheet,
)

internal val LocalAccent = staticCompositionLocalOf { AccentColor.DEFAULT }
val LocalMsritianColors = staticCompositionLocalOf { LightSemanticColors }
val LocalMsritianTypography = staticCompositionLocalOf { SemanticTypography }
val LocalMsritianShapes = staticCompositionLocalOf { SemanticShapes }

/** Access point for semantic colors, SF Pro-inspired Inter typography, and restrained shapes. */
object MsritianTheme {
    val colors: MsritianColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMsritianColors.current

    val typography: MsritianTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalMsritianTypography.current

    val shapes: MsritianShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalMsritianShapes.current
}

/** Returns a copy of this [TextStyle] with tabular lining figures enabled for aligned numbers. */
fun TextStyle.tabularFigures(): TextStyle = copy(fontFeatureSettings = "tnum, cv05")

@Composable
fun DashboardTheme(
    dark: Boolean,
    accent: AccentColor = AccentColor.DEFAULT,
    content: @Composable () -> Unit,
) {
    val semanticColors = if (dark) msritianDarkColors(accent) else msritianLightColors(accent)
    val materialColors = msritianMaterialColorScheme(dark, accent)
    CompositionLocalProvider(
        androidx.compose.material3.LocalTonalElevationEnabled provides false,
        LocalAccent provides accent,
        LocalMsritianColors provides semanticColors,
        LocalMsritianTypography provides SemanticTypography,
        LocalMsritianShapes provides SemanticShapes,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = AppTypography,
            shapes = AppMaterialShapes,
            content = content,
        )
    }
}
