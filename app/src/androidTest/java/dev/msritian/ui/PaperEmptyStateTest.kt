package dev.msritian.ui

import android.content.Intent
import android.graphics.Rect
import android.graphics.Region
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.resources.*
import org.junit.Test

class PaperEmptyStateTest {
    @Test fun loadingRowPreservesBothLinesAndMirrorsSearchChildren() {
        for (direction in LayoutDirection.entries) {
            for (expanded in listOf(false, true)) {
                val height = if (expanded) 210 else 66
                val outline = PaperSkeletonShape(.68f, expanded)
                    .createOutline(Size(320f, height.toFloat()), direction, Density(1f)) as Outline.Generic
                val mask = Region().apply {
                    setPath(outline.path.asAndroidPath(), Region(0, 0, 320, height))
                }
                fun filled(x: Int, y: Int) =
                    mask.contains(if (direction == LayoutDirection.Ltr) x else 319 - x, y)
                check(filled(24, 22) && filled(24, 44) && filled(297, 32))
                check(!filled(24, 35) && !filled(250, 22))
                for (center in listOf(90, 138, 186)) {
                    check(filled(42, center) == expanded && filled(293, center) == expanded)
                    check(!filled(40, center - 14))
                }
            }
        }
    }

    @Test fun headerAccentContrastAcrossThemes() {
        fun contrast(ink: Color, surface: Color): Float {
            val a = ink.luminance() + .05f
            val b = surface.luminance() + .05f
            return maxOf(a, b) / minOf(a, b)
        }
        for (accent in AccentColor.entries) {
            for (colors in listOf(msritianLightColors(accent), msritianDarkColors(accent))) {
                val fill = colors.accent.copy(alpha = .22f).compositeOver(colors.background)
                check(contrast(paperChipInk(colors), fill) >= 4.5f) { accent.name }
                check(contrast(colors.accentText, colors.background) >= 4.5f) { accent.name }
                check(contrast(paperSecondaryInk(colors), colors.background) >= 4.5f)
                check(contrast(paperSecondaryInk(colors, colors.track), colors.track) >= 4.5f)
                check(contrast(colors.textPrimary, colors.selectedTab) >= 4.5f)
            }
        }
    }

