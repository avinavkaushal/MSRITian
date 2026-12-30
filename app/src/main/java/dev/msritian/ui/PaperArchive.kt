package dev.msritian.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.flow.conflate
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ColumnScope.PapersDestination(
    context: ResourceContext, enrollment: ArchiveEnrollment, dockClearance: Dp, onBack: () -> Unit,
) {
    val app = LocalContext.current
    val browser = LocalUriHandler.current
    val library = rememberResourceLibrary()
    val cache = remember(app, library) { ArchiveCache(File(app.filesDir, "resource-archive"), library::refreshFormats) }
    val documents by library.observeState()
    val opener = rememberResourceOpener()
    val scope = rememberCoroutineScope()
    val studyYear = context.year
    val branch = context.branch
    val enrolled = if (branch?.supportingDepartment == true) emptySet() else enrollment.forSelection(context).keys
    val discovery = remember(app) { ArchiveDiscovery(app.getSharedPreferences("archive-discovery", 0)) }
    var metadata by remember { mutableStateOf<Pair<ArchiveIndex, ArchiveCurriculum>?>(null) }
    val scopes = PaperScope.entries
    var selectedScope by rememberSaveable(context) { mutableStateOf(PaperScope.BRANCH) }
    var period by rememberSaveable(context) { mutableStateOf(PaperPeriod.current(context.semester)) }
    val extra = period.takeIf { selectedScope == PaperScope.ALL &&
        (it == PaperPeriod.UNCLASSIFIED || it == PaperPeriod.HISTORICAL_MCA) }
    var plan by remember(context, selectedScope, extra) { mutableStateOf<ArchivePlan?>(null) }
    var results by remember(context, enrollment, selectedScope, extra) { mutableStateOf<ArchiveResults?>(null) }
    val papers = results?.papers
    var loading by remember(context, selectedScope, extra) { mutableStateOf(context.ready) }
    var failed by remember(context, selectedScope, extra) { mutableStateOf(false) }
    var problemRoute by remember(context, selectedScope, extra) { mutableStateOf<ArchiveRoute?>(null) }
    var problem by remember(context, selectedScope, extra) { mutableStateOf<ListingProblem?>(null) }
    var discoveryUnavailable by remember(context, selectedScope, extra) { mutableStateOf(false) }
    var request by remember(context, selectedScope, extra) { mutableIntStateOf(0) }
    val supported = context.ready && plan?.routes?.isEmpty() != true
    var options by remember { mutableStateOf<ArchivePaper?>(null) }
    var removal by remember { mutableStateOf<ArchivePaper?>(null) }
    var fileChange by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context, enrollment, selectedScope, extra, request) {
        if (branch == null || studyYear == null) return@LaunchedEffect
        loading = true
        failed = false
        problem = null
        problemRoute = null
        discoveryUnavailable = false
        try {
            val (index, curriculum) = metadata ?: withContext(Dispatchers.IO) {
                app.assets.open("archive.idx").bufferedReader().useLines { ArchiveIndex(it) } to
                    app.assets.open("archive-curriculum.idx").bufferedReader().useLines { ArchiveCurriculum(it) }
            }.also { metadata = it }
            // Keep both semesters available to the existing year-level filter.
            val selection = index.browsePlan(branch, studyYear, selectedScope, period, enrolled, curriculum)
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
                        results = withContext(Dispatchers.Default) {
                            curriculum.results(snapshot.papers, context, selection.programme, enrollment, selectedScope)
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
            loading = false
        }
    }

    val refresh = { request += 1 }
    val selectScope: (PaperScope) -> Unit = { next ->
        if (extra != null && next != PaperScope.ALL) {
            period = PaperPeriod.current(context.semester)
        }
        selectedScope = next
    }
    ResourceTopBar("Question papers", onBack, subtitle = context.label) {
        IconButton(onClick = refresh, enabled = context.ready && !loading,
            modifier = Modifier.semantics { contentDescription = "Refresh question papers" }) {
            RefreshGlyph(MsritianTheme.colors.accentText, Modifier.size(22.dp), spinning = loading)
        }
    }
    PullToRefreshBox(modifier = Modifier.weight(1f), isRefreshing = loading && papers != null, indicator = {}, onRefresh = { if (context.ready && !loading) refresh() }) {
        PaperList(results, context, dockClearance, scopes, selectedScope, selectScope, period,
            selectPeriod = { next ->
                period = next
            },
            allowUnclassified = extra == PaperPeriod.UNCLASSIFIED || plan?.programme == "B.E.",
            loading = loading,
            enrolled = enrolled,
            curriculum = metadata?.second,
            listMessage = when {
                !supported && (studyYear == null || branch == null) -> "Choose a branch and semester in Resources."
                discoveryUnavailable && !failed && papers.isNullOrEmpty() -> "Couldn’t check for new listings. Try again when connected."
                loading && papers.isNullOrEmpty() -> null
                !supported -> "The archive has no listing for this branch and year."
                problem == ListingProblem.TOO_LARGE -> "A listing exceeds the 8 MB limit. Open the archive website to view it."
                problem == ListingProblem.INCOMPLETE -> "A listing was incomplete. Any saved papers are still available."
                failed && papers == null -> "Couldn’t load question papers. Check your connection."
                failed -> "Some listings couldn’t refresh. Showing available papers."
                papers.isNullOrEmpty() -> "No question papers in this listing."
                else -> null
            }, retry = if (failed || (discoveryUnavailable && papers.isNullOrEmpty())) refresh else null,
            onOpen = { opener.open(it.resourceFile()) },
            onOptions = { options = it },
            starred = { documents.documents[it.key]?.favourite == true },
            toggleStar = { paper, saved -> library.setFavourite(paper.key, saved, paper.title.resourceTitleCase(), paper.examLabel, paper.session.ifBlank { null }, archiveFormat = paper.format) },
            offline = { paper ->
                paper.format == ArchiveFormat.PDF && remember(paper.key, opener.busyKey, fileChange) { resourceFile(app, paper.key).isFile }
            },
            busyKey = opener.busyKey,
            feedback = {
                opener.Feedback()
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
                if (paper.format == ArchiveFormat.PDF && resourceFile(app, paper.key).isFile) {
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
private fun PaperList(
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
) {
    val studyYear = context.year ?: 1
    val semester = period.semester(studyYear)
    var prepared by remember(context, results == null, selectedScope, period) { mutableStateOf<PaperGroups?>(null) }
    LaunchedEffect(results, selectedScope, period) {
        if (results != null) prepared = withContext(Dispatchers.Default) {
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
    var filtered by remember(context, selectedScope, period, source == null, query, year, type) {
        mutableStateOf<List<ArchiveSubject>?>(null, referentialEqualityPolicy())
    }
    val unfiltered = query.isBlank() && year == null && type == null
    LaunchedEffect(source, query, year, type) {
        if (!unfiltered && source != null) {
            val search = query
            val selectedYear = year
            val selectedType = type
            filtered = withContext(Dispatchers.Default) {
                source.filter(search, selectedYear, selectedType) { ensureActive() }
            }
        }
    }
    val groups = if (unfiltered) source?.subjects.orEmpty() else filtered.orEmpty()
    val preparing = results != null && (source == null || (!unfiltered && filtered == null))
    var limit by remember(selectedScope, query, period, type, year) { mutableIntStateOf(12) }
    val visible = groups.take(limit)
    val skeleton = paperSkeletonVisible(loading, preparing, groups.isEmpty(), listMessage)
    val reveal = animateFloatAsState(if (skeleton) 0f else 1f, tween(200), label = "Paper results")
    val colors = MsritianTheme.colors
    Column(Modifier.fillMaxSize()) {
        val compact = LocalDensity.current.fontScale >= 1.25f || LocalConfiguration.current.screenWidthDp < 360
        if (compact) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("paper_scope")) {
            PaperFilter("scope", selectedScope.label, scopes, selectedScope, { it.label }, selectScope)
        } else SegmentedControl(scopes, selectedScope, selectScope, { it.label },
            Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("paper_scope"), fitLabels = true)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = resourceListPadding(dockClearance)) {
            item {
                if (compact) {
                    Row(Modifier.fillMaxWidth()) {
                        PaperFilter("semester", label(period), periods, period, ::label, selectPeriod)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!compact) PaperFilter("semester", semester?.let { "Sem $it" } ?: label(period), periods,
                        period, ::label, selectPeriod)
                    PaperFilter("type", type?.label ?: "Exam type", listOf(null) + types, type,
                        { it?.label ?: "All exam types" }) { type = it }
                    PaperFilter("year", year?.toString() ?: "Year", listOf(null) + years, year,
                        { it?.toString() ?: "All years" }) { year = it }
                }
            }
            listMessage?.let { item { ResourceStatus(it, retry) } }
            if (!loading && selectedScope == PaperScope.BRANCH && query.isBlank() && semester in results?.archiveFallback.orEmpty()) {
                item { ResourceStatus("No confirmed subject matches. Showing the semester archive.") }
            }
            item { feedback() }
            if (skeleton) item(key = "paper_loading") { PaperSkeleton() }
            if (groups.isEmpty() && listMessage == null && !loading && !preparing) item {
                val next = when (selectedScope) {
                    PaperScope.BRANCH -> PaperScope.ALL
                    PaperScope.ALL -> null
                }
                ResourceStatus("No matching papers")
                if (next != null) TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { selectScope(next) }) { Text(next.label) }
            }
            itemsIndexed(visible, key = { _, group -> group.key }) { index, group ->
                val subject = group.title
                val entries = group.papers
                var expanded by rememberSaveable(selectedScope, query, period, year, type) {
                    mutableStateOf(query.isNotBlank() || groups.firstOrNull()?.key == group.key)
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
    val ink = if (active) colors.accentText else colors.textSecondary
    Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.CenterStart) {
        val shape = RoundedCornerShape(50)
        Row(Modifier.heightIn(min = 48.dp).clip(shape)
            .clickable(role = Role.Button, onClick = tactileClick { open = true })
            .testTag("paper_filter_$id")
            .semantics { stateDescription = if (active) "Filtered" else "All" }
            .padding(vertical = 5.dp)
            .clip(shape)
            .then(if (active) Modifier.background(colors.accentContainer) else Modifier)
            .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f, fill = false), style = MsritianTheme.typography.captionMedium,
                color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(11.dp).rotate(90f),
                ink)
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

internal fun paperSkeletonVisible(loading: Boolean, preparing: Boolean, empty: Boolean, message: String?) =
    (loading || preparing) && empty && message == null

@Composable
private fun PaperSkeleton() {
    val sweep = rememberSkeletonSweep()
    val palette = homeSkeletonPalette(MsritianTheme.colors.isDark)
    @Composable fun line(modifier: Modifier) =
        SkeletonBlock(modifier, RoundedCornerShape(6.dp), palette.base, palette.highlight, sweep)

    Column(Modifier.fillMaxWidth().testTag("paper_loading_skeleton")
        .clearAndSetSemantics { contentDescription = "Loading question papers" }) {
        // Match the expanded first subject and the collapsed subjects below it.
        listOf(.68f, .52f, .76f, .61f, .48f).forEachIndexed { index, width ->
            ResourceGroupItem(index, 4) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        line(Modifier.fillMaxWidth(width).height(15.dp))
                        line(Modifier.fillMaxWidth(width * .62f).height(11.dp))
                    }
                    line(Modifier.size(14.dp))
                }
                if (index == 0) for (fraction in listOf(.58f, .72f, .46f)) {
                    Row(Modifier.height(48.dp).padding(start = 30.dp, end = 18.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        line(Modifier.fillMaxWidth(fraction).height(12.dp))
                        Spacer(Modifier.weight(1f))
                        line(Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
