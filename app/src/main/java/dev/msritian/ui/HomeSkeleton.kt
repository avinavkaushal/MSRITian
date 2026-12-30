package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R

private object HomeSkeletonTokens {
    val DarkBase = msritianDarkColors().control
    val DarkHighlight = Color(0xFF48484A)
    val LightBase = msritianLightColors().control
    val LightHighlight = msritianLightColors().surface
    const val ShimmerDurationMs = 1400
}

internal data class HomeSkeletonPalette(
    val base: Color,
    val highlight: Color,
)

internal fun homeSkeletonPalette(isDark: Boolean): HomeSkeletonPalette =
    if (isDark) {
        HomeSkeletonPalette(HomeSkeletonTokens.DarkBase, HomeSkeletonTokens.DarkHighlight)
    } else {
        HomeSkeletonPalette(HomeSkeletonTokens.LightBase, HomeSkeletonTokens.LightHighlight)
    }

/**
 * Displays a layout-matched Home skeleton shimmer while local account and Room state initialize.
 */
@Composable
internal fun HomeSkeleton() {
    val colors = MsritianTheme.colors
    val shimmerProgress = rememberSkeletonSweep()
    val palette = homeSkeletonPalette(colors.isDark)
    val baseColor = palette.base
    val highlightColor = palette.highlight
    val loadingDescription = stringResource(R.string.home_loading_accessibility)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            HomeSkeletonTabBar(
                baseColor = baseColor,
                highlightColor = highlightColor,
                shimmerProgress = shimmerProgress,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(bottom = insets.calculateBottomPadding())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .clearAndSetSemantics {
                    contentDescription = loadingDescription
                }
                .testTag("home_loading_skeleton"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HomeHeaderSkeleton(baseColor, highlightColor, shimmerProgress)
            OverallAttendanceSkeletonCard(baseColor, highlightColor, shimmerProgress)
            CalendarScheduleSkeletonCard(baseColor, highlightColor, shimmerProgress)
            TimetableSkeletonCard(baseColor, highlightColor, shimmerProgress)
        }
    }
}

@Composable
private fun HomeHeaderSkeleton(
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
) {
    val density = LocalDensity.current
    val subtitleSlotHeight = with(density) { 19.sp.toDp() }
    val subtitleBarHeight = with(density) { 13.sp.toDp() }
    val titleSlotHeight = with(density) { 41.sp.toDp() }
    val titleBarHeight = with(density) { 29.sp.toDp() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier.height(subtitleSlotHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(104.dp)
                        .height(subtitleBarHeight),
                    shape = CircleShape,
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
            }
            Box(
                modifier = Modifier.height(titleSlotHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(156.dp)
                        .height(titleBarHeight),
                    shape = RoundedCornerShape(10.dp),
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
            }
        }
        SkeletonBlock(
            modifier = Modifier.size(MsritianButtonDefaults.MinTouchHeight),
            shape = CircleShape,
            baseColor = baseColor,
            highlightColor = highlightColor,
            progress = shimmerProgress,
        )
    }
}

@Composable
private fun OverallAttendanceSkeletonCard(
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
) {
    val colors = MsritianTheme.colors
    val density = LocalDensity.current
    val labelSlotHeight = with(density) { 17.sp.toDp() }
    val labelBarHeight = with(density) { 11.sp.toDp() }
    val heroSlotHeight = with(density) { 50.sp.toDp() }
    val heroBarHeight = with(density) { 34.sp.toDp() }
    val tickRowHeight = with(density) { 14.sp.toDp() }

    GroupedCard(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.height(labelSlotHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .width(116.dp)
                    .height(labelBarHeight),
                shape = CircleShape,
                baseColor = baseColor,
                highlightColor = highlightColor,
                progress = shimmerProgress,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.height(heroSlotHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(148.dp)
                        .height(heroBarHeight),
                    shape = RoundedCornerShape(10.dp),
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    shape = CircleShape,
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
                Spacer(Modifier.height(tickRowHeight))
            }
        }

        HairlineDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatCellSkeleton(
                labelWidth = 108.dp,
                baseColor = baseColor,
                highlightColor = highlightColor,
                shimmerProgress = shimmerProgress,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(colors.border),
            )
            StatCellSkeleton(
                labelWidth = 90.dp,
                baseColor = baseColor,
                highlightColor = highlightColor,
                shimmerProgress = shimmerProgress,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatCellSkeleton(
    labelWidth: Dp,
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val labelSlotHeight = with(density) { 20.sp.toDp() }
    val labelBarHeight = with(density) { 12.sp.toDp() }
    val valueSlotHeight = with(density) { 32.sp.toDp() }
    val valueBarHeight = with(density) { 22.sp.toDp() }

    Column(
        modifier = modifier
            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.height(labelSlotHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .width(labelWidth)
                    .height(labelBarHeight),
                shape = CircleShape,
                baseColor = baseColor,
                highlightColor = highlightColor,
                progress = shimmerProgress,
            )
        }
        Box(
            modifier = Modifier.height(valueSlotHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .width(34.dp)
                    .height(valueBarHeight),
                shape = RoundedCornerShape(8.dp),
                baseColor = baseColor,
                highlightColor = highlightColor,
                progress = shimmerProgress,
            )
        }
    }
}

@Composable
private fun CalendarScheduleSkeletonCard(
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
) {
    val density = LocalDensity.current
    val headerRowHeight = MsritianButtonDefaults.MinTouchHeight
    val monthBarHeight = with(density) { 18.sp.toDp() }
    val actionBarHeight = with(density) { 14.sp.toDp() }
    val weekdaySlotHeight = with(density) { 17.sp.toDp() }
    val weekdayBarHeight = with(density) { 11.sp.toDp() }

    GroupedCard(
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = headerRowHeight),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(132.dp)
                        .height(monthBarHeight),
                    shape = CircleShape,
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(46.dp)
                            .height(actionBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(64.dp)
                            .height(actionBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(weekdaySlotHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .width(22.dp)
                                .height(weekdayBarHeight),
                            shape = CircleShape,
                            baseColor = baseColor,
                            highlightColor = highlightColor,
                            progress = shimmerProgress,
                        )
                    }
                }
            }

            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                baseColor = baseColor,
                highlightColor = highlightColor,
                progress = shimmerProgress,
            )
        }
    }
}