    @Test fun bothScopesKeepEmptySearchAboveKeyboardAndClearOnlyFilters() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        val paper = ArchivePaper("synthetic-id", "Signals", "ZZ21", listOf(2), "May 2026", "SEE", "sample.pdf")
        val papers = List(24) { paper.copy(id = "synthetic-$it", subject = "Signals $it", semesters = listOf(5)) }
        val scroll = androidx.compose.foundation.lazy.LazyListState()
        val results = ArchiveResults(papers, mapOf(5 to papers), emptySet())
        var scope by mutableStateOf(PaperScope.BRANCH)
        var period by mutableStateOf(PaperPeriod.FIRST)
        var opened = false
        var offline by mutableStateOf(true)
        var retries = 0
        var warning by mutableStateOf<String?>(null)
        var query by mutableStateOf("unmatched")
        fun find(label: String): AccessibilityNodeInfo? {
            if (android.os.Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(runner.uiAutomation.rootInActiveWindow ?: return null)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if (node.text?.toString() == label && node.isVisibleToUser) return node
                repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            }
            return null
        }
        fun awaitNode(label: String): AccessibilityNodeInfo {
            repeat(100) {
                find(label)?.let { return it }
                SystemClock.sleep(100)
            }
            error("Missing $label")
        }
        fun bounds(label: String) = Rect().also { awaitNode(label).getBoundsInScreen(it) }
        fun click(label: String) {
            var node = awaitNode(label)
            while (!node.isClickable) node = requireNotNull(node.parent)
            check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = true, accent = AccentColor.PURPLE) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        Scaffold(bottomBar = {
                            DockFrame(Modifier.imePadding()) {
                                BasicTextField(query, {}, Modifier.fillMaxWidth().height(56.dp).focusRequester(focus))
                            }
                        }) { padding ->
                            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                                PaperHeader("EIE · Sem 5", {}, {}, true, false)
                                CompositionLocalProvider(LocalResourceQuery provides query) {
                                    PaperList(if (offline) null else results, ResourceContext(null, 5), padding.calculateBottomPadding(),
                                        PaperScope.entries, scope, { scope = it }, period, { period = it },
                                        false, false, emptySet(), null, warning, { retries++; offline = false }, {}, {}, { false },
                                        { _, _ -> }, { false }, null, {}, { opened = true }, scroll = scroll,
                                        connectionFailure = offline || warning != null)
                                }
                            }
                        }
                    }
                }
            }
            awaitNode("Can’t reach the library")
            awaitNode("Check your internet connection. The library website may also be temporarily down.")
            check(find("No matching papers") == null)
            check(bounds("Retry").bottom <= bounds(query).top)
            click("Retry")
            awaitNode("No matching papers")
            check(retries == 1 && find("Can’t reach the library") == null)
            SystemClock.sleep(1200)
            runner.runOnMainSync {
                check(activity.window.decorView.rootWindowInsets.isVisible(android.view.WindowInsets.Type.ime()))
            }
            for (tab in PaperScope.entries) {
                runner.runOnMainSync { scope = tab }
                runner.waitForIdleSync()
                check(bounds("No matching papers").top > bounds("Exam type").bottom)
                awaitNode("Try a different search or change the filters.")
                val searchTop = bounds(query).top
                check(bounds("Library website ↗").bottom <= searchTop)
                check(bounds("Clear filters").bottom <= searchTop)
            }
            runner.runOnMainSync { warning = "Some listings couldn’t refresh. Showing available papers." }
            runner.waitForIdleSync()
            awaitNode("No matching papers")
            check(bounds("Clear filters").bottom <= bounds(query).top)
            click("Library website ↗")
            runner.waitForIdleSync()
            check(opened)
            click("Clear filters")
            awaitNode("All semesters")
            awaitNode("No matching papers")
            check(period == PaperPeriod.YEAR)
            check(find("Clear filters") == null)
            runner.runOnMainSync {
                warning = null
                query = ""
                activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime())
            }
            awaitNode("Signals 0")
            SystemClock.sleep(500)
            check(find(paper.examLabel) == null)
            click("Signals 0")
            awaitNode(paper.examLabel)
            click("Signals 0")
            // Compose can finish the click before accessibility publishes the collapsed tree.
            runner.uiAutomation.waitForIdle(250, 5000)
            awaitNode("Signals 0")
            check(find(paper.examLabel) == null) { "Collapsed subject still exposes its paper" }
            val before = bounds("Exam type")
            var list = awaitNode("Signals 0")
            while (!list.isScrollable) list = requireNotNull(list.parent)
            check(list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
            SystemClock.sleep(600)
            check(find("Signals 0") == null)
            // Filters scroll away with results and return together.
            check(find("Exam type") == null && find("All semesters") == null && find("Year") == null)
            check(list.refresh() && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD))
            awaitNode("Exam type")
            runner.uiAutomation.waitForIdle(350, 5000)
            // Page-sized accessibility scrolls can finish a few pixels short of the top.
            // Verify the first backward action revealed the filters, then reach the boundary.
            if (scroll.canScrollBackward) {
                check(list.refresh() && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD))
                runner.uiAutomation.waitForIdle(400, 5000)
            }
            // Accessibility can be idle while the Compose scroll is still settling.
            val deadline = SystemClock.uptimeMillis() + 5000
            while ((scroll.isScrollInProgress || scroll.canScrollBackward) &&
                SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(32)
            }
            check(!scroll.isScrollInProgress && !scroll.canScrollBackward) {
                "List stopped at ${scroll.firstVisibleItemIndex} + ${scroll.firstVisibleItemScrollOffset}px"
            }
            val restored = bounds("Exam type")
            check(restored == before) { "Filter moved from $before to $restored" }
            check(bounds("All semesters").top == before.top && bounds("Year").top == before.top)
            var sawSkeleton = false
            val observer = android.view.ViewTreeObserver.OnPreDrawListener {
                if (scroll.layoutInfo.visibleItemsInfo.any { it.key == "paper_loading" }) sawSkeleton = true
                true
            }
            val decor = activity.window.decorView
            runner.runOnMainSync { decor.viewTreeObserver.addOnPreDrawListener(observer) }
            try {
                for (term in listOf("sig", "signals 2", "unmatched", "signals 0", "")) {
                    runner.runOnMainSync { query = term }
                    when (term) {
                        "unmatched" -> awaitNode("No matching papers")
                        "signals 2" -> awaitNode("Signals 2")
                        else -> awaitNode("Signals 0")
                    }
                    runner.uiAutomation.waitForIdle(150, 3000)
                }
                check(!sawSkeleton) { "Local filtering flashed the archive skeleton" }
            } finally {
                runner.runOnMainSync { decor.viewTreeObserver.removeOnPreDrawListener(observer) }
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
