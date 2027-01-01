package dev.msritian.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Read-only APK metadata. Results, enrollment and network jobs stay scoped to the page.
@Volatile private var bundledArchive: Pair<ArchiveIndex, ArchiveCurriculum>? = null

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ColumnScope.PapersDestination(
    context: ResourceContext, enrollment: ArchiveEnrollment, dockClearance: Dp, onBack: () -> Unit,
    librarySession: ResourceLibrarySession,
    scroll: LazyListState = rememberLazyListState(), inset: Dp = 0.dp, preparing: Boolean = false,
) {
    val app = LocalContext.current
    val browser = LocalUriHandler.current
    val library = librarySession.library
    val cache = remember(app, library) { ArchiveCache(File(app.filesDir, "resource-archive"), library::refreshFormats) }
    val documents by librarySession.documents
    val opener = rememberResourceOpener()
    val scope = rememberCoroutineScope()
    val studyYear = context.year
    val branch = context.branch
    val enrolled = remember(context, enrollment) {
        if (branch?.supportingDepartment == true) emptySet() else enrollment.forSelection(context).keys
    }
    val discovery = remember(app) { ArchiveDiscovery(app.getSharedPreferences("archive-discovery", 0)) }
    var metadata by retain { mutableStateOf(bundledArchive) }
    val scopes = PaperScope.entries
    var selectedScope by rememberSaveable(context) { mutableStateOf(PaperScope.BRANCH) }
    var period by rememberSaveable(context) { mutableStateOf(PaperPeriod.current(context.semester)) }
    val extra = period.takeIf { selectedScope == PaperScope.ALL &&
        (it == PaperPeriod.UNCLASSIFIED || it == PaperPeriod.HISTORICAL_MCA) }
    var plan by retain(context, enrollment, selectedScope, extra) { mutableStateOf<ArchivePlan?>(null) }
    var results by retain(context, enrollment, selectedScope, extra) { mutableStateOf<ArchiveResults?>(null) }
    val papers = results?.papers
    var loading by retain(context, enrollment, selectedScope, extra) { mutableStateOf(context.ready) }
    var failed by retain(context, enrollment, selectedScope, extra) { mutableStateOf(false) }
    var problemRoute by retain(context, enrollment, selectedScope, extra) { mutableStateOf<ArchiveRoute?>(null) }
    var problem by retain(context, enrollment, selectedScope, extra) { mutableStateOf<ListingProblem?>(null) }
    var discoveryUnavailable by retain(context, enrollment, selectedScope, extra) { mutableStateOf(false) }
    var request by retain(context, enrollment, selectedScope, extra) { mutableIntStateOf(0) }
    val supported = context.ready && plan?.routes?.isEmpty() != true
    var completed by retain(context, enrollment, selectedScope, extra) { mutableIntStateOf(-1) }
    var options by remember { mutableStateOf<ArchivePaper?>(null) }
    var removal by remember { mutableStateOf<ArchivePaper?>(null) }
    var fileChange by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }

    @Composable
    fun availableOffline(paper: ArchivePaper): Boolean {
        if (paper.format != ArchiveFormat.PDF) return false
        val paperKey = paper.key
        return key(paperKey) {
            produceState(false, opener.busyKey == paperKey, fileChange) {
                value = withContext(Dispatchers.IO) { resourceFile(app, paperKey).isFile }
            }.value
        }
    }

    LaunchedEffect(context, enrollment, selectedScope, extra, request, preparing) {
        if (preparing) return@LaunchedEffect
        if (branch == null || studyYear == null || completed == request) return@LaunchedEffect
        val generation = request
        loading = true
        failed = false
        problem = null
        problemRoute = null
        discoveryUnavailable = false
        try {
            val (index, curriculum) = metadata ?: withContext(Dispatchers.IO) {
                app.assets.open("archive.idx").bufferedReader().useLines { ArchiveIndex(it) } to
                    app.assets.open("archive-curriculum.idx").bufferedReader().useLines { ArchiveCurriculum(it) }
            }.also { bundledArchive = it; metadata = it }
            // Keep both semesters available to the existing year-level filter.
            val selection = withContext(Dispatchers.Default) {
                index.browsePlan(branch, studyYear, selectedScope, period, enrolled, curriculum)
            }
            val yearKey = when (extra) {
                PaperPeriod.UNCLASSIFIED -> "other"
                PaperPeriod.HISTORICAL_MCA -> "3"
                else -> studyYear.toString()
            }
            val all = selectedScope == PaperScope.ALL
            val codes = enrolled + curriculum.requiredCodes(branch.code, studyYear)
            val initial = withContext(Dispatchers.IO) {
                discovery.known(selection, yearKey, branch, codes, all)
            }
            val engine = ArchiveEngine(index, cache, discovery::fetch)
            suspend fun load(batch: ArchivePlan, force: Boolean) {
                engine.listings(batch, force).conflate().collect { snapshot ->
                    if (snapshot.papers.isNotEmpty() || (snapshot.pending == 0 && snapshot.failed.isEmpty())) {
                        val current = results
                        results = withContext(Dispatchers.Default) {
                            // A forced refresh also emits the disk snapshot. Keep prepared groups
                            // and expansions when neither the inputs nor the rows changed.
                            current?.takeIf { it.papers == snapshot.papers }
                                ?: curriculum.results(snapshot.papers, context, selection.programme, enrollment, selectedScope)
                        }
                    }
                    if (snapshot.pending == 0 && snapshot.failed.isNotEmpty()) {
                        failed = true
                        problem = snapshot.problem
                        problemRoute = snapshot.problemRoute
                    }
                }
            }
            plan = initial
            load(initial, request > 0)
            // Known results stay usable while optional discovery runs in this screen's job.
            if (!results?.papers.isNullOrEmpty()) loading = false
            discoveryUnavailable = !discovery.tryRefresh(index, request > 0)
            val probes = withContext(Dispatchers.IO) {
                discovery.probes(yearKey, initial.routes, request > 0)
            }
            if (probes.isNotEmpty()) {
                val previous = results?.papers.orEmpty()
                val probeEngine = ArchiveEngine(index, cache, discovery::probe)
                // New routes must carry an explicit degree even if an old cache entry exists.
                val batch = selection.copy(routes = probes, branch = null)
                probeEngine.listings(batch, force = true).conflate().collect { snapshot ->
                    if (snapshot.failed.isNotEmpty()) discoveryUnavailable = true
                    val updated = withContext(Dispatchers.IO) {
                        discovery.known(selection, yearKey, branch, codes, all)
                    }
                    plan = updated
                    results = withContext(Dispatchers.Default) {
                        val additional = snapshot.papers.filter { paper ->
                            paper.source in updated.routes && (all || paper.namedBranches.isEmpty() ||
                                branch.code in paper.namedBranches)
                        }
                        val rows = (previous + additional).distinctBy { it.id }
                        curriculum.results(rows, context, selection.programme, enrollment, selectedScope)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            if (isActive) {
                completed = generation
                loading = false
            }
        }
    }

    val refresh = { request += 1 }
    val selectScope: (PaperScope) -> Unit = { next ->
        if (extra != null && next != PaperScope.ALL) {
            period = PaperPeriod.current(context.semester)
        }
        selectedScope = next
    }
    val controls = LocalPageControls.current
    if (controls != null) {
        if (!preparing) controls.Publish(if (loading) HeaderIcon.LOADING else HeaderIcon.REFRESH,
            "Refresh question papers", context.ready && !loading, refresh)
    } else PaperHeader(context.label, onBack, refresh, context.ready && !loading, loading)
    PullToRefreshBox(modifier = Modifier.weight(1f), isRefreshing = loading && papers != null, indicator = {}, onRefresh = { if (context.ready && !loading) refresh() }) {
        PaperList(results, context, dockClearance, scopes, selectedScope, selectScope, period,
            selectPeriod = { next ->
                period = next
            },
            scroll = scroll,
            topClearance = if (controls == null) 16.dp else inset + headerHeight(withSubtitle = true) + 8.dp,
            previewOnly = preparing,
            connectionFailure = context.ready && problem == null && (failed || discoveryUnavailable),
            allowUnclassified = extra == PaperPeriod.UNCLASSIFIED || plan?.programme == "B.E.",
            loading = loading,
            enrolled = enrolled,
            curriculum = metadata?.second,
            emptyListing = !loading && !failed && !discoveryUnavailable && problem == null && papers.isNullOrEmpty(),
            listMessage = when {
                discoveryUnavailable && !failed && papers.isNullOrEmpty() -> "Couldn’t check for new listings. Try again when connected."
                loading && papers.isNullOrEmpty() -> null
                !supported -> "The archive has no listing for this branch and year."
                problem == ListingProblem.TOO_LARGE -> "A listing exceeds the 8 MB limit. Open the archive website to view it."
                problem == ListingProblem.INCOMPLETE -> "A listing was incomplete. Any saved papers are still available."
                failed && papers == null -> "Couldn’t load question papers. Check your connection."
                failed -> "Some listings couldn’t refresh. Showing available papers."
                papers.isNullOrEmpty() -> "Try a different scope or check the library website."
                else -> null
            }, retry = if (failed || (discoveryUnavailable && papers.isNullOrEmpty())) refresh else null,
            onOpen = { opener.open(it.resourceFile()) },
            onOptions = { options = it },
            starred = { documents.documents[it.key]?.favourite == true },
            toggleStar = { paper, saved -> library.setFavourite(paper.key, saved, paper.title.resourceTitleCase(), paper.examLabel, paper.session.ifBlank { null }, archiveFormat = paper.format) },
            offline = { paper -> availableOffline(paper) },
            busyKey = opener.busyKey,
            feedback = {
                if (!preparing) opener.Feedback()
                notice?.let { ResourceStatus(it) }
            },
            onArchiveWebsite = {
                runCatching { browser.openUri(problemRoute?.url ?: plan?.routes?.firstOrNull()?.url ?: ARCHIVE_HOME) }
                    .onFailure { notice = "Couldn’t open the browser." }
            },
        )
    }
    options?.let { paper ->
        GroupedSheet(paper.title.resourceTitleCase(), dismiss = { options = null }) {
            SheetGroup {
                SheetRow("Open in Google Drive", onClick = {
                    options = null
                    runCatching { browser.openUri(paper.viewUrl) }.onFailure { notice = "Couldn’t open Google Drive." }
                })
                if (availableOffline(paper)) {
                    SheetDivider()
                    SheetRow("Remove download", destructive = true,
                        onClick = { options = null; removal = paper })
                }
            }
        }
    }
    removal?.let { paper ->
        ConfirmDownloadRemoval(onDismiss = { removal = null }, onRemove = {
            removal = null
            scope.launch {
                try {
                    removeArchivePdf(app.filesDir, paper.key)
                    fileChange += 1
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    notice = "Couldn’t remove the download."
                }
            }
        })
    }
    opener.Reader()
}

private fun ArchivePaper.resourceFile() =
    ResourceFile(key, title.resourceTitleCase(), examLabel, examSession = session.ifBlank { null }, archiveFormat = format)

private val PaperScope.label get() = when (this) {
    PaperScope.BRANCH -> "Branch papers"
    PaperScope.ALL -> "All papers"
}

@Composable
internal fun PaperHeader(subtitle: String, onBack: () -> Unit, refresh: () -> Unit, enabled: Boolean, loading: Boolean) {
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp)) {
        Row(Modifier.clickable(role = Role.Button, onClick = tactileClick(onBack))
            .semantics { contentDescription = "Back" }, verticalAlignment = Alignment.CenterVertically) {
            BackChevronGlyph(colors.accentText, Modifier.width(10.dp).height(14.dp))
            Spacer(Modifier.width(5.dp))
            Text("Resources", style = type.action, fontSize = 16.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, color = colors.accentText)
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Question papers", Modifier.weight(1f).semantics { heading() }, style = type.largeTitle,
                fontSize = 30.sp, letterSpacing = 0.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(50))
                .clickable(enabled = enabled, role = Role.Button, onClick = refresh)
                .semantics { contentDescription = "Refresh question papers" }, contentAlignment = Alignment.Center) {
                RefreshGlyph(colors.accentText, Modifier.size(18.dp).rotate(-70f), spinning = loading)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = type.bodySecondary, fontSize = 14.sp, lineHeight = 20.sp, color = paperSecondaryInk(colors))
    }
}