@Composable
private fun TimetableSkeletonCard(
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
) {
    val density = LocalDensity.current
    val titleBarHeight = with(density) { 18.sp.toDp() }
    val captionBarHeight = with(density) { 11.sp.toDp() }
    val nameBarHeight = with(density) { 14.sp.toDp() }

    GroupedCard(
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = MsritianButtonDefaults.MinTouchHeight),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(92.dp)
                        .height(titleBarHeight),
                    shape = CircleShape,
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .width(120.dp)
                        .height(captionBarHeight),
                    shape = CircleShape,
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                    progress = shimmerProgress,
                )
            }
            Row {
                repeat(2) {
                    Box(
                        modifier = Modifier.size(MsritianButtonDefaults.MinTouchHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier.size(18.dp),
                            shape = CircleShape,
                            baseColor = baseColor,
                            highlightColor = highlightColor,
                            progress = shimmerProgress,
                        )
                    }
                }
            }
        }
        HairlineDivider(Modifier.padding(horizontal = 16.dp))

        repeat(2) { index ->
            if (index > 0) HairlineDivider(Modifier.padding(end = 16.dp), startIndent = 80.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier.width(48.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(40.dp)
                            .height(nameBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(32.dp)
                            .height(captionBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(nameBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(captionBarHeight),
                        shape = CircleShape,
                        baseColor = baseColor,
                        highlightColor = highlightColor,
                        progress = shimmerProgress,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSkeletonTabBar(
    baseColor: Color,
    highlightColor: Color,
    shimmerProgress: () -> Float,
) {
    val colors = MsritianTheme.colors
    val capsule = RoundedCornerShape(30.dp)
    val pillShape = RoundedCornerShape(50)
    val rim = Brush.linearGradient(
        listOf(
            GlassWhite.copy(alpha = if (colors.isDark) 0.42f else 0.98f),
            colors.text.copy(alpha = if (colors.isDark) 0.1f else 0.14f),
            GlassWhite.copy(alpha = if (colors.isDark) 0.24f else 0.88f),
        ),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            shape = capsule,
            color = colors.surface.copy(alpha = 0.88f),
            shadowElevation = 5.dp,
            border = BorderStroke(1.dp, rim),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(5.dp),
            ) {
                repeat(Tab.entries.size) { index ->
                    val activePill = if (index == 0) {
                        Modifier.background(colors.accentContainer.copy(alpha = 0.48f), pillShape)
                    } else {
                        Modifier
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(pillShape)
                            .then(activePill)
                            .heightIn(min = 54.dp)
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier.size(20.dp),
                            shape = RoundedCornerShape(6.dp),
                            baseColor = baseColor,
                            highlightColor = highlightColor,
                            progress = shimmerProgress,
                        )
                        Spacer(Modifier.height(4.dp))
                        SkeletonBlock(
                            modifier = Modifier
                                .width(38.dp)
                                .height(8.dp),
                            shape = CircleShape,
                            baseColor = baseColor,
                            highlightColor = highlightColor,
                            progress = shimmerProgress,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberSkeletonSweep(): () -> Float {
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    return if (animatorsEnabled) {
        val transition = rememberInfiniteTransition(label = "skeletonShimmer")
        val progressState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = HomeSkeletonTokens.ShimmerDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "skeletonProgress",
        )
        remember(progressState) { { progressState.value } }
    } else {
        { -1f }
    }

}

@Composable
internal fun SkeletonBlock(
    modifier: Modifier,
    shape: Shape,
    baseColor: Color,
    highlightColor: Color,
    progress: () -> Float,
) {
    // Project every block onto one diagonal axis so short and long lines sweep together.
    val extent = remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clip(shape)
        .onGloballyPositioned {
            val root = it.findRootCoordinates().size
            val origin = it.positionInRoot()
            extent.value = Offset(root.width + root.height * .16f, origin.x + origin.y * .16f)
        }
        .drawWithCache {
            val (span, offset) = extent.value
            val band = maxOf(96.dp.toPx(), span * .42f)
            val brush = Brush.linearGradient(
                listOf(baseColor, highlightColor, baseColor),
                start = Offset.Zero, end = Offset(band, band * .16f),
            )
            onDrawBehind {
                val p = progress()
                if (p < 0f || span == 0f) drawRect(baseColor)
                else {
                    val x = (span + 1.1f * band) * p - 1.1f * band - offset
                    translate(left = x) { drawRect(brush, topLeft = Offset(-x, 0f), size = size) }
                }
            }
        })
}
