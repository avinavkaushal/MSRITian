package dev.msritian.ui

import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.resources.Department
import dev.msritian.resources.PdfSearchMode
import dev.msritian.resources.ResourceLibrary
import dev.msritian.resources.Syllabus
import dev.msritian.resources.pdfSearchNotice
import dev.msritian.resources.supportsNativePdfSearch
import org.junit.Test
import java.io.File

class PdfReaderSearchAuditTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext

    @Test fun indexedSearchPreservesWrappedAssetsThroughDialogAndDisclosesLegacyMode() {
        val db = "test-pdf-search-audit.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline PDF search audit fixture") }
        val assets = runner.context.assets
        val item = Syllabus(Department.EIE, 2, "synthetic-audit", "")
        val file = File(app.filesDir, "syllabus/${item.key}.pdf")
        val prefs = app.getSharedPreferences("syllabus", 0)
        val library = ResourceLibrary(app)
        var activity: MainActivity? = null
        try {
            check(file.parentFile?.isDirectory == true || file.parentFile?.mkdirs() == true)
            assets.open("syllabus/synthetic-preview.pdf").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val screen = launchActivity()
            activity = screen
            val fixtureContext = object : ContextWrapper(screen) {
                override fun getAssets() = assets
            }
            runner.runOnMainSync {
                screen.setContent {
                    DashboardTheme(dark = false) {
                        CompositionLocalProvider(LocalContext provides fixtureContext) {
                            SyllabusReader(file, item, start = 1) {}
                        }
                    }
                }
            }
            awaitLabel("Page 1 / 3")
            click("Search PDF")
            setEditableText("Synthetic sensors")
            awaitLabel("1/1")
            awaitNode("page 3") { it.contentDescription?.toString() == "Page 3" }
            // ReaderControls ("Page X / Y") is intentionally hidden while the IME is visible during search.
            var imeVisible = false
            runner.runOnMainSync {
                imeVisible = screen.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
            }
            if (imeVisible) {
                runner.uiAutomation.executeShellCommand("input keyevent 4")
                    .use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
            }
            val imeDeadline = SystemClock.elapsedRealtime() + 4000L
            while (SystemClock.elapsedRealtime() < imeDeadline) {
                runner.runOnMainSync {
                    imeVisible = screen.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                }
                if (!imeVisible) break
                SystemClock.sleep(100)
            }
            runner.waitForIdleSync()
            awaitLabel("Page 3 / 3")
            if (supportsNativePdfSearch()) {
                awaitNode("match description") { it.contentDescription?.toString() == "1 of 1 matching pages" }
                assertNoLabel(requireNotNull(pdfSearchNotice(PdfSearchMode.IndexedPagesOnly)))
            } else {
                awaitNode("legacy match description") {
                    it.contentDescription?.toString() == "1 of 1 matching pages, highlights unavailable"
                }
                awaitLabel(requireNotNull(pdfSearchNotice(PdfSearchMode.IndexedPagesOnly)))
            }

            // Scroll up off the single matching page and verify the counter shows "—/1" rather than "1/1".
            val pageNode = bounds(awaitNode("page 3") { it.contentDescription?.toString() == "Page 3" })
            for (attempt in 0 until 3) {
                runner.uiAutomation.executeShellCommand(
                    "input swipe ${pageNode.centerX()} ${pageNode.top + pageNode.height() / 3} " +
                        "${pageNode.centerX()} ${pageNode.top + (pageNode.height() * 4) / 5} 300",
                ).use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
                if (findNodes { it.isVisibleToUser && it.text?.toString() == "—/1" }.isNotEmpty()) break
                SystemClock.sleep(150)
            }
            awaitLabel("—/1")
            click("Close search")
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            prefs.edit().remove(item.key).commit()
            library.forget(item.key)
            file.delete()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun readerChromeGrowsWithLargeFontScaleAndAvoidsOverlap() {
        var activity: MainActivity? = null
        try {
            val screen = launchActivity()
            activity = screen
            val notice = requireNotNull(pdfSearchNotice(PdfSearchMode.IndexedPagesOnly))
            runner.runOnMainSync {
                screen.setContent {
                    val base = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
                        DashboardTheme(dark = false) {
                            val backdrop = rememberGraphicsLayer()
                            Box(Modifier.fillMaxSize()) {
                                Column(
                                    Modifier.fillMaxWidth().padding(top = 48.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ReaderToolbar(
                                        backdrop = backdrop,
                                        title = "Synthetic Syllabus Title",
                                        dimmed = false,
                                        menu = false,
                                        onMenu = {},
                                        close = {},
                                        navigation = {},
                                        fit = {},
                                        jump = {},
                                        dim = {},
                                        info = {},
                                        openWith = {},
                                    )
                                    ReaderSearchCapsule(
                                        backdrop = backdrop,
                                        query = "Synthetic sensors",
                                        update = {},
                                        matchCount = "1/1",
                                        matchDescription = "1 of 1 matching pages, highlights unavailable",
                                        hasMatches = true,
                                        previous = {},
                                        next = {},
                                        dismiss = {},
                                        searchNotice = notice,
                                    )
                                    ReaderControls(
                                        backdrop = backdrop,
                                        page = 1,
                                        count = 3,
                                        bookmarked = false,
                                        favourite = false,
                                        pages = {},
                                        bookmark = {},
                                        toggleFavourite = {},
                                        exports = PdfExportActions({}, {}),
                                        search = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val pagesIcon = awaitNode("Page navigation") { it.contentDescription?.toString() == "Page navigation" }
            val pages = bounds(generateSequence(pagesIcon) { it.parent }.firstOrNull { it.isClickable } ?: pagesIcon)
            val title = bounds(awaitNode("title heading") { it.text?.toString() == "Synthetic Syllabus Title" })
            val actionsIcon = awaitNode("PDF actions") { it.contentDescription?.toString() == "PDF actions" }
            val actions = bounds(generateSequence(actionsIcon) { it.parent }.firstOrNull { it.isClickable } ?: actionsIcon)
            val pageCounter = bounds(awaitLabel("Page 1 / 3"))
            awaitLabel(notice)
            check(pages.right <= title.left) { "Pages pill ($pages) overlapped title ($title)" }
            check(title.right <= actions.left) { "Title ($title) overlapped actions ($actions)" }
            val minPillPx = (48f * app.resources.displayMetrics.density).toInt()
            check(pageCounter.height() > 0 && title.height() > 0) { "Expected measured chrome text bounds" }
            check(pageCounter.bottom <= app.resources.displayMetrics.heightPixels) {
                "Page counter clipped below viewport: $pageCounter"
            }
            check(pages.height() >= minPillPx) { "Pages pill shorter than minimum touch height: $pages" }
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
        }
    }

    @Test fun readerNavigationClampsOutOfRangeInitialPage() {
        val assets = runner.context.assets
        val file = File(app.filesDir, "syllabus/synthetic-nav-clamp.pdf")
        var activity: MainActivity? = null
        try {
            check(file.parentFile?.isDirectory == true || file.parentFile?.mkdirs() == true)
            assets.open("syllabus/synthetic-preview.pdf").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val screen = launchActivity()
            activity = screen
            runner.runOnMainSync {
                screen.setContent {
                    DashboardTheme(dark = false) {
                        ReaderNavigation(
                            file = file,
                            page = 99,
                            count = 3,
                            courses = emptyList(),
                            bookmarks = setOf(-1, 2, 99),
                            close = {},
                            select = {},
                        )
                    }
                }
            }
            awaitLabel("Document navigation")
            awaitLabel("Page 3")
            click("Bookmarks")
            awaitLabel("Page 2")
            assertNoLabel("Page 99")
            assertNoLabel("Page -1")
        } finally {
            activity?.let { runner.runOnMainSync { it.finish() } }
            runner.waitForIdleSync()
            file.delete()
        }
    }

    private fun launchActivity(): MainActivity {
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return runner.startActivitySync(intent) as MainActivity
    }

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val roots = runner.uiAutomation.windows.mapNotNull { it.root }
            .ifEmpty { listOfNotNull(runner.uiAutomation.rootInActiveWindow) }
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>(roots)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) result += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return result
    }

    private fun awaitNode(description: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 8000L
        while (SystemClock.elapsedRealtime() < deadline) {
            findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out waiting for node: $description")
    }

    private fun awaitLabel(label: String): AccessibilityNodeInfo =
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }

    private fun assertNoLabel(label: String) {
        val matches = findNodes {
            it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }
        check(matches.isEmpty()) { "Unexpected visible label: $label" }
    }

    private fun click(label: String) {
        val node = awaitLabel(label)
        val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
        check(clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Could not click $label" }
        runner.waitForIdleSync()
    }

    private fun setEditableText(text: String) {
        val field = awaitNode("editable search field") { it.isEditable }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { "Could not set text: $text" }
        runner.waitForIdleSync()
    }

    private fun bounds(node: AccessibilityNodeInfo): Rect = Rect().also(node::getBoundsInScreen)
}