internal fun paperChipInk(colors: MsritianColors) = colors.readableInk(colors.accentText,
    colors.accent.copy(alpha = .22f).compositeOver(colors.background))

internal fun paperSecondaryInk(colors: MsritianColors, surface: Color = colors.background) =
    colors.readableInk(colors.textSecondary, surface)

private data class PaperFilterRequest(val query: String, val year: Int?, val type: PaperType?)
private data class PaperMatches(val request: PaperFilterRequest, val groups: List<ArchiveSubject>)

@Composable
internal fun PaperList(
    results: ArchiveResults?,
    context: ResourceContext,
    dockClearance: Dp,
    scopes: List<PaperScope>,
    selectedScope: PaperScope,
    selectScope: (PaperScope) -> Unit,
    period: PaperPeriod,
    selectPeriod: (PaperPeriod) -> Unit,
    allowUnclassified: Boolean,
    loading: Boolean,
    enrolled: Set<String>,
    curriculum: ArchiveCurriculum?,
    listMessage: String?,
    retry: (() -> Unit)?,
    onOpen: (ArchivePaper) -> Unit,
    onOptions: (ArchivePaper) -> Unit,
    starred: (ArchivePaper) -> Boolean,
    toggleStar: (ArchivePaper, Boolean) -> Unit,
    offline: @Composable (ArchivePaper) -> Boolean,
    busyKey: String?,
    feedback: @Composable () -> Unit,
    onArchiveWebsite: () -> Unit,
    scroll: LazyListState = rememberLazyListState(),
    topClearance: Dp = 16.dp,
    previewOnly: Boolean = false,
    connectionFailure: Boolean = false,
    emptyListing: Boolean = false,
) {
    val studyYear = context.year ?: 1
    val semester = period.semester(studyYear)
    var prepared by retain(context, results, selectedScope, period) { mutableStateOf<PaperGroups?>(null) }
    LaunchedEffect(results, selectedScope, period) {
        if (results != null && prepared == null) prepared = withContext(Dispatchers.Default) {
            PaperGroups(results.visible(selectedScope, semester))
        }
    }
    val query = LocalResourceQuery.current
    var year by rememberSaveable(context, selectedScope, period) { mutableStateOf<Int?>(null) }
    var type by rememberSaveable(context, selectedScope, period) { mutableStateOf<PaperType?>(null) }
    val periods = PaperPeriod.entries.filter {
        when (it) {
            PaperPeriod.UNCLASSIFIED -> selectedScope == PaperScope.ALL && allowUnclassified
            PaperPeriod.HISTORICAL_MCA -> selectedScope == PaperScope.ALL && context.branch?.code == "MCA"
            else -> true
        }
    }
    fun label(value: PaperPeriod) = when (value) {
        PaperPeriod.YEAR -> "All semesters"
        PaperPeriod.UNCLASSIFIED -> "Unclassified"
        PaperPeriod.HISTORICAL_MCA -> "Historical year 3"
        else -> "Semester ${value.semester(studyYear)}"
    }
    val source = prepared
    val years = source?.years.orEmpty()
    val types = source?.types.orEmpty()
    // Publish the query and its rows together. Editing the query must not reset the
    // visible list, expansion state or pagination while the worker is still filtering.
    val unfiltered = query.isBlank() && year == null && type == null
    val request = PaperFilterRequest(query, year, type)
    val all = remember(source) { source?.let { PaperMatches(PaperFilterRequest("", null, null), it.subjects) } }
    var settled by retain(source) { mutableStateOf(if (unfiltered) all else null) }
    LaunchedEffect(source, request) {
        if (unfiltered) {
            settled = all
        } else if (source != null && settled?.request != request) {
            val matches = withContext(Dispatchers.Default) {
                source.filter(request.query, request.year, request.type) { ensureActive() }
            }
            settled = PaperMatches(request, matches)
        }
    }
    val applied = if (unfiltered) all else settled
    val displayed = applied?.request
    val groups = applied?.groups.orEmpty()
    val preparing = results != null && applied == null
    var limit by rememberSaveable(selectedScope, displayed, period) { mutableIntStateOf(12) }
    val visible = groups.take(limit)
    val skeleton = paperSkeletonVisible(loading && results == null, preparing, groups.isEmpty(), listMessage)
    val reveal = animateFloatAsState(if (skeleton) 0f else 1f, tween(200), label = "Paper results")
    val colors = MsritianTheme.colors
    val emptyMotion = remember { PlannerEmptyMotion() }
    val filteredByChip = period != PaperPeriod.YEAR || type != null || year != null
    val unavailable = connectionFailure && !loading && results?.papers.isNullOrEmpty()
    val empty = results != null && groups.isEmpty() && (!loading || results.papers.isNotEmpty()) && !preparing &&
        paperNoMatchAllowed(listMessage, results.papers.isNotEmpty(), query.isNotBlank() || filteredByChip)
    var controlsHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(empty, unavailable, emptyListing, displayed, selectedScope, period, type, year) {
        if (empty || unavailable || emptyListing) scroll.scrollToItem(0)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight - dockClearance - topClearance - 8.dp
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = topClearance, bottom = dockClearance + 24.dp)) {
            item(key = "paper_controls") {
                Column(Modifier.fillMaxWidth().onSizeChanged { controlsHeight = it.height }.padding(bottom = 16.dp)) {
                    SegmentedControl(
                        scopes, selectedScope, selectScope, { it.label },
                        modifier = Modifier.testTag("paper_scope"), fitLabels = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperFilter("semester", semester?.let { "Sem $it" } ?: label(period), periods,
                            period, ::label, selectPeriod)
                        PaperFilter("type", type?.label ?: "Exam type", listOf(null) + types, type,
                            { it?.label ?: "All exam types" }) { type = it }
                        PaperFilter("year", year?.toString() ?: "Year", listOf(null) + years, year,
                            { it?.toString() ?: "All years" }) { year = it }
                    }
                }
            }
            if (unavailable) {
                item(key = "paper_connection_failure") {
                    val space = (viewport - with(androidx.compose.ui.platform.LocalDensity.current) {
                        controlsHeight.toDp()
                    }).coerceAtLeast(0.dp)
                    Box(Modifier.fillMaxWidth().heightIn(min = space), contentAlignment = Alignment.Center) {
                        EmptyStateGroup(
                            resource = R.drawable.empty_papers_unavailable,
                            title = "Can’t reach the library",
                            subtitle = "Check your internet connection. The library website may also be temporarily down.",
                            motionKey = "papers_unavailable",
                            bottomClearance = dockClearance,
                            motion = emptyMotion,
                            testTag = "papers_unavailable",
                            artTestTag = "papers_unavailable_art",
                            centeredSpace = (space - 53.dp).coerceAtLeast(0.dp),
                            artAspectRatio = 1.25f,
                        ) {
                            if (retry != null) TextButton(colors = accentButtonColors(), onClick = retry) {
                                Text("Retry")
                            }
                        }
                    }
                }
                item { feedback() }
                return@LazyColumn
            }
            if (emptyListing) {
                item {
                    AcademicEmptyState("No papers available", listMessage, "empty_listing",
                        emptyMotion, R.drawable.empty_papers) {
                        TextButton(colors = accentButtonColors(), onClick = onArchiveWebsite) {
                            Text("Library website ↗")
                        }
                    }
                }
                item { feedback() }
                return@LazyColumn
            }
            if (empty) {
                item(key = "paper_empty") {
                    // Measure Retry before centering the message, including the first frame
                    // after a warning appears or the keyboard changes the viewport.
                    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
                        val warning = listMessage?.let { message ->
                            subcompose("warning") { ResourceStatus(message, retry) }.single().measure(constraints)
                        }
                        val available = (viewport - controlsHeight.toDp() - (warning?.height ?: 0).toDp())
                            .coerceAtLeast(0.dp)
                        val body = subcompose("message") {
                            // Allow for the gap below the message and each full touch target.
                            val actionsHeight = 5.dp + if (filteredByChip) 96.dp else 48.dp
                            SearchNoMatches("No matching papers", "Try a different search or change the filters.",
                                "papers", emptyMotion, available, actionsHeight) {
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(0.dp),
                                ) {
                                    TextButton(colors = accentButtonColors(), onClick = onArchiveWebsite) {
                                        Text("Library website ↗")
                                    }
                                    if (filteredByChip) TextButton(colors = accentButtonColors(), onClick = {
                                        year = null
                                        type = null
                                        selectPeriod(PaperPeriod.YEAR)
                                    }) { Text("Clear filters") }
                                }
                            }
                        }.single().measure(constraints)
                        layout(body.width, body.height + (warning?.height ?: 0)) {
                            body.placeRelative(0, 0)
                            warning?.placeRelative(0, body.height)
                        }
                    }
                }
                item { feedback() }
                return@LazyColumn
            }
            listMessage?.let { item { ResourceStatus(it, retry) } }
            if (!loading && selectedScope == PaperScope.BRANCH && query.isBlank() && semester in results?.archiveFallback.orEmpty()) {
                item { ResourceStatus("No confirmed subject matches. Showing the semester archive.") }
            }
            item { feedback() }
            if (skeleton) item(key = "paper_loading") { PaperSkeleton(query.isNotBlank(), previewOnly) }
            itemsIndexed(visible, key = { _, group -> group.key }) { index, group ->
                val subject = group.title
                val entries = group.papers
                var expanded by rememberSaveable(selectedScope, displayed, period) {
                    mutableStateOf(!displayed?.query.isNullOrBlank())
                }
                val codes = remember(entries, enrolled, period, context, curriculum) {
                    entries.groupCourseCode(context, period, enrolled, curriculum)
                }
                val count = if (entries.size == 1) "1 paper" else "${entries.size} papers"
                val department = entries.first().source?.department?.uppercase()?.takeIf { selectedScope == PaperScope.ALL }
                val subtitle = listOfNotNull(department, codes, count).filter(String::isNotBlank).joinToString(" · ")
                ResourceGroupItem(index, visible.lastIndex, modifier = Modifier.graphicsLayer { alpha = reveal.value }) {
                    ResourceRow(subject.resourceTitleCase(), subtitle, titleStyle = MsritianTheme.typography.headline,
                        modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                        indication = {
                            Icon(painterResource(R.drawable.ic_chevron), null,
                                Modifier.size(14.dp).rotate(if (expanded) 90f else 0f), colors.textSecondary)
                        },
                        onClick = { expanded = !expanded },
                    )
                    if (expanded) Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, bottom = 4.dp)) {
                        entries.forEachIndexed { index, paper ->
                            if (index > 0) SheetDivider()
                            ResourceRow(paper.examLabel.ifBlank { paper.filename.ifBlank { "Question paper" } },
                                subtitle = if (paper.format.external) "${paper.format.label} · Open in Drive ↗" else null,
                                titleStyle = MsritianTheme.typography.bodySecondary, minHeight = 48.dp,
                                startInset = 12.dp, verticalPadding = 5.dp, titleMaxLines = Int.MAX_VALUE,
                                progress = busyKey == paper.key,
                                onClick = { onOpen(paper) }, onLongClick = { onOptions(paper) }, longClickLabel = "Paper options",
                                accessory = {
                                    if (offline(paper)) Icon(painterResource(R.drawable.ic_sheet_check), "Available offline",
                                        Modifier.size(18.dp), tint = colors.accentText)
                                    ResourceStar(starred(paper), "${paper.subject} ${paper.examLabel}".trim()) { toggleStar(paper, it) }
                                },
                            )
                        }
                    }
                }
            }
            if (limit < groups.size) item {
                LaunchedEffect(limit) { limit += 12 }
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                }
            }
            item { TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = onArchiveWebsite) { Text("Library website ↗") } }
        }
    }
}

