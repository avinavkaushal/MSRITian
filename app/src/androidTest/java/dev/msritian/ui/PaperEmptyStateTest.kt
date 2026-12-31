package dev.msritian.ui

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
        val results = ArchiveResults(papers, mapOf(5 to papers), emptySet())
        var scope by mutableStateOf(PaperScope.BRANCH)
        var period by mutableStateOf(PaperPeriod.FIRST)
        var opened = false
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
                                PaperHeader("EIE, Year 3, Sem 5", {}, {}, true, false)
                                CompositionLocalProvider(LocalResourceQuery provides query) {
                                    PaperList(results, ResourceContext(null, 5), padding.calculateBottomPadding(),
                                        PaperScope.entries, scope, { scope = it }, period, { period = it },
                                        false, false, emptySet(), null, null, null, {}, {}, { false },
                                        { _, _ -> }, { false }, null, {}, { opened = true })
                                }
                            }
                        }
                    }
                }
            }
            awaitNode("No matching papers")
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
            click("Library website ↗")
            runner.waitForIdleSync()
            check(opened)
            click("Clear filters")
            awaitNode("All semesters")
            awaitNode("No matching papers")
            check(period == PaperPeriod.YEAR)
            check(find("Clear filters") == null)
            runner.runOnMainSync {
                query = ""
                activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime())
            }
            awaitNode("Signals 0")
            SystemClock.sleep(500)
            check(find(paper.examLabel) == null)
            click("Signals 0")
            awaitNode(paper.examLabel)
            click("Signals 0")
            runner.waitForIdleSync()
            check(find(paper.examLabel) == null)
            val before = bounds("Exam type")
            var list = awaitNode("Signals 0")
            while (!list.isScrollable) list = requireNotNull(list.parent)
            check(list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
            SystemClock.sleep(600)
            check(find("Signals 0") == null)
            check(bounds("Exam type") == before)
            check(bounds("All semesters").top == before.top && bounds("Year").top == before.top)
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
