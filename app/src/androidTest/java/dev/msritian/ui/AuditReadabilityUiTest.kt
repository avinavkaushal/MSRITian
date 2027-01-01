package dev.msritian.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.portal.PillStage
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.resources.ResourceContext
import dev.msritian.resources.findResourceBranch
import dev.msritian.resources.syllabusEditions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditReadabilityUiTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext

    @Test fun syllabusCoverAndNoMatchesAdaptAtLargeText() {
        val branch = requireNotNull(findResourceBranch("EIE"))
        val edition = syllabusEditions(branch.department, 3).first()
        val context = ResourceContext(branch, 3)
        val activity = startSyntheticActivity("test-audit-syllabus.db")
        var widthDp by mutableStateOf(360.dp)
        var fontScale by mutableFloatStateOf(1f)
        var query by mutableStateOf("")
        val frameVersion = AtomicInteger(0)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val base = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(base.density, fontScale),
                        LocalResourceQuery provides query,
                    ) {
                        LaunchedEffect(widthDp, fontScale, query) {
                            repeat(4) { withFrameNanos { } }
                            frameVersion.incrementAndGet()
                        }
                        DashboardTheme(dark = false) {
                            Box(Modifier.fillMaxSize().background(MsritianTheme.colors.background)) {
                                Column(Modifier.width(widthDp).fillMaxSize()) {
                                    SyllabusDestination(context, dockClearance = 0.dp, onBack = {})
                                }
                            }
                        }
                    }
                }
            }

            fun awaitFrame(previous: Int) {
                awaitUntil("settled frame") { frameVersion.get() > previous }
                runner.waitForIdleSync()
            }

            fun textNode(label: String): SemanticsNode =
                awaitNode(activity, "text $label") { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                }

            fun coverNode(): SemanticsNode =
                awaitNode(activity, "syllabus cover button") { node ->
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                        findChild(node) { it.config.getOrNull(SemanticsProperties.TestTag) == "syllabus_cover_art" } != null
                }

            awaitFrame(0)
            val normalCover = coverNode().boundsInRoot
            assertTrue("Cover height should be at least 124dp", normalCover.height >= pixels(activity, 123.5f))

            for (caseWidth in listOf(360.dp, 320.dp)) {
                val prev = frameVersion.get()
                runner.runOnMainSync {
                    widthDp = caseWidth
                    fontScale = 2f
                    query = ""
                }
                awaitFrame(prev)

                val cover = coverNode()
                val coverBounds = cover.boundsInRoot
                assertTrue(
                    "Cover should grow at 2x on $caseWidth (${coverBounds.height} <= ${normalCover.height})",
                    coverBounds.height > normalCover.height,
                )
                val longClick = cover.config.getOrNull(SemanticsActions.OnLongClick)
                assertEquals(
                    "Syllabus options long-click action must remain reachable",
                    "Syllabus options",
                    longClick?.label,
                )

                for (label in listOf("Scheme & syllabus", edition.semesterLabel, edition.label)) {
                    val node = textNode(label)
                    val bounds = node.boundsInRoot
                    assertTrue("$label must have visible bounds on $caseWidth", bounds.width > 0f && bounds.height > 0f)
                    assertTrue(
                        "$label ($bounds) clipped vertically by cover ($coverBounds) on $caseWidth",
                        bounds.top >= coverBounds.top - 1f && bounds.bottom <= coverBounds.bottom + 1f,
                    )
                    assertTrue(
                        "$label ($bounds) clipped horizontally by cover ($coverBounds) on $caseWidth",
                        bounds.left >= coverBounds.left - 1f && bounds.right <= coverBounds.right + 1f,
                    )
                    val layout = textLayout(node)
                    // Compose's didOverflowWidth compares size.width to the layout constraint width (mpWidth),
                    // which false-positives when wrapped text shrinks narrower than its maxWidth constraint.
                    for (line in 0 until layout.lineCount) {
                        val lineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
                        assertTrue(
                            "$label line $line ($lineWidth) overflowed box width (${layout.size.width}) on $caseWidth",
                            lineWidth <= layout.size.width + 1f,
                        )
                    }
                    assertFalse("$label overflowed height on $caseWidth", layout.didOverflowHeight)
                }

                val art = awaitNode(activity, "syllabus_cover_art") {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "syllabus_cover_art"
                }.boundsInRoot
                assertTrue("Cover art must remain visible on $caseWidth", art.width > 0f && art.height > 0f)
                assertTrue("Cover art ($art) clipped outside cover ($coverBounds)", art.bottom <= coverBounds.bottom + 1f)

                val prevEmpty = frameVersion.get()
                runner.runOnMainSync { query = "unmatched-synthetic-xyz" }
                awaitFrame(prevEmpty)
                val noMatches = textNode("No matching courses").boundsInRoot
                val link = textNode("Department website ↗").boundsInRoot
                assertTrue("Empty state ($noMatches) must clear grown cover ($coverBounds)", noMatches.top > coverBounds.bottom)
                assertTrue("Department link ($link) must stay below empty title ($noMatches)", link.top > noMatches.bottom)
            }
        } finally {
            cleanupActivity(activity, "test-audit-syllabus.db")
        }
    }

    @Test fun dockShowsFullLabelsAndSelectedStateAcrossWidthsAndDirections() {
        val activity = startSyntheticActivity("test-audit-dock.db")
        var widthDp by mutableStateOf(360.dp)
        var fontScale by mutableFloatStateOf(2f)
        var direction by mutableStateOf(LayoutDirection.Ltr)
        var selected by mutableStateOf(Tab.ACADEMICS)
        val frameVersion = AtomicInteger(0)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val base = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(base.density, fontScale),
                        LocalLayoutDirection provides direction,
                    ) {
                        val layer = rememberGraphicsLayer()
                        LaunchedEffect(widthDp, fontScale, direction, selected) {
                            repeat(4) { withFrameNanos { } }
                            frameVersion.incrementAndGet()
                        }
                        DashboardTheme(dark = false) {
                            Box(Modifier.fillMaxSize().background(MsritianTheme.colors.background)) {
                                Box(Modifier.width(widthDp)) {
                                    TabBar(selected, layer) { selected = it }
                                }
                            }
                        }
                    }
                }
            }

            val cases = listOf(
                Triple(360.dp, 1f, LayoutDirection.Ltr),
                Triple(360.dp, 2f, LayoutDirection.Ltr),
                Triple(360.dp, 2f, LayoutDirection.Rtl),
                Triple(320.dp, 2f, LayoutDirection.Ltr),
                Triple(320.dp, 2f, LayoutDirection.Rtl),
            )
            for ((caseWidth, scale, dir) in cases) {
                for (activeTab in listOf(Tab.ACADEMICS, Tab.HOME, Tab.PROFILE)) {
                    val prev = frameVersion.get()
                    runner.runOnMainSync {
                        widthDp = caseWidth
                        fontScale = scale
                        direction = dir
                        selected = activeTab
                    }
                    awaitUntil("dock frame $caseWidth $scale $dir $activeTab") { frameVersion.get() > prev }
                    runner.waitForIdleSync()

                    val slots = Tab.entries.associateWith { tab ->
                        awaitNode(activity, "tab_${tab.name.lowercase()}") {
                            it.config.getOrNull(SemanticsProperties.TestTag) == "tab_${tab.name.lowercase()}"
                        }
                    }
                    for (tab in Tab.entries) {
                        val slot = slots.getValue(tab)
                        assertEquals(Role.Tab, slot.config.getOrNull(SemanticsProperties.Role))
                        assertEquals(tab == activeTab, slot.config.getOrNull(SemanticsProperties.Selected))
                        assertTrue(
                            "$tab min touch width on $caseWidth/$scale/$dir",
                            slot.boundsInRoot.width >= pixels(activity, 47.5f),
                        )
                        assertTrue(
                            "$tab min touch height on $caseWidth/$scale/$dir",
                            slot.boundsInRoot.height >= pixels(activity, 53.5f),
                        )
                        val labelNode = requireNotNull(findChild(slot) {
                            it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == tab.label } == true
                        }) { "Missing full accessible label ${tab.label}" }
                        val layout = textLayout(labelNode)
                        assertEquals(tab.label, layout.layoutInput.text.text)
                        assertFalse(
                            "${tab.label} overflowed width on $caseWidth/$scale/$dir",
                            layout.didOverflowWidth,
                        )
                        assertFalse(
                            "${tab.label} overflowed height on $caseWidth/$scale/$dir",
                            layout.didOverflowHeight,
                        )
                        assertFalse(
                            "${tab.label} clipped visually on $caseWidth/$scale/$dir",
                            layout.hasVisualOverflow,
                        )
                        assertTrue("${tab.label} exceeded 2 lines on $caseWidth/$scale/$dir", layout.lineCount <= 2)
                        val labelBounds = labelNode.boundsInRoot
                        val slotBounds = slot.boundsInRoot
                        assertTrue(
                            "${tab.label} ($labelBounds) outside slot ($slotBounds) on $caseWidth/$scale/$dir",
                            labelBounds.left >= slotBounds.left - 1f && labelBounds.right <= slotBounds.right + 1f &&
                                labelBounds.top >= slotBounds.top - 1f && labelBounds.bottom <= slotBounds.bottom + 1f,
                        )
                    }
                    val homeLeft = slots.getValue(Tab.HOME).boundsInRoot.left
                    val academicsLeft = slots.getValue(Tab.ACADEMICS).boundsInRoot.left
                    if (dir == LayoutDirection.Ltr) {
                        assertTrue("Academics must sit right of Home in LTR", academicsLeft > homeLeft)
                    } else {
                        assertTrue("Academics must sit left of Home in RTL", academicsLeft < homeLeft)
                    }
                }
            }
        } finally {
            cleanupActivity(activity, "test-audit-dock.db")
        }
    }

    @Test fun scrolledGlassHeaderPreventsBleedOnPre33AndPreservesRestAndSync() {
        val activity = startSyntheticActivity("test-audit-header.db")
        var dark by mutableStateOf(false)
        var title by mutableStateOf("Syllabus")
        var subtitle by mutableStateOf<String?>("EIE · Sem 3")
        var progress by mutableFloatStateOf(0f)
        var stage by mutableStateOf<PillStage?>(null)
        val surfaceColor = AtomicReference(Color.White)
        val frameVersion = AtomicInteger(0)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark = dark) {
                        val currentSurface = MsritianTheme.colors.surface
                        SideEffect { surfaceColor.set(currentSurface) }
                        val layer = rememberGraphicsLayer()
                        LaunchedEffect(dark, title, subtitle, progress, stage) {
                            repeat(5) { withFrameNanos { } }
                            frameVersion.incrementAndGet()
                        }
                        Box(Modifier.fillMaxSize()) {
                            // Alternate pure white and pure black horizontal stripes so any bleed is measurable.
                            Canvas(Modifier.fillMaxSize().drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }) {
                                val stripe = 12.dp.toPx()
                                var y = 0f
                                var index = 0
                                while (y < size.height) {
                                    drawRect(
                                        color = if (index % 2 == 0) Color.Black else Color.White,
                                        topLeft = Offset(0f, y),
                                        size = Size(size.width, stripe),
                                    )
                                    y += stripe
                                    index++
                                }
                            }
                            val back = HeaderAction(HeaderIcon.BACK, "Back to Resources", "header_back") {}
                            GlassHeader(
                                parent = HeaderPage(title, back, null),
                                child = if (title.isEmpty()) null else HeaderPage(title, back, null, subtitle = subtitle),
                                stage = stage,
                                backdrop = layer,
                                inset = 0.dp,
                                fraction = { if (title.isEmpty()) 0f else 1f },
                                progress = { progress },
                                reveal = { if (title.isEmpty()) 0f else 1f },
                                cancel = {},
                                toTop = {},
                            )
                        }
                    }
                }
            }

            for (useDark in listOf(false, true)) {
                val prevRest = frameVersion.get()
                runner.runOnMainSync {
                    dark = useDark
                    title = "Syllabus"
                    subtitle = "EIE · Sem 3"
                    stage = null
                    progress = 0f
                }
                awaitUntil("rest header") { frameVersion.get() > prevRest }
                runner.waitForIdleSync()

                val pill = awaitNode(activity, "glass_header_pill") {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "glass_header_pill"
                }.boundsInWindow
                val sampleInset = pixels(activity, 5f)
                val pillY = pill.center.y.roundToInt()
                val pillSampleX = (pill.left + sampleInset).roundToInt()
                val outsideX = (pill.left - pixels(activity, 12f)).roundToInt().coerceAtLeast(2)
                val restInside = samplePixel(activity, pillSampleX, pillY)
                val restOutside = samplePixel(activity, outsideX, pillY)
                assertTrue(
                    "Resting header should stay transparent over background stripe (dark=$useDark)",
                    maxChannelDiff(restInside, restOutside) <= 8,
                )

                val prevSync = frameVersion.get()
                runner.runOnMainSync {
                    title = ""
                    subtitle = null
                    stage = PillStage.FETCHING
                    progress = 0f
                }
                awaitUntil("home sync pill") { frameVersion.get() > prevSync }
                awaitNode(activity, "sync pill visible") {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "glass_header_pill"
                }

                val prevScrolled = frameVersion.get()
                runner.runOnMainSync {
                    title = "Syllabus"
                    subtitle = "EIE · Sem 3"
                    stage = null
                    progress = 0.25f
                }
                awaitUntil("scrolled partial") { frameVersion.get() > prevScrolled }
                runner.waitForIdleSync()

                val renderedSurface = surfaceColor.get()
                val expectedSurface = android.graphics.Color.rgb(
                    (renderedSurface.red * 255f).roundToInt(),
                    (renderedSurface.green * 255f).roundToInt(),
                    (renderedSurface.blue * 255f).roundToInt(),
                )
                val scrolledPill = awaitNode(activity, "glass_header_pill") {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "glass_header_pill"
                }.boundsInWindow
                val scrolledBack = awaitNode(activity, "header_back") {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "header_back"
                }.boundsInWindow
                val pillLeftPixel = samplePixel(activity, (scrolledPill.left + sampleInset).roundToInt(), scrolledPill.center.y.roundToInt())
                val backEdgePixel = samplePixel(activity, (scrolledBack.left + pixels(activity, 8f)).roundToInt(), scrolledBack.center.y.roundToInt())
                if (Build.VERSION.SDK_INT < 33) {
                    assertTrue(
                        "Pre-33 scrolled pill bled (dark=$useDark, actual=${hex(pillLeftPixel)}, expected=${hex(expectedSurface)})",
                        maxChannelDiff(pillLeftPixel, expectedSurface) <= 4,
                    )
                    assertTrue(
                        "Pre-33 scrolled back button bled (dark=$useDark, actual=${hex(backEdgePixel)}, expected=${hex(expectedSurface)})",
                        maxChannelDiff(backEdgePixel, expectedSurface) <= 4,
                    )
                } else {
                    assertTrue("API 33+ scrolled pill must render visibly", android.graphics.Color.alpha(pillLeftPixel) == 255)
                }
            }
        } finally {
            cleanupActivity(activity, "test-audit-header.db")
        }
    }

    private fun startSyntheticActivity(dbName: String): MainActivity {
        PortalSyncEnvironment.configureTestEnvironment(dbName) { error("Offline audit fixture") }
        return runner.startActivitySync(
            Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity
    }

    private fun cleanupActivity(activity: MainActivity, dbName: String) {
        runner.runOnMainSync { activity.finish() }
        runner.waitForIdleSync()
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(dbName)
        PortalSyncEnvironment.clearTestEnvironment()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun composeRoot(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) {
            repeat(view.childCount) { index ->
                composeRoot(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun findNode(activity: MainActivity, predicate: (SemanticsNode) -> Boolean): SemanticsNode? {
        var found: SemanticsNode? = null
        runner.runOnMainSync {
            val root = composeRoot(activity.window.decorView)?.semanticsOwner?.unmergedRootSemanticsNode ?: return@runOnMainSync
            found = findChild(root, predicate)
        }
        return found
    }

    private fun findChild(node: SemanticsNode, predicate: (SemanticsNode) -> Boolean): SemanticsNode? {
        if (node.layoutInfo.isPlaced && predicate(node)) return node
        for (child in node.children) {
            findChild(child, predicate)?.let { return it }
        }
        return null
    }

    private fun awaitNode(
        activity: MainActivity,
        description: String,
        predicate: (SemanticsNode) -> Boolean,
    ): SemanticsNode {
        val deadline = SystemClock.uptimeMillis() + 10_000L
        while (SystemClock.uptimeMillis() < deadline) {
            findNode(activity, predicate)?.let { return it }
            SystemClock.sleep(50)
        }
        throw AssertionError("Timed out waiting for $description")
    }

    private fun awaitUntil(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 10_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(32)
        }
        throw AssertionError("Timed out waiting for $description")
    }

    private fun textLayout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action) {
            "Node lacks GetTextLayoutResult"
        }
        var ok = false
        runner.runOnMainSync { ok = action(results) }
        assertTrue("GetTextLayoutResult returned false", ok && results.isNotEmpty())
        return results.first()
    }

    private fun samplePixel(activity: MainActivity, x: Int, y: Int): Int {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val latch = CountDownLatch(1)
        var status = -1
        runner.runOnMainSync {
            PixelCopy.request(
                activity.window,
                Rect(x, y, x + 1, y + 1),
                bitmap,
                { result ->
                    status = result
                    latch.countDown()
                },
                Handler(Looper.getMainLooper()),
            )
        }
        assertTrue("PixelCopy timed out", latch.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, status)
        return bitmap.getPixel(0, 0).also { bitmap.recycle() }
    }

    private fun maxChannelDiff(a: Int, b: Int): Int = maxOf(
        abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
        abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
        abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
    )

    private fun hex(color: Int): String = "#%08X".format(color)

    private fun pixels(activity: MainActivity, dp: Float): Float = dp * activity.resources.displayMetrics.density
}