@Composable
private fun <T> RowScope.PaperFilter(
    id: String, title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
) {
    val colors = MsritianTheme.colors
    var open by remember { mutableStateOf(false) }
    val active = selected != null && selected != PaperPeriod.YEAR
    val ink = if (active) paperChipInk(colors) else paperSecondaryInk(colors)
    Box(Modifier.weight(1f)) {
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(shape)
            .then(if (active) Modifier.background(colors.accent.copy(alpha = .22f))
                else Modifier.border(1.dp, colors.divider, shape))
            .clickable(role = Role.Button, onClick = tactileClick { open = true })
            .testTag("paper_filter_$id")
            .semantics { stateDescription = if (active) "Filtered" else "All" }
            .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f, fill = false), style = MsritianTheme.typography.captionMedium,
                fontSize = 14.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
                color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(14.dp).rotate(90f), ink)
        }
        val menuColor = if (colors.isDark) lerp(colors.surfaceElevated, GlassWhite, .09f)
        else lerp(colors.surfaceElevated, colors.background, .42f)
        if (open) CompactMenu(options.map(label), options.indexOf(selected), { open = false },
            alignStart = true, menuColor = menuColor) {
            open = false
            onSelect(options[it])
        }
    }
}

// A refresh warning can coexist with a search of cached papers. Without an
// archive, the failure is the only reliable explanation for an empty list.
internal fun paperNoMatchAllowed(message: String?, cached: Boolean, filtering: Boolean) =
    message == null || (cached && filtering)

