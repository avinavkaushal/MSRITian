package dev.msritian.ui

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
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ColumnScope.PapersDestination(context: ResourceContext, dockClearance: Dp, onBack: () -> Unit) {
    val app = LocalContext.current
    val browser = LocalUriHandler.current
    val cache = remember(app) { ArchiveCache(File(app.filesDir, "resource-archive")) }
    val library = rememberResourceLibrary()
    val documents by library.observeState()
    val opener = rememberResourceOpener()
    val scope = rememberCoroutineScope()
    val studyYear = context.year
    val branch = context.branch
    val department = branch?.archive ?: "eie".takeIf { studyYear == 1 && branch?.years == 4 }
    val supported = department != null && studyYear in 1..4
    var papers by remember(department, studyYear) { mutableStateOf<List<ArchivePaper>?>(null) }
    var loading by remember(department, studyYear) { mutableStateOf(supported) }
    var failed by remember(department, studyYear) { mutableStateOf(false) }
    var request by remember(department, studyYear) { mutableIntStateOf(0) }
    var options by remember { mutableStateOf<ArchivePaper?>(null) }
    var removal by remember { mutableStateOf<ArchivePaper?>(null) }
    var fileChange by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(department, studyYear, request) {
        if (department == null || studyYear !in 1..4) return@LaunchedEffect
        val year = requireNotNull(studyYear)
        loading = true
        failed = false
        if (papers == null) papers = cache.read(department, year)
        try {
            val loaded = loadArchive(department, year)
            if (loaded.isEmpty() && !papers.isNullOrEmpty()) {
                failed = true
            } else {
                papers = loaded
                if (loaded.isNotEmpty()) try {
                    cache.write(department, year, loaded)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A cache write failure must not hide a successful refresh.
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
    ResourceTopBar("Question papers", onBack, subtitle = context.label) {
        IconButton(onClick = refresh, enabled = supported && !loading,
            modifier = Modifier.semantics { contentDescription = "Refresh question papers" }) {
            RefreshGlyph(MsritianTheme.colors.action, Modifier.size(22.dp), spinning = loading)
        }
    }
    PullToRefreshBox(modifier = Modifier.weight(1f), isRefreshing = loading && papers != null, onRefresh = { if (supported && !loading) refresh() }) {
        PaperList(papers.orEmpty(), context, dockClearance, listMessage = when {
            !supported && (studyYear == null || branch == null) -> "Choose a branch and semester in Resources."
            !supported -> "The archive has no listing for this branch and year."
            loading && papers == null -> "Loading question papers…"
            failed && papers == null -> "Couldn’t load question papers. Check your connection."
            failed -> "Couldn’t refresh. Showing the last available listing."
            papers.isNullOrEmpty() -> "No question papers in this listing."
            else -> null
        }, retry = if (failed) refresh else null,
            onOpen = { opener.open(it.resourceFile()) },
            onOptions = { options = it },
            starred = { documents.documents[it.key]?.favourite == true },
            toggleStar = { paper, saved -> library.setFavourite(paper.key, saved, paper.title.resourceTitleCase(), paper.examLabel, paper.session.ifBlank { null }) },
            offline = { paper ->
                remember(paper.key, opener.busyKey, fileChange) { resourceFile(app, paper.key).isFile }
            },
            busyKey = opener.busyKey,
            feedback = {
                opener.Feedback()
                notice?.let { ResourceStatus(it) }
            },
            onArchiveWebsite = {
                runCatching { browser.openUri(if (supported) archiveUrl(requireNotNull(department), requireNotNull(studyYear)) else ARCHIVE_HOME) }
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
                if (resourceFile(app, paper.key).isFile) {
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

private fun ArchivePaper.resourceFile() = ResourceFile(key, title.resourceTitleCase(), examLabel, examSession = session.ifBlank { null })

@Composable
private fun PaperList(
    papers: List<ArchivePaper>,
    context: ResourceContext,
    dockClearance: Dp,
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
    var query by rememberSaveable { mutableStateOf("") }
    var semester by rememberSaveable(context.branch, context.year, context.semester) { mutableStateOf(context.semester) }
    var year by rememberSaveable(context.branch, context.year) { mutableStateOf<Int?>(null) }
    var type by rememberSaveable(context.branch, context.year) { mutableStateOf<PaperType?>(null) }
    val semesters = remember(papers, context.semester) {
        (papers.flatMap { it.semesters } + listOfNotNull(context.semester)).distinct().sorted()
    }
    val years = remember(papers) { papers.mapNotNull(ArchivePaper::year).distinct().sortedDescending() }
    val types = remember(papers) { papers.filter { it.tag.isNotBlank() || it.type == PaperType.SUPPLEMENTARY }
        .map(ArchivePaper::type).distinct().sorted() }
    val subjects = remember(papers) { papers.archiveSubjects() }
    val groups = remember(subjects, query, semester, year, type) {
        subjects.mapNotNull { it.matching(query, semester, year, type) }
    }
    var limit by remember(groups) { mutableIntStateOf(12) }
    val visible = groups.take(limit)
    val colors = MsritianTheme.colors
    Column(Modifier.fillMaxSize()) {
        ResourceSearch(query, { query = it }, "Search question papers",
            Modifier.padding(horizontal = 20.dp).padding(vertical = 6.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = resourceListPadding(dockClearance)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperFilter("semester", semester?.let { "Sem $it" } ?: "Semester", listOf(null) + semesters,
                        semester, { it?.let { "Semester $it" } ?: "All semesters" }) { semester = it }
                    PaperFilter("type", type?.label ?: "Exam type", listOf(null) + types, type,
                        { it?.label ?: "All exam types" }) { type = it }
                    PaperFilter("year", year?.toString() ?: "Year", listOf(null) + years, year,
                        { it?.toString() ?: "All years" }) { year = it }
                }
            }
            listMessage?.let { item { ResourceStatus(it, retry) } }
            item { feedback() }
            if (groups.isEmpty() && papers.isNotEmpty()) item { ResourceStatus("No matching papers") }
            itemsIndexed(visible, key = { _, group -> group.key }) { index, group ->
                val subject = group.title
                val entries = group.papers
                var expanded by rememberSaveable(query, semester, year, type) {
                    mutableStateOf(query.isNotBlank() || groups.firstOrNull()?.key == group.key)
                }
                val codes = remember(entries) { entries.lastCourseCode() }
                val count = if (entries.size == 1) "1 paper" else "${entries.size} papers"
                val subtitle = listOf(codes, count).filter(String::isNotBlank).joinToString(" · ")
                ResourceGroupItem(index, visible.lastIndex) {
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
                                titleStyle = MsritianTheme.typography.bodySecondary, minHeight = 48.dp,
                                startInset = 12.dp, verticalPadding = 5.dp, titleMaxLines = 1,
                                progress = busyKey == paper.key,
                                onClick = { onOpen(paper) }, onLongClick = { onOptions(paper) }, longClickLabel = "Paper options",
                                accessory = {
                                    if (offline(paper)) Icon(painterResource(R.drawable.ic_sheet_check), "Available offline",
                                        Modifier.size(18.dp), tint = colors.action)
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
            item { TextButton(onClick = onArchiveWebsite) { Text("Library website ↗") } }
        }
    }
}

@Composable
private fun <T> RowScope.PaperFilter(
    id: String, title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
) {
    val colors = MsritianTheme.colors
    var open by remember { mutableStateOf(false) }
    val active = selected != null
    val ink = if (active) colors.action else colors.textSecondary
    Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.CenterStart) {
        val shape = RoundedCornerShape(50)
        Row(Modifier.heightIn(min = 48.dp).clip(shape)
            .clickable(role = Role.Button) { open = true }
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
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
