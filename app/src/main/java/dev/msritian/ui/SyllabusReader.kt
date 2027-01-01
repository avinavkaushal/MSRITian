package dev.msritian.ui

import dev.msritian.resources.canSearchPdfOnExtension
import dev.msritian.resources.pdfExtensionPages
import android.animation.ValueAnimator
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.AssetManager
import android.graphics.Point
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import dev.msritian.resources.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.roundToInt

private const val MaxPageDisplayHeightPx = 16_000f

private data class SelectionRequest(val page: Int, val from: Point, val to: Point)
private data class Document(val count: Int, val index: CourseIndex?, val assets: AssetManager)
private data class ReaderSource(
    val file: File,
    val key: String,
    val title: String,
    val subtitle: String,
    val syllabus: Syllabus? = null,
    val examSession: String? = null,
)

@Composable
internal fun SyllabusReader(file: File, item: Syllabus, start: Int?, resumePage: Boolean = false, close: () -> Unit) {
    PdfReader(
        ReaderSource(file, item.key, item.title, "Year ${item.year} · ${item.label}", item),
        start,
        close,
        resumePage,
    )
}

@Composable
internal fun ResourceReader(
    file: File, key: String, title: String, subtitle: String, start: Int?, examSession: String? = null, close: () -> Unit,
) {
    PdfReader(ReaderSource(file, key, title, subtitle, examSession = examSession), start, close)
}

// The reader stays light in both appearances, matching its controls, sheets and dialogs.
@Composable
private fun PdfReader(source: ReaderSource, start: Int?, close: () -> Unit, resumePage: Boolean = false) =
    DashboardTheme(dark = false, accent = LocalAccent.current) { PdfReaderContent(source, start, close, resumePage) }