internal fun paperSkeletonVisible(loading: Boolean, preparing: Boolean, empty: Boolean, message: String?) =
    (loading || preparing) && empty && message == null

@Composable
private fun PaperSkeleton(searching: Boolean, previewOnly: Boolean) {
    val sweep = if (previewOnly) ({ -1f }) else rememberSkeletonSweep()
    val palette = homeSkeletonPalette(MsritianTheme.colors.isDark)

    Column(Modifier.fillMaxWidth().testTag("paper_loading_skeleton")
        .clearAndSetSemantics { contentDescription = "Loading question papers" }) {
        listOf(.68f, .52f, .76f, .61f, .48f).forEachIndexed { index, width ->
            ResourceGroupItem(index, 4) {
                val expanded = searching && index == 0
                val shape = remember(width, expanded) { PaperSkeletonShape(width, expanded) }
                SkeletonBlock(Modifier.fillMaxWidth().height(if (expanded) 210.dp else 66.dp),
                    shape, palette.base, palette.highlight, sweep)
            }
        }
    }
}

// One clip and one root-position observer per row. All of its lines still share the
// original window-relative shimmer, including the three children of a search result.
internal data class PaperSkeletonShape(val fraction: Float, val expanded: Boolean) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection,
        density: Density): Outline = with(density) {
        val path = Path()
        val radius = CornerRadius(6.dp.toPx())
        fun line(start: Float, top: Float, width: Float, height: Float) {
            if (width <= 0f) return
            val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - width
            path.addRoundRect(RoundRect(Rect(left, top, left + width, top + height), radius))
        }
        val title = (size.width - 46.dp.toPx()) * fraction
        line(16.dp.toPx(), 16.dp.toPx(), title, 15.dp.toPx())
        line(16.dp.toPx(), 39.dp.toPx(), title * .62f, 11.dp.toPx())
        line(size.width - 30.dp.toPx(), 26.dp.toPx(), 14.dp.toPx(), 14.dp.toPx())
        if (expanded) listOf(.58f, .72f, .46f).forEachIndexed { i, width ->
            val center = (90 + i * 48).dp.toPx()
            line(30.dp.toPx(), center - 6.dp.toPx(), (size.width - 48.dp.toPx()) * width, 12.dp.toPx())
            line(size.width - 36.dp.toPx(), center - 9.dp.toPx(), 18.dp.toPx(), 18.dp.toPx())
        }
        Outline.Generic(path)
    }
}
