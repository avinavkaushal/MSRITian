package dev.msritian.ui

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.msritian.R
import dev.msritian.portal.PillStage
import kotlin.math.PI
import kotlin.math.roundToInt

internal data class HeaderAction(
    val icon: HeaderIcon,
    val label: String,
    val tag: String,
    val enabled: Boolean = true,
    val description: String? = null,
    val positioned: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    val click: () -> Unit,
)

internal data class HeaderPage(
    val title: String, val left: HeaderAction?, val right: HeaderAction?, val selectedCount: Int = 0,
    val subtitle: String? = null,
) {
    val label get() = if (selectedCount > 0) "$selectedCount selected" else title
}

// Destination-owned handlers keep their original picker, download and reader lifetimes.
internal class PageControls {
    var action by mutableStateOf<HeaderAction?>(null)
    var archivePulse by mutableStateOf<(() -> Float)?>(null)
    var archivedAnnouncement by mutableStateOf(false)
    var rightBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)

    @Composable
    fun Publish(icon: HeaderIcon, label: String, enabled: Boolean, click: () -> Unit) {
        val latest by rememberUpdatedState(click)
        DisposableEffect(this, icon, label, enabled) {
            val entry = HeaderAction(icon, label, "header_${icon.name.lowercase()}", enabled,
                positioned = { rightBounds = it }) { latest() }
            action = entry
            onDispose { if (action === entry) action = null }
        }
    }
}

internal val LocalHeaderSyncActive = compositionLocalOf { false }
// The handler changes on every push and pop. Invalidate only readers, not the entire dashboard.
internal val LocalPageControls = compositionLocalOf<PageControls?> { null }

@Composable
internal fun headerHeight(withSubtitle: Boolean = false): Dp {
    val type = MsritianTheme.typography
    return with(LocalDensity.current) {
        val subtitle = if (withSubtitle) type.caption.lineHeight.toDp() else 0.dp
        maxOf(48.dp, type.headline.lineHeight.toDp() + subtitle + 12.dp) + 12.dp
    }
}

// Keep the dock optics. Extra frost suppresses high-contrast labels behind small controls.
private const val HeaderFrost = 1.78f

internal fun headerGlyphAlpha(visibility: Float, swapping: Boolean): Float =
    if (swapping) (2f * visibility - 1f).coerceIn(0f, 1f) else visibility

internal fun greetingOpacity(remaining: Float, range: Float) = (remaining / range).coerceIn(0f, 1f)

internal fun Modifier.greetingFade(scroll: androidx.compose.foundation.ScrollState, bottom: () -> Float) =
    graphicsLayer { alpha = greetingOpacity(bottom() - scroll.value, 36.dp.toPx()) }

internal enum class HeaderIcon {
    BACK, SYNC, REFRESH, CANCEL, ARCHIVE, BELL_ON, BELL_OFF, SETTINGS, THEME, ADD, BOOK, LOADING, DONE
}

internal fun headerFallbackSurface(surface: Color): Color = surface.copy(alpha = 1f)

internal fun headerPillLensAlpha(
    sdkInt: Int,
    syncOpacity: Float,
    scrollProgress: Float,
    motion: Boolean,
): Float {
    val scrollAlpha = if (sdkInt < 33 || !motion) {
        if (scrollProgress > 0f) 1f else 0f
    } else {
        scrollProgress
    }
    return maxOf(syncOpacity, scrollAlpha)
}

@Composable
private fun BoxScope.HeaderLens(backdrop: GraphicsLayer, opacity: () -> Float) {
    val colors = MsritianTheme.colors
    Box(Modifier.matchParentSize().graphicsLayer { alpha = opacity() }
        .glassActionShape().clip(CircleShape)) {
        if (Build.VERSION.SDK_INT < 33) {
            Box(Modifier.matchParentSize().background(headerFallbackSurface(colors.surface)))
        } else NavigationGlass(backdrop, colors.isDark, frost = HeaderFrost)
    }
}

