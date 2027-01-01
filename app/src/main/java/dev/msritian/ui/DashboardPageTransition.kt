package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Progress is the fraction of the page that has moved off screen.
// The scope belongs to the destination, not the cancellable gesture collector.
@Stable
internal class PageMotion(
    private val scope: CoroutineScope,
    val open: Boolean,
    private val commit: () -> Unit,
    private val intercept: () -> (() -> Unit)?,
    private val animationsEnabled: () -> Boolean = ValueAnimator::areAnimatorsEnabled,
) {
    var progress by mutableFloatStateOf(if (open && animationsEnabled()) 1f else 0f)
        private set
    val parentVisible by derivedStateOf { !open || progress > 0f }
    private var animation: Job? = null
    var closing = false
        private set
    private var gesture = 0

    fun enter() {
        if (progress > 0f && !closing && gesture == 0) settle(0f)
    }

    private fun settle(target: Float, cancelled: Boolean = false) {
        animation?.cancel()
        if (!animationsEnabled() || progress == target) {
            progress = target
            if (target == 1f) commit()
            return
        }
        animation = scope.launch {
            animate(
                initialValue = progress,
                targetValue = target,
                animationSpec = if (cancelled) spring(dampingRatio = .8f, stiffness = 420f)
                    else tween(if (target == 1f) 270 else 330, easing = CubicBezierEasing(.22f, .78f, .22f, 1f)),
            ) { value, _ -> progress = value.coerceIn(0f, 1f) }
            progress = target
            if (target == 1f) commit()
        }
    }

    fun back() {
        if (!open || closing) return
        gesture++
        val consume = intercept()
        if (consume != null) {
            settle(0f, cancelled = true)
            consume()
            return
        }
        closing = true
        settle(1f)
    }

    inner class Gesture {
        private val id = ++gesture
        private val preview = !closing && intercept() == null && animationsEnabled()
        private var started = false
        private var start = 0f

        fun update(event: BackEventCompat) {
            if (id != gesture || !preview || closing) return
            if (!started) {
                animation?.cancel()
                started = true
                start = progress
            }
            progress = start + (1f - start) * event.progress.coerceIn(0f, 1f)
        }

        fun finish() {
            if (id == gesture) back()
        }

        fun cancel() {
            if (started && id == gesture && !closing) settle(0f, cancelled = true)
        }
    }
}

@Composable
internal fun rememberPageMotion(
    destination: Any?,
    enabled: Boolean = true,
    awaitInitialLayout: Boolean = false,
    intercept: (() -> Unit)? = null,
    onCommit: () -> Unit,
): PageMotion = key(destination) {
    val scope = rememberCoroutineScope()
    val currentCommit by rememberUpdatedState(onCommit)
    val currentIntercept by rememberUpdatedState(intercept)
    val motion = remember { PageMotion(scope, destination != null, { currentCommit() }, { currentIntercept }) }
    LaunchedEffect(motion) {
        // Avoid charging the first measurement of an academic page to its slide.
        if (awaitInitialLayout && motion.progress > 0f) androidx.compose.runtime.withFrameNanos { }
        motion.enter()
    }
    if (android.os.Build.VERSION.SDK_INT < 34) {
        androidx.activity.compose.BackHandler(enabled = enabled && motion.open) { motion.back() }
    } else PredictiveBackHandler(enabled = enabled && motion.open) { events ->
        val gesture = motion.Gesture()
        try {
            events.collect { gesture.update(it) }
            gesture.finish()
        } catch (cancel: CancellationException) {
            gesture.cancel()
            throw cancel
        }
    }
    motion
}

@Composable
internal fun DashboardPageTransition(
    motion: PageMotion,
    tagPages: Boolean = true,
    prepareDetail: Boolean = false,
    parentOverlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (detail: Boolean) -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    val parentVisible = motion.parentVisible
    Box(Modifier.fillMaxSize().clipToBounds()) {
        // Keep both compositions stable, including text fields, IME focus and scroll states.
        // Suppress the covered page's accessibility tree and pointer targets.
        Box(Modifier.fillMaxSize()
            .drawWithContent { if (parentVisible) drawContent() }
            .graphicsLayer {
                translationX = if (motion.open) -size.width * .16f * (1f - motion.progress) else 0f
            }
            .background(background)
            .then(if (tagPages) Modifier.testTag("dashboard_parent") else Modifier)
            .then(if (motion.open) Modifier.clearAndSetSemantics {} else Modifier)) {
            content(false)
            parentOverlay()
        }
        if (motion.open) {
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            })
        }
        if (motion.open || prepareDetail) {
            // Measure the next viewport but never place, draw or expose it before navigation.
            val visibility = if (motion.open) Modifier else Modifier.clearAndSetSemantics { }
                .layout { measurable, constraints ->
                    val page = measurable.measure(constraints)
                    layout(page.width, page.height) { }
                }
            Box(visibility.fillMaxSize().graphicsLayer {
                val p = motion.progress
                translationX = size.width * p
                scaleX = 1f - .1f * p
                scaleY = scaleX
                shape = RoundedCornerShape((32f * p).dp)
                clip = p > 0f
            }.background(background).then(if (tagPages && motion.open) Modifier.testTag("dashboard_detail") else Modifier)) {
                content(true)
            }
        }
    }
}
