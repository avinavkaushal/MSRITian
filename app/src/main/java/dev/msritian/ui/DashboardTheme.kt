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
    val search: Color,
    val current: Color,
    val error: Color,
    val warning: Color,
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
    val cardStroke get() = if (isDark) androidx.compose.foundation.BorderStroke(1.dp, cardBorder) else null
}

internal val GlassWhite = Color.White
internal val GlassBlack = Color.Black

internal fun MsritianColors.forOverlay(): MsritianColors =
    if (isDark) copy(surface = selectedTab, control = selectedTab, inOverlay = true)
    else copy(inOverlay = true)

@Composable
internal fun ElevatedTheme(content: @Composable () -> Unit) {
    val nested = MsritianTheme.colors.forOverlay()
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
    val segmentedTrack: CornerBasedShape = RoundedCornerShape(18.dp),
    val segmentedThumb: CornerBasedShape = RoundedCornerShape(14.dp),
    val sheet: CornerBasedShape = RoundedCornerShape(24.dp),
)

/** Returns the semantic light color palette. */
fun msritianLightColors(): MsritianColors = LightSemanticColors

/** Returns the semantic dark color palette. */
fun msritianDarkColors(): MsritianColors = DarkSemanticColors

/** Returns the complete Material 3 [ColorScheme] for [dark]. */
fun msritianMaterialColorScheme(dark: Boolean): ColorScheme =
    if (dark) DarkMaterialColorScheme else LightMaterialColorScheme

private val LightSemanticColors = MsritianColors(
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
    accent = Color(0xFF1B4ED8),
    action = Color(0xFF1B4ED8),
    search = Color(0xFFFFDE8B),
    current = Color(0xFFEEA52B),
    error = Color(0xFFFB2C36),
    warning = Color(0xFFFE9A00),
    onAccent = Color(0xFFFFFFFF),
    onAction = Color(0xFFFFFFFF),
    accentContainer = Color(0xFFEAF0FD),
    onAccentContainer = Color(0xFF12369E),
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
    focusRing = Color(0xFF1B4ED8),
    scrim = Color(0x52000000),
)

private val DarkSemanticColors = MsritianColors(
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
    accent = Color(0xFF346BF1),
    action = Color(0xFF346BF1),
    search = Color(0xFF8C6C1F),
    current = Color(0xFFEEA52B),
    error = Color(0xFFFB414A),
    warning = Color(0xFFFE9A00),
    onAccent = Color(0xFFFFFFFF),
    onAction = Color(0xFFFFFFFF),
    accentContainer = Color(0xFF11224D),
    onAccentContainer = Color(0xFFD8E4FF),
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
    focusRing = Color(0xFF346BF1),
    scrim = Color(0x80000000),
)

private val LightMaterialColorScheme: ColorScheme = lightColorScheme(
    primary = LightSemanticColors.accent,
    onPrimary = LightSemanticColors.onAccent,
    primaryContainer = LightSemanticColors.accentContainer,
    onPrimaryContainer = LightSemanticColors.onAccentContainer,
    inversePrimary = DarkSemanticColors.accent,
    secondary = LightSemanticColors.textSecondary,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = LightSemanticColors.controls,
    onSecondaryContainer = LightSemanticColors.text,
    tertiary = Color(0xFF9A6300),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = LightSemanticColors.search,
    onTertiaryContainer = LightSemanticColors.onSearch,
    background = LightSemanticColors.background,
    onBackground = LightSemanticColors.text,
    surface = LightSemanticColors.surface,
    onSurface = LightSemanticColors.text,
    surfaceVariant = LightSemanticColors.control,
    onSurfaceVariant = LightSemanticColors.muted,
    surfaceTint = Color.Transparent,
    inverseSurface = LightSemanticColors.text,
    inverseOnSurface = LightSemanticColors.background,
    error = LightSemanticColors.error,
    onError = LightSemanticColors.onError,
    errorContainer = LightSemanticColors.errorContainer,
    onErrorContainer = LightSemanticColors.onErrorContainer,
    outline = LightSemanticColors.input,
    outlineVariant = LightSemanticColors.border,
    scrim = LightSemanticColors.scrim,
    surfaceBright = LightSemanticColors.surface,
    surfaceDim = LightSemanticColors.controls,
    surfaceContainerLowest = LightSemanticColors.surface,
    surfaceContainerLow = LightSemanticColors.surfaceElevated,
    surfaceContainer = LightSemanticColors.surfaceElevated,
    surfaceContainerHigh = LightSemanticColors.surfaceElevated,
    surfaceContainerHighest = LightSemanticColors.control,
    primaryFixed = LightSemanticColors.accentContainer,
    primaryFixedDim = Color(0xFFCBD9FB),
    onPrimaryFixed = Color(0xFF0D256E),
    onPrimaryFixedVariant = LightSemanticColors.accent,
    secondaryFixed = LightSemanticColors.controls,
    secondaryFixedDim = LightSemanticColors.border,
    onSecondaryFixed = LightSemanticColors.text,
    onSecondaryFixedVariant = LightSemanticColors.textSecondary,
    tertiaryFixed = LightSemanticColors.search,
    tertiaryFixedDim = LightSemanticColors.current,
    onTertiaryFixed = LightSemanticColors.text,
    onTertiaryFixedVariant = Color(0xFF704A00),
)