@Composable
private fun HeaderButton(
    parent: HeaderAction?, child: HeaderAction?, detail: Boolean, fraction: () -> Float,
    backdrop: GraphicsLayer, motion: Boolean, width: Dp = 48.dp,
    overrideAction: HeaderAction? = null, syncOpacity: () -> Float = { 0f },
) {
    val current = overrideAction ?: if (detail) child else parent
    val preview = when (current?.icon) {
        HeaderIcon.ARCHIVE -> Modifier.tourAnchor(QuickTourStep.ARCHIVE)
        HeaderIcon.BELL_ON, HeaderIcon.BELL_OFF -> Modifier.tourAnchor(QuickTourStep.BELL)
        HeaderIcon.SETTINGS -> Modifier.tourEntry(QuickTourStep.SYNC)
        else -> Modifier
    }
    val pulse = if (motion && current?.icon == HeaderIcon.ARCHIVE) LocalPageControls.current?.archivePulse else null
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed && motion) .94f else 1f,
        if (motion) spring(.8f, 380f) else snap(), label = "Header press")
    val target = if (current == null) Modifier else Modifier.testTag(current.tag)
        .onGloballyPositioned { current.positioned?.invoke(it.boundsInRoot()) }
        .clickable(source, indication = null, enabled = current.enabled, role = Role.Button, onClick = current.click)
        .clearAndSetSemantics {
            when (current.icon) {
                HeaderIcon.BACK, HeaderIcon.ARCHIVE, HeaderIcon.SETTINGS, HeaderIcon.THEME,
                HeaderIcon.ADD, HeaderIcon.BOOK -> contentDescription = current.label
                else -> text = AnnotatedString(current.label)
            }
            role = Role.Button
            if (current.icon == HeaderIcon.BELL_ON || current.icon == HeaderIcon.BELL_OFF) {
                role = Role.Switch
                toggleableState = ToggleableState(current.icon == HeaderIcon.BELL_ON)
            }
            if (current.icon == HeaderIcon.ARCHIVE) liveRegion = LiveRegionMode.Polite
            current.description?.let { stateDescription = it }
            if (!current.enabled) disabled()
            onClick {
                if (current.enabled) current.click()
                current.enabled
            }
        }
    val presence = if (parent == null) 0f else 1f
    val visibility = if (motion) animateFloatAsState(presence, tween(155), label = "Header slot")
        else remember(presence) { mutableFloatStateOf(presence) }
    val parentAlpha = { visibility.value * (1f - fraction()) }
    val childAlpha = { if (child == null) 0f else fraction() }
    Box(Modifier.width(width).height(48.dp).then(preview).then(target), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = press.value * (1f + .18f * (pulse?.invoke() ?: 0f))
            scaleY = scaleX
        }, contentAlignment = Alignment.Center) {
            HeaderLens(backdrop) { maxOf(parentAlpha() + childAlpha(), syncOpacity()) }
            if (pulse != null) {
                Box(Modifier.matchParentSize().padding(3.dp).graphicsLayer { alpha = .56f * pulse() }
                    .testTag("header_archive_glow").background(MsritianTheme.colors.accent, CircleShape))
            }
            if (!motion) {
                HeaderGlyph(current?.icon, current?.enabled == true)
            } else {
                // The cancel glyph belongs to the persistent overlay, never to both pages.
                val swap = parent != null && child != null && parent.icon != child.icon
                HeaderTransition(overrideAction ?: parent) {
                    headerGlyphAlpha(1f - fraction(), swap)
                }
                HeaderTransition(if (overrideAction == null) child else null) {
                    headerGlyphAlpha(fraction(), swap)
                }
            }
        }
    }
}

@Composable
private fun HeaderTransition(action: HeaderAction?, opacity: () -> Float) {
    val icon = action?.icon
    AnimatedContent(icon, contentAlignment = Alignment.Center, transitionSpec = {
        (fadeIn(tween(155)) togetherWith fadeOut(tween(130))).using(null)
    }, label = "Header glyph") { glyph ->
        if (glyph == null) return@AnimatedContent
        val enabled = action?.enabled == true
        var lastEnabled by remember(glyph) { mutableStateOf(enabled) }
        if (glyph == icon) SideEffect { lastEnabled = enabled }
        val brightness = animateFloatAsState(
            if (if (glyph == icon) enabled else lastEnabled) 1f else .42f, tween(100), label = "Action brightness")
        val turn = transition.animateFloat({ tween(160) }, label = "Turn") {
            when (it) {
                EnterExitState.PreEnter -> -60f
                EnterExitState.Visible -> 0f
                EnterExitState.PostExit -> 60f
            }
        }
        Box(Modifier.graphicsLayer {
            rotationZ = if (glyph == HeaderIcon.DONE) 0f else turn.value
            alpha = brightness.value * if (glyph == HeaderIcon.CANCEL) 1f else opacity()
        }) { HeaderGlyph(glyph, true) }
    }
}