@Composable
private fun PdfReaderContent(source: ReaderSource, start: Int?, close: () -> Unit, resumePage: Boolean) = key(source.file, source.key) {
    val context = LocalContext.current
    val assets = context.assets
    val prefs = remember(context) { context.getSharedPreferences("syllabus", 0) }
    var dimmed by remember { mutableStateOf(prefs.getBoolean("dim_pages", false)) }
    val document by produceState<Document?>(null, source.file, source.key, source.syllabus, assets) {
        value = withContext(Dispatchers.IO) {
            pdfResult {
                val index = source.syllabus?.let { item ->
                    assets.courseIndexes()[item.indexId]?.takeIf { it.verifies(source.file) }
                }
                Document(source.file.readPdf { it.pageCount }, index, assets)
            } ?: Document(0, null, assets)
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = true
                    isAppearanceLightNavigationBars = true
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = MsritianTheme.colors.surfaceElevated) {
            Box {
            val doc = document
            if (doc == null || doc.count < 1) {
                Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    if (doc == null) CircularProgressIndicator()
                    else Text(
                        if (source.syllabus != null) "Couldn’t read this PDF. Try refreshing it."
                        else "Couldn’t read this PDF.",
                        Modifier.padding(horizontal = 16.dp),
                    )
                    TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = close, modifier = Modifier.align(Alignment.TopStart)) { Text("Close") }
                }
            } else {
                val initial = when {
                    start == null -> prefs.getInt(source.key, 0)
                    source.syllabus != null && doc.index == null && !resumePage -> 0
                    else -> start - 1
                }
                ReaderBody(source, doc, initial.coerceIn(0, doc.count - 1), close, dimmed, {
                    dimmed = !dimmed
                    prefs.edit { putBoolean("dim_pages", dimmed) }
                }) { page ->
                    prefs.edit { putInt(source.key, page) }
                }
            }
            Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing)
                .background(msritianLightColors().surface))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderBody(source: ReaderSource, doc: Document, initial: Int, close: () -> Unit,
    dimmed: Boolean, toggleDim: () -> Unit, save: (Int) -> Unit,
) {
    val list = rememberLazyListState(initial)
    val current by remember(list, doc.count) {
        derivedStateOf { (visiblePdfPageIndex(list.layoutInfo, list.firstVisibleItemIndex) + 1).coerceIn(1, doc.count) }
    }
    val lastPage by rememberUpdatedState(current)
    val horizontal = rememberScrollState()
    val context = LocalContext.current
    val nativeSelection = remember { supportsPdfTextSelection() }
    var selectionRequest by remember { mutableStateOf<SelectionRequest?>(null) }
    var selection by remember { mutableStateOf<PdfSelectionResult?>(null) }
    var selectionMessage by remember { mutableStateOf<String?>(null) }
    fun clearSelection() {
        selectionRequest = null
        selection = null
        selectionMessage = null
    }
    LaunchedEffect(selectionRequest) {
        val request = selectionRequest ?: return@LaunchedEffect
        if (!nativeSelection) {
            selectionMessage = "Text selection is unavailable on this Android version."
            return@LaunchedEffect
        }
        selection = withContext(Dispatchers.IO) {
            renderLock.withLock {
                pdfResult { source.file.selectPdfText(request.page, request.from, request.to) }
            }
        }
        selectionMessage = when (selection) {
            is PdfSelectionResult.Text -> null
            PdfSelectionResult.NoText -> "No selectable text on this page."
            PdfSelectionResult.MissedText -> "Press and hold a word to select it."
            null -> "Couldn’t select text on this page."
        }
    }

    val focus = LocalFocusManager.current
    var navigating by rememberSaveable { mutableStateOf(false) }
    var jump by rememberSaveable { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var searchUnavailable by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showControls by rememberSaveable { mutableStateOf(true) }
    var matchedQuery by remember { mutableStateOf("") }
    var matchedPages by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val index = doc.index
    val searchMode = remember(index) { pdfSearchMode(hasIndex = index != null, nativeSearchSupported = supportsNativePdfSearch()) }
    fun endSearch() {
        search = false
        query = ""
        matchedQuery = ""
        matchedPages = emptySet()
        focus.clearFocus()
    }
    fun toggleControls() {
        when {
            selectionRequest != null -> clearSelection()
            !search -> showControls = !showControls
        }
    }

    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var renderScale by remember { mutableStateOf<Float?>(null) }
    var navigationEpoch by remember { mutableStateOf(0) }
    var pendingPan by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(horizontal) {
        snapshotFlow { pendingPan to horizontal.maxValue }.collectLatest { (target, max) ->
            // The scroll range is recomputed after the zoomed column is measured.
            if (target != null && target - 1 <= max) {
                horizontal.scrollTo(target.coerceAtMost(max))
                if (pendingPan == target) pendingPan = null
            }
        }
    }
    fun go(number: Int) {
        if (number !in 1..doc.count) return
        clearSelection()
        navigationEpoch++
        pendingPan = 0
        list.requestScrollToItem(number - 1)
    }
    fun fit() {
        zoom = 1f
        navigationEpoch++
        pendingPan = 0
        clearSelection()
        list.requestScrollToItem((current - 1).coerceIn(0, doc.count - 1))
    }
    DisposableEffect(list) { onDispose { save(lastPage - 1) } }
    BackHandler(enabled = search || selectionRequest != null || !showControls) {
        when {
            selectionRequest != null -> clearSelection()
            search -> endSearch()
            else -> showControls = true
        }
    }
    val library = rememberResourceLibrary()
    val record = library.rememberReaderDocument(source.key, source.title, source.subtitle, current, doc.count, source.examSession)
    val favourite = record?.favourite == true
    val bookmarks = record?.bookmarks.orEmpty()
    val bookmarked = current in bookmarks
    val courses = remember(index, doc.count) { index?.pages.orEmpty().filter { it.number in 1..doc.count } }
    if (navigating) ReaderNavigation(source.file, current, doc.count, courses, bookmarks, { navigating = false }) {
        navigating = false
        endSearch()
        go(it)
    }
    if (jump) PageJump(doc.count, { jump = false }) { jump = false; go(it) }
    val exportName = remember(source) { if (source.syllabus == null) pdfExportName(source.title) else source.file.name }
    val exports = rememberPdfExportActions(source.file, exportName)
    val openWith = rememberOpenPdfWith(source.file)
    if (info) AppAlertDialog(
        onDismissRequest = { info = false },
        title = { Text("Document info") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(source.title)
                if (source.subtitle.isNotBlank()) Text(source.subtitle)
                Text(exportName)
                Text("${doc.count} pages · ${Formatter.formatFileSize(context, source.file.length())}")
                if (source.syllabus != null && courses.isEmpty()) Text("Course index unavailable for this edition.")
            }
        },
        confirmButton = { DialogAction(onClick = { info = false }) { Text("Done") } },
    )
    if (searchUnavailable) AppAlertDialog(
        onDismissRequest = { searchUnavailable = false },
        title = { Text("Search PDF") },
        text = { Text("Search this PDF in another reader on this Android version.") },
        confirmButton = { DialogAction(onClick = { searchUnavailable = false; openWith() }) { Text("Open with") } },
        dismissButton = { DialogAction(onClick = { searchUnavailable = false }) { Text("Cancel") } },
    )

    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val scrollIntent = remember(density) { ReaderScrollIntent(with(density) { 64.dp.toPx() }) }
    val keepChromeVisible = touchExploration() || search || selectionRequest != null ||
        menu || navigating || jump || info || searchUnavailable || selectionMessage != null
    val edge = current == 1 || current == doc.count || !list.canScrollBackward || !list.canScrollForward
    val pinned by rememberUpdatedState(keepChromeVisible || edge)
    val movingZoom by rememberUpdatedState(renderScale != null || pendingPan != null)
    val animateChrome = ValueAnimator.areAnimatorsEnabled()
    var progress by remember { mutableFloatStateOf(if (showControls) 0f else 1f) }
    var dragging by remember { mutableStateOf(false) }
    val scrollObserver = remember(scrollIntent, animateChrome) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y == 0f || pinned || movingZoom ||
                    (!dragging && source != NestedScrollSource.UserInput)) return Offset.Zero
                if (!dragging) scrollIntent.reset(progress)
                dragging = true
                val value = scrollIntent.scrollBy(consumed.y)
                progress = if (animateChrome) value else scrollIntent.target()
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(list, scrollIntent) {
        snapshotFlow { list.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && dragging) {
                showControls = scrollIntent.target() == 0f
                dragging = false
            }
        }
    }
    LaunchedEffect(edge, keepChromeVisible, navigationEpoch) {
        if (edge || keepChromeVisible) showControls = true
        if (edge || keepChromeVisible) dragging = false
    }
    LaunchedEffect(showControls, dragging, keepChromeVisible, animateChrome) {
        if (!dragging) {
            val target = if (showControls || keepChromeVisible) 0f else 1f
            if (!animateChrome || keepChromeVisible) progress = target
            else animate(progress, target, animationSpec = spring(dampingRatio = 1f, stiffness = 340f)) {
                value, _ -> progress = value
            }
        }
    }
    val chromeVisible = keepChromeVisible || progress < 1f
    fun Modifier.chrome(edgeSign: Float) = graphicsLayer {
        val amount = if (keepChromeVisible) 0f else progress
        alpha = 1f - amount
        if (animateChrome) {
            scaleX = 1f - .05f * amount
            scaleY = scaleX
            translationY = edgeSign * size.height * amount * .45f
        }
    }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var chromeHeight by remember { mutableIntStateOf(0) }
    var actionsHeight by remember { mutableIntStateOf(0) }
    val topClearance = maxOf(60.dp, with(density) { chromeHeight.toDp() })
    val imeShown = WindowInsets.ime.getBottom(density) > 0
    val bottomClearance = if (imeShown) 8.dp
    else maxOf(bottomInset + 64.dp, with(density) { actionsHeight.toDp() })
    val backdrop = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize().imePadding()) {
        Box(
            Modifier.matchParentSize().drawWithContent {
                backdrop.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop)
            }.background(MsritianTheme.colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth * zoom
                    val viewportWidth = constraints.maxWidth
                    val minAspectRatio = maxOf(.2f, with(density) { width.toPx() } / MaxPageDisplayHeightPx)
                    val lastPageHeight = with(density) {
                        (constraints.maxHeight - topClearance.roundToPx() - bottomClearance.roundToPx())
                            .coerceAtLeast(0).toDp()
                    }
                    // Keep the current bitmap while layout follows the animation.
                    val rasterZoom = renderScale ?: zoom
                    val resolution = if (rasterZoom <= 1.3f) 1.3f else if (rasterZoom <= 2f) 2f else 3f
                    val pixels = (viewportWidth * resolution).roundToInt().coerceIn(1, MaxBitmapWidth)
                    val onTap by rememberUpdatedState(::toggleControls)
                    val onTransform by rememberUpdatedState<(Float, Int) -> Unit> { scale, pan ->
                        clearSelection()
                        zoom = scale
                        pendingPan = pan
                    }
                    Box(
                        Modifier.fillMaxSize().clipToBounds().testTag("pdf_viewport")
                            .nestedScroll(scrollObserver)
                            .semantics {
                                stateDescription = "Zoom ${(zoom * 100).roundToInt()}%"
                                customActions = listOf(
                                    CustomAccessibilityAction(if (showControls) "Hide reader controls" else "Show reader controls") {
                                        endSearch()
                                        clearSelection()
                                        showControls = !showControls
                                        true
                                    },
                                    CustomAccessibilityAction("Fit page") { fit(); true },
                                )
                            }
                            .pdfGestures(
                                list, horizontal, viewportWidth, navigationEpoch, { zoom }, { pendingPan },
                                onTap = { onTap() },
                                onAnimating = { renderScale = if (it) zoom else null },
                                transform = { scale, pan -> onTransform(scale, pan) },
                            ),
                    ) {
                        LazyColumn(
                            Modifier.fillMaxHeight().horizontalScroll(horizontal)
                                // Bridge the frame before ScrollState receives its newly measured range.
                                .offset { androidx.compose.ui.unit.IntOffset(horizontal.value - (pendingPan ?: horizontal.value), 0) }
                                .width(width),
                            state = list,
                            contentPadding = PaddingValues(top = topClearance, bottom = bottomClearance),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(doc.count) { page ->
                                Box(if (page == doc.count - 1) Modifier.heightIn(min = lastPageHeight) else Modifier) {
                                    val chosen = (selection as? PdfSelectionResult.Text).takeIf { selectionRequest?.page == page }
                                    val pageHighlight = if (search && query.isNotBlank() &&
                                        matchedQuery == query.trim() && (page + 1) in matchedPages
                                    ) matchedQuery else ""
                                    PdfPage(source.file, page, pixels, pageHighlight, minAspectRatio, chosen, dimmed,
                                        searchMode = searchMode, follow = { link ->
                                        when (link) {
                                            is PdfLink.Page -> go(link.number)
                                            is PdfLink.Web -> runCatching { uriHandler.openUri(link.uri.toString()) }
                                                .onFailure { Toast.makeText(context, "Couldn’t open link", Toast.LENGTH_SHORT).show() }
                                        }
                                    }) { from, to ->
                                        if (selectionRequest?.page != page || from == to) clearSelection()
                                        selectionRequest = SelectionRequest(page, from, to)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (chromeVisible) Box(Modifier.align(Alignment.TopCenter).chrome(-1f)) {
            Box(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                ) {
                    Box(Modifier.onSizeChanged { chromeHeight = it.height }) {
                        if (search) ReaderSearch(
                            backdrop, source.file, index, doc.count, doc.assets, searchMode, query, { query = it },
                            current,
                            onMatches = { term, pages ->
                                matchedQuery = term
                                matchedPages = pages
                            },
                            dismiss = ::endSearch,
                            go = ::go,
                        )
                        else ReaderToolbar(
                            backdrop, source.title, dimmed, menu, { menu = it }, close,
                            navigation = { endSearch(); navigating = true },
                            fit = ::fit,
                            jump = { endSearch(); jump = true },
                            dim = toggleDim,
                            info = { info = true },
                            openWith = openWith,
                        )
                    }
                }
            }
        }
        val selectionText = (selection as? PdfSelectionResult.Text)?.value
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selectionText != null || selectionMessage != null) {
                SelectionPanel(
                    message = selectionMessage ?: "Text selected",
                    action = when {
                        selectionText != null -> "Copy"
                        !nativeSelection -> "Open with"
                        else -> null
                    },
                    dismiss = ::clearSelection,
                    perform = {
                        if (selectionText != null) {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("PDF text", selectionText))
                            clearSelection()
                        } else openWith()
                    },
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (chromeVisible && !imeShown) Box(Modifier.chrome(1f)) {
                Box(Modifier.fillMaxWidth().onSizeChanged { actionsHeight = it.height }) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                        ReaderControls(
                            backdrop, current, doc.count, bookmarked, favourite,
                            pages = { endSearch(); navigating = true },
                            bookmark = { library.setBookmark(source.key, current, !bookmarked) },
                            toggleFavourite = { library.setFavourite(source.key, !favourite) },
                            exports = exports,
                            search = {
                                if (search) endSearch()
                                else if (searchMode != PdfSearchMode.Unavailable) { clearSelection(); search = true }
                                else searchUnavailable = true
                            },
                        )
                    }
                }
            }
            if ((!chromeVisible || imeShown) && (selectionText != null || selectionMessage != null)) {
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
private fun ReaderSearch(
    backdrop: GraphicsLayer,
    file: File,
    index: CourseIndex?,
    pageCount: Int,
    assets: AssetManager,
    mode: PdfSearchMode,
    query: String,
    update: (String) -> Unit,
    current: Int,
    onMatches: (String, Set<Int>) -> Unit,
    dismiss: () -> Unit,
    go: (Int) -> Unit,
) {
    val latestOnMatches by rememberUpdatedState(onMatches)
    var hits by remember { mutableStateOf<List<Int>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query, file, index, pageCount, assets, mode) {
        hits = null
        failed = false
        latestOnMatches("", emptySet())
        if (query.isBlank()) return@LaunchedEffect
        delay(300)
        val term = query.trim()
        val pages = withContext(Dispatchers.IO) {
            val job = coroutineContext.job
            pdfResult {
                when (mode) {
                    PdfSearchMode.IndexedWithHighlights, PdfSearchMode.IndexedPagesOnly -> {
                        val target = index ?: return@pdfResult null
                        val raw = assets.open("syllabus/${target.id}.idx").bufferedReader()
                            .useLines { searchPages(it, term) }
                        resolveIndexedSearchPages(raw, pageCount)
                    }
                    PdfSearchMode.NativePhrase -> {
                        val raw = if (Build.VERSION.SDK_INT < 35 && canSearchPdfOnExtension()) {
                            file.pdfExtensionPages(term) { job.ensureActive() }
                        } else if (Build.VERSION.SDK_INT >= 35) {
                            file.readPdf { pdf ->
                                var searched = 0
                                val matches = buildList {
                                    for (page in 0 until pdf.pageCount) {
                                        job.ensureActive()
                                        val match = pdfResult { pdf.openPage(page).use { it.searchText(term).isNotEmpty() } } ?: continue
                                        searched++
                                        if (match) add(page + 1)
                                    }
                                }
                                check(searched > 0)
                                matches
                            }
                        } else emptyList()
                        sanitizePdfMatchPages(raw, pageCount)
                    }
                    PdfSearchMode.Unavailable -> emptyList()
                }
            }
        }
        hits = pages
        failed = pages == null
        latestOnMatches(if (pages != null) term else "", pages?.toSet().orEmpty())
        pages?.firstOrNull()?.let { if (it in 1..pageCount) go(it) }
    }
    val results = hits
    ReaderSearchCapsule(
        backdrop,
        query,
        update,
        matchCount = formatPdfMatchCount(query, results, failed, current),
        matchDescription = formatPdfMatchDescription(query, results, failed, current, mode),
        hasMatches = !results.isNullOrEmpty(),
        previous = { results?.let { pages -> (pages.lastOrNull { it < current } ?: pages.lastOrNull())?.let(go) } },
        next = { results?.let { pages -> (pages.firstOrNull { it > current } ?: pages.firstOrNull())?.let(go) } },
        dismiss = dismiss,
        searchNotice = pdfSearchNotice(mode),
    )
}

internal fun visiblePdfPageIndex(layout: LazyListLayoutInfo, fallback: Int): Int = layout.visibleItemsInfo
    .maxByOrNull { item ->
        visiblePdfPageHeight(item.offset, item.size, layout.viewportStartOffset, layout.viewportEndOffset)
    }?.index ?: fallback

internal fun visiblePdfPageHeight(offset: Int, size: Int, start: Int, end: Int): Int =
    (minOf(offset + size, end) - maxOf(offset, start)).coerceAtLeast(0)


@Composable
internal fun SelectionPanel(
    message: String,
    action: String?,
    dismiss: () -> Unit,
    perform: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedTheme {
        val colors = MsritianTheme.colors
        Surface(
            modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 480.dp).fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.textSecondary.copy(alpha = .8f)),
            shadowElevation = 5.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                    color = colors.textPrimary)
                PromptActions {
                    DialogAction(onClick = dismiss) { Text("Dismiss") }
                    if (action != null) DialogAction(onClick = perform) { Text(action, color = colors.accentText) }
                }
            }
        }
    }
}