private val DarkMaterialColorScheme: ColorScheme = darkColorScheme(
    primary = DarkSemanticColors.accent,
    onPrimary = DarkSemanticColors.onAccent,
    primaryContainer = DarkSemanticColors.accentContainer,
    onPrimaryContainer = DarkSemanticColors.onAccentContainer,
    inversePrimary = LightSemanticColors.accent,
    secondary = DarkSemanticColors.textSecondary,
    onSecondary = DarkSemanticColors.background,
    secondaryContainer = DarkSemanticColors.input,
    onSecondaryContainer = DarkSemanticColors.text,
    tertiary = DarkSemanticColors.current,
    onTertiary = GlassBlack,
    tertiaryContainer = DarkSemanticColors.search,
    onTertiaryContainer = DarkSemanticColors.onSearch,
    background = DarkSemanticColors.background,
    onBackground = DarkSemanticColors.text,
    surface = DarkSemanticColors.surface,
    onSurface = DarkSemanticColors.text,
    surfaceVariant = DarkSemanticColors.control,
    onSurfaceVariant = DarkSemanticColors.muted,
    surfaceTint = Color.Transparent,
    inverseSurface = DarkSemanticColors.text,
    inverseOnSurface = DarkSemanticColors.surface,
    error = DarkSemanticColors.error,
    onError = DarkSemanticColors.onError,
    errorContainer = DarkSemanticColors.errorContainer,
    onErrorContainer = DarkSemanticColors.onErrorContainer,
    outline = DarkSemanticColors.input,
    outlineVariant = DarkSemanticColors.border,
    scrim = DarkSemanticColors.scrim,
    surfaceBright = DarkSemanticColors.input,
    surfaceDim = DarkSemanticColors.background,
    surfaceContainerLowest = DarkSemanticColors.surface,
    surfaceContainerLow = DarkSemanticColors.surfaceElevated,
    surfaceContainer = DarkSemanticColors.surfaceElevated,
    surfaceContainerHigh = DarkSemanticColors.surfaceElevated,
    surfaceContainerHighest = DarkSemanticColors.control,
    primaryFixed = LightSemanticColors.accentContainer,
    primaryFixedDim = Color(0xFFCBD9FB),
    onPrimaryFixed = Color(0xFF0D256E),
    onPrimaryFixedVariant = LightSemanticColors.accent,
    secondaryFixed = LightSemanticColors.controls,
    secondaryFixedDim = LightSemanticColors.border,
    onSecondaryFixed = LightSemanticColors.text,
    onSecondaryFixedVariant = LightSemanticColors.textSecondary,
    tertiaryFixed = LightSemanticColors.search,
    tertiaryFixedDim = LightSemanticColors.current,
    onTertiaryFixed = LightSemanticColors.text,
    onTertiaryFixedVariant = Color(0xFF704A00),
)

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
fun DashboardTheme(dark: Boolean, content: @Composable () -> Unit) {
    val semanticColors = if (dark) DarkSemanticColors else LightSemanticColors
    val materialColors = if (dark) DarkMaterialColorScheme else LightMaterialColorScheme
    CompositionLocalProvider(
        androidx.compose.material3.LocalTonalElevationEnabled provides false,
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