@Composable
private fun HeaderGlyph(glyph: HeaderIcon?, enabled: Boolean) {
    val accent = MsritianTheme.colors.accentText
    val tint = if (enabled) accent else accent.copy(alpha = .42f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    when (glyph) {
        HeaderIcon.BACK -> BackChevronGlyph(tint, Modifier.size(18.dp).graphicsLayer {
            scaleX = if (rtl) -1f else 1f
        })
        HeaderIcon.SYNC -> SyncGlyph(tint, Modifier.size(24.dp))
        HeaderIcon.REFRESH -> RefreshGlyph(tint, Modifier.size(24.dp))
        HeaderIcon.CANCEL -> Canvas(Modifier.size(22.dp)) {
            for (sign in listOf(-1, 1)) {
                val d = Offset(6.dp.toPx(), sign * 6.dp.toPx())
                drawLine(tint, center - d, center + d, 2.dp.toPx(), StrokeCap.Round)
            }
        }
        HeaderIcon.DONE -> Text("Done", style = MsritianTheme.typography.action, color = tint, maxLines = 1)
        HeaderIcon.THEME -> ThemeGlyph(MsritianTheme.colors.isDark, tint)
        HeaderIcon.LOADING -> RefreshGlyph(tint, Modifier.size(22.dp), spinning = true)
        HeaderIcon.ARCHIVE -> Icon(painterResource(R.drawable.ic_plan_archive), null, Modifier.size(24.dp), tint)
        HeaderIcon.BELL_ON -> Icon(painterResource(R.drawable.ic_reminder_bell_on), null, Modifier.size(24.dp), tint)
        HeaderIcon.BELL_OFF -> Icon(painterResource(R.drawable.ic_reminder_bell_off), null, Modifier.size(24.dp), tint)
        HeaderIcon.SETTINGS -> Icon(painterResource(R.drawable.ic_settings), null, Modifier.size(24.dp), tint)
        HeaderIcon.ADD -> Icon(painterResource(R.drawable.ic_plan_add), null, Modifier.size(26.dp), tint)
        HeaderIcon.BOOK -> Icon(painterResource(R.drawable.ic_pdf_contents), null, Modifier.size(22.dp), tint)
        null -> Unit
    }
}

// Keep the status fade independent of the live page lens and the header layout.
@Composable
private fun StatusScrim(inset: Dp) {
    if (inset <= 0.dp) return
    val background = MsritianTheme.colors.background
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val fade = remember(background, largeText) {
        Brush.verticalGradient(
            0f to background.copy(alpha = .98f),
            .4f to background.copy(alpha = .96f),
            .55f to background.copy(alpha = if (largeText) .92f else .84f),
            .7f to background.copy(alpha = if (largeText) .50f else .36f),
            .9f to background.copy(alpha = .05f),
            1f to background.copy(alpha = 0f),
        )
    }
    Spacer(Modifier.fillMaxWidth().height(inset + 12.dp).background(fade))
}

internal fun academicTitleBlend(progress: Float): Float =
    progress * progress * (3f - 2f * progress)

// Both labels share one lens. Measure and blend directly from the page's reversible
// progress so a cancelled Back gesture never starts a second timed transition.
@Composable
private fun HeaderLabel(title: String, subtitle: String?, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = MsritianTheme.typography.caption,
            color = MsritianTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PageTitle(parentTitle: String, detailTitle: String, subtitle: String?, fraction: () -> Float, style: TextStyle, color: Color, modifier: Modifier) {
    Layout(modifier = modifier, content = {
        Text(parentTitle, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        HeaderLabel(detailTitle, subtitle, style, color)
    }) { children, limits ->
        val parent = children[0].measure(limits)
        val detail = children[1].measure(limits)
        val blend = academicTitleBlend(fraction())
        val width = parent.width + ((detail.width - parent.width) * blend).roundToInt()
        val height = maxOf(parent.height, detail.height)
        layout(width, height) {
            // Keep the baselines one scaled line apart while both titles are visible.
            val scale = 1f - 1.2f * blend * (1f - blend)
            val travel = height * scale
            parent.placeWithLayer((width - parent.width) / 2, (height - parent.height) / 2) {
                scaleX = scale
                scaleY = scale
                translationY = -travel * blend
                alpha = 1f - blend
            }
            detail.placeWithLayer((width - detail.width) / 2, (height - detail.height) / 2) {
                scaleX = scale
                scaleY = scale
                translationY = travel * (1f - blend)
                alpha = blend
            }
        }
    }
}

@Composable
internal fun GlassHeader(
    parent: HeaderPage, child: HeaderPage?, stage: PillStage?, backdrop: GraphicsLayer, inset: Dp,
    fraction: () -> Float, progress: () -> Float, reveal: () -> Float,
    cancel: () -> Unit, toTop: () -> Unit,
) {
    val motion = ValueAnimator.areAnimatorsEnabled()
    val title = child?.label ?: parent.label
    val subtitle = child?.subtitle
    val selecting = (child?.selectedCount ?: 0) > 0
    val status = stage?.let { stringResource(it.label) }
    val colors = MsritianTheme.colors
    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val margin = with(density) { maxOf(safe.getLeft(this, direction), safe.getRight(this, direction)).toDp() + 16.dp }
    val visible by rememberUpdatedState(reveal)
    val showTitle by remember { derivedStateOf { visible() > 0f } }
    val active = status != null || showTitle
    // The idle Home header has no title surface or scroll-to-top action.
    val surfaceTarget = if (stage == null) 0f else 1f
    val syncOpacity = if (motion) animateFloatAsState(surfaceTarget, tween(180), label = "Sync surface")
        else remember(surfaceTarget) { mutableFloatStateOf(surfaceTarget) }
    val cancelAction = if (stage == null) null else HeaderAction(HeaderIcon.CANCEL,
        stringResource(R.string.cancel_floating_sync), "header_cancel_sync",
        stage != PillStage.SAVING && stage != PillStage.UPDATED, click = cancel)
    val sideWidth = if (selecting) {
        val done = androidx.compose.ui.text.rememberTextMeasurer().measure("Done", MsritianTheme.typography.action)
        with(density) { maxOf(48.dp, done.size.width.toDp() + 20.dp) }
    } else 48.dp
    val effects = remember(density) {
        List(9) { i -> if (i == 0 || Build.VERSION.SDK_INT < 31) null
            else BlurEffect(i * density.density * .32f, i * density.density * .32f) }
    }
    Box(Modifier.fillMaxWidth().semantics {
        isTraversalGroup = true
        traversalIndex = -1f
    }) {
        StatusScrim(inset)
        Box(Modifier.fillMaxWidth().padding(top = inset).height(headerHeight(subtitle != null)).padding(horizontal = margin),
            contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart)) {
                HeaderButton(parent.left, child?.left, child != null, fraction, backdrop, motion, sideWidth)
            }
            val pillSource = remember { MutableInteractionSource() }
            val pressed by pillSource.collectIsPressedAsState()
            val pressScale = animateFloatAsState(if (motion && pressed) .97f else 1f,
                if (motion) spring(.8f, 380f) else snap(), label = "Pill press")
            val interaction = if (!active) Modifier else Modifier
                .clickable(pillSource, indication = null, role = Role.Button, onClick = toTop)
                .clearAndSetSemantics {
                    role = Role.Button
                    onClick("Scroll to top") { toTop(); true }
                    heading()
                    text = AnnotatedString(status ?: title)
                    if (status == null && subtitle != null) stateDescription = subtitle
                    if (status != null || selecting) {
                        liveRegion = LiveRegionMode.Polite
                        if (status != null && title.isNotEmpty()) stateDescription = title
                    }
                }
            // Drop the title composition on Home so AnimatedContent has no outgoing tab label.
            if (status != null || title.isNotEmpty()) Box(Modifier.padding(horizontal = sideWidth + 8.dp).graphicsLayer {
                val p = maxOf(syncOpacity.value, progress())
                scaleX = if (motion) (.92f + .08f * p) * pressScale.value else 1f
                scaleY = scaleX
                alpha = maxOf(syncOpacity.value, if (motion) reveal() else if (showTitle) 1f else 0f)
            }.testTag("glass_header_pill").then(interaction), contentAlignment = Alignment.Center) {
                HeaderLens(backdrop) {
                    headerPillLensAlpha(Build.VERSION.SDK_INT, syncOpacity.value, progress(), motion)
                }
                val compact = density.fontScale >= 1.4f
                val headline = MsritianTheme.typography.headline
                val labelStyle = if (compact) MsritianTheme.typography.bodySecondary.copy(
                    fontWeight = headline.fontWeight,
                ) else headline
                Row(Modifier.heightIn(min = 48.dp).padding(vertical = if (subtitle != null && status == null) 5.dp else 0.dp, horizontal = if (compact) 10.dp else 12.dp).clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically) {
                    if (!motion) {
                        if (stage != null) HeaderDots(stage, false)
                        HeaderLabel(status ?: title, if (status == null) subtitle else null, labelStyle, colors.textPrimary)
                        return@Row
                    }
                    AnimatedVisibility(stage != null,
                        enter = expandHorizontally(spring(.8f, 380f), Alignment.Start, clip = false) + fadeIn(),
                        exit = shrinkHorizontally(spring(.8f, 380f), Alignment.Start, clip = false) + fadeOut(tween(90))) {
                        var displayed by remember { mutableStateOf(stage) }
                        if (stage != null) SideEffect { displayed = stage }
                        HeaderDots(stage ?: displayed, true)
                    }
                    AnimatedContent(status ?: if (selecting) title else parent.title, contentAlignment = Alignment.Center, transitionSpec = {
                        (fadeIn(tween(180, 60)) togetherWith fadeOut(tween(150)))
                            .using(SizeTransform(clip = false) { _, _ -> spring(.8f, 380f) })
                    }, label = "Header text") { message ->
                        val blur = transition.animateFloat({ tween(190) }, label = "Label blur") {
                            if (it == EnterExitState.Visible) 0f else 8f
                        }
                        val layer = Modifier.graphicsLayer {
                            renderEffect = effects[blur.value.roundToInt().coerceIn(0, 8)]
                        }
                        if (message == parent.title && child != null) {
                            PageTitle(parent.title, child.title, subtitle, fraction, labelStyle, colors.textPrimary, layer)
                        } else Text(message, layer, style = labelStyle, color = colors.textPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.align(Alignment.CenterEnd)) {
                HeaderButton(parent.right, child?.right, child != null, fraction, backdrop, motion,
                    overrideAction = cancelAction, syncOpacity = { syncOpacity.value })
            }
        }
    }
}

@Composable
private fun HeaderDots(stage: PillStage?, motion: Boolean) {
    val success = stage == PillStage.UPDATED
    val phase = if (motion && !success) rememberInfiniteTransition(label = "Sync").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "Orbit")
    else remember { mutableFloatStateOf(0f) }
    val cluster = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(stage) }
    LaunchedEffect(stage, motion) {
        val changed = previous != stage
        previous = stage
        if (motion && changed && !success && stage != null) {
            cluster.animateTo(1f, tween(150))
            cluster.animateTo(0f, tween(350, easing = LinearOutSlowInEasing))
        } else cluster.snapTo(0f)
    }
    val check = if (motion) animateFloatAsState(if (success) 1f else 0f,
        tween(400, easing = LinearEasing), label = "Check")
    else remember(success) { mutableFloatStateOf(if (success) 1f else 0f) }
    Row {
        SyncDots(phase, cluster.asState(), check, MsritianTheme.colors.textPrimary)
        Spacer(Modifier.width(6.dp))
    }
}
