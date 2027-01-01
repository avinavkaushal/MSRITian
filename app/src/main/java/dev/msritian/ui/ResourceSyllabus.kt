package dev.msritian.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import dev.msritian.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun resourceListPadding(dockClearance: Dp) =
    PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp + dockClearance)
private val syllabusCoverHeight = 124.dp
private val syllabusArtWidth = 100.dp
private val syllabusArtHeight = 65.dp
private val syllabusCompactArtWidth = 76.dp
private val syllabusCompactArtHeight = 50.dp
internal val resourceListSpacing = Arrangement.spacedBy(12.dp)

internal fun syllabusCoverCompact(cardWidth: Dp, fontScale: Float): Boolean =
    fontScale >= 1.4f || cardWidth < 300.dp

internal fun syllabusNoMatchesSpace(
    viewportHeight: Dp,
    clearance: Dp,
    dockClearance: Dp,
    bottomPadding: Dp,
    coverHeight: Dp,
): Dp = (viewportHeight - clearance - dockClearance - bottomPadding - coverHeight).coerceAtLeast(0.dp)

@Composable
internal fun ColumnScope.SyllabusDestination(
    context: ResourceContext,
    dockClearance: Dp,
    onBack: () -> Unit,
    emptyMotion: PlannerEmptyMotion = remember { PlannerEmptyMotion() },
    scroll: androidx.compose.foundation.lazy.LazyListState? = null,
    inset: Dp = 0.dp,
    offscreen: () -> Boolean = { false },
) {
    val app = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = LocalUriHandler.current
    val opener = rememberResourceOpener()
    val indexes = rememberIndexes()
    val editions = remember(context) { syllabusEditions(context.branch?.department, context.semester) }
    var editionKey by rememberSaveable(context.branch?.code, context.year) { mutableStateOf<String?>(null) }
    val item = editions.firstOrNull { it.key == editionKey } ?: editions.firstOrNull()
    val query = LocalResourceQuery.current
    var choosingEdition by remember(context.branch?.code, context.semester) { mutableStateOf(false) }
    var options by remember(item?.key) { mutableStateOf(false) }
    var removing by remember(item?.key) { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val path = item?.let { resourceFile(app, it.key) }
    var downloaded by remember(path) { mutableStateOf(false) }
    LaunchedEffect(opener.busyKey, path) {
        downloaded = withContext(Dispatchers.IO) { path?.isFile == true }
    }
    val source = item?.let {
        ResourceFile(it.key, it.title, it.semesterLabel, 1)
    }
    val courses = indexes[item?.indexId]?.pages.orEmpty()
    val groups = remember(courses, query, item, context.semester) {
        val terms = if (query.isBlank()) emptyList() else query.trim().split(Regex("\\s+"))
        courses.filter { course ->
            terms.all {
                course.code.contains(it, true) || course.title.contains(it, true)
            } || course.matches(query)
        }.filter { it.schemeSemester == null || item?.semesters?.contains(it.schemeSemester) == true }
            .sortedBy { if (it.schemeSemester == context.semester) 0 else 1 }
            .groupBy(CoursePage::group)
    }

    if (scroll == null) ResourceTopBar("Syllabus", onBack, subtitle = context.label, parent = AcademicsSection.RESOURCES.label)
    val clearance = if (scroll == null) 16.dp else inset + headerHeight(withSubtitle = true) + 8.dp
    val coverOnly = scroll != null && stageDetail(scroll, offscreen)
    val list = scroll ?: androidx.compose.foundation.lazy.rememberLazyListState()
    val noMatches = !coverOnly && courses.isNotEmpty() && groups.isEmpty()
    LaunchedEffect(noMatches, query) { if (noMatches) list.scrollToItem(0) }
    val density = LocalDensity.current
    var coverHeight by remember(item?.key, density) { mutableStateOf(syllabusCoverHeight) }
    var actionHeight by remember(density, context.branch?.code) { mutableStateOf(53.dp) }
    val website: @Composable () -> Unit = {
        context.branch?.let { branch ->
            TextButton(
                modifier = Modifier.onSizeChanged { size ->
                    val measured = with(density) { size.height.toDp() }
                    if (measured > 0.dp && measured != actionHeight) actionHeight = measured
                },
                colors = accentButtonColors(),
                onClick = {
                    runCatching { browser.openUri(branch.website) }.onFailure { notice = "Couldn’t open the browser." }
                },
            ) { Text("Department website ↗") }
        }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val available = syllabusNoMatchesSpace(maxHeight, clearance, dockClearance, 24.dp, coverHeight)
        LazyColumn(Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = clearance, bottom = 24.dp + dockClearance)) {
            if (source != null) {
                item {
                    SyllabusCoverCard(
                        item = item,
                        downloading = opener.downloading(source),
                        open = { opener.open(source) },
                        options = { options = true },
                        emptyMotion = emptyMotion,
                        onMeasuredHeight = { px ->
                            val measured = with(density) { px.toDp() }
                            if (measured > 0.dp && measured != coverHeight) coverHeight = measured
                        },
                    )
                }
                if (coverOnly) return@LazyColumn
                item { opener.Feedback() }
                if (courses.isNotEmpty()) {
                    if (noMatches) item(key = "syllabus_empty") {
                        SearchNoMatches("No matching courses", "Try a different course name or code.",
                            "syllabus", emptyMotion, available, actionHeight, website)
                    }
                    CourseGroup.entries.forEach { group ->
                        val entries = groups[group] ?: return@forEach
                        item(key = "course-group-${group.name}") {
                            ResourceSectionLabel(group.label, Modifier.padding(top = 14.dp, bottom = 6.dp))
                        }
                        itemsIndexed(entries, key = { index, course -> "${course.code}-${course.number}-$index" }) { index, course ->
                            val target = source.copy(page = course.number, indexedPage = true)
                            ResourceGroupItem(index, entries.lastIndex) {
                                ResourceRow(remember(course.title) { course.title.resourceTitleCase() }, "${course.code} · p. ${course.number}",
                                    progress = opener.downloading(target), onClick = { opener.open(target) })
                            }
                        }
                        if (group == CourseGroup.UNCLASSIFIED) item {
                            ResourceStatus("These courses have no verified category in this edition’s scheme.")
                        }
                    }
                } else {
                    item { ResourceStatus("Course pages aren’t indexed for this PDF.") }
                }
            }
            if (!noMatches) item { website() }
            notice?.let { item { ResourceStatus(it) } }
        }
    }
    if (choosingEdition) GroupedSheet("Syllabus edition", dismiss = { choosingEdition = false }, trailingDismiss = true) {
        SheetGroup {
            editions.forEachIndexed { index, edition ->
                if (index > 0) SheetDivider()
                val subtitle = listOf(edition.semesterLabel, if (!edition.current) "Earlier listing" else null,
                    edition.pageCount?.let { "$it pages" }).filterNotNull().joinToString(" · ")
                SheetChoiceRow(edition.label, subtitle, edition.key == item?.key) {
                    editionKey = edition.key
                    choosingEdition = false
                }
            }
        }
    }
    if (options && source != null) GroupedSheet("Syllabus options", dismiss = { options = false }) {
        SheetGroup {
            if (editions.size > 1) {
                SheetRow("Change edition", value = item.label, onClick = { options = false; choosingEdition = true })
                SheetDivider()
            }
            SheetRow(if (downloaded) "Refresh download" else "Download PDF", action = true, trailing = {},
                onClick = { options = false; opener.open(source, refresh = downloaded) })
            if (downloaded) {
                SheetDivider()
                SheetRow("Remove download", destructive = true, onClick = { options = false; removing = true })
            }
        }
    }
    if (removing && path != null) ConfirmDownloadRemoval(
        onDismiss = { removing = false },
        onRemove = {
            removing = false
            scope.launch {
                downloaded = withContext(Dispatchers.IO) { path.isFile && !path.delete() }
                if (downloaded) notice = "Couldn’t remove the download."
            }
        },
    )
    opener.Reader()
}

@Composable
private fun SyllabusCoverCard(
    item: Syllabus,
    downloading: Boolean,
    open: () -> Unit,
    options: () -> Unit,
    emptyMotion: PlannerEmptyMotion,
    onMeasuredHeight: (Int) -> Unit = {},
) {
    val colors = MsritianTheme.colors
    val drawIn = rememberVectorDrawIn("syllabus_cover_art", emptyMotion, animateCopy = false)
    ResourceCard(Modifier.onSizeChanged { onMeasuredHeight(it.height) }) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = syllabusCoverHeight).clipToBounds()
            .combinedClickable(role = Role.Button, enabled = !downloading, onClick = open,
                onLongClick = options, onLongClickLabel = "Syllabus options")) {
            val compact = syllabusCoverCompact(maxWidth, LocalDensity.current.fontScale)
            if (compact) {
                Column(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text("Scheme & syllabus", color = colors.textPrimary, fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text(item.semesterLabel, color = colors.textSecondary, style = MsritianTheme.typography.caption)
                        Text(item.label, color = colors.textSecondary, style = MsritianTheme.typography.caption)
                    }
                    Spacer(Modifier.height(6.dp))
                    VectorStrokeArt(
                        resource = R.drawable.syllabus_pages_line,
                        width = syllabusCompactArtWidth,
                        height = syllabusCompactArtHeight,
                        progress = { drawIn.ink },
                        modifier = Modifier.align(Alignment.End).padding(end = 12.dp).testTag("syllabus_cover_art"),
                    )
                }
            } else {
                Column(
                    Modifier.align(Alignment.CenterStart).fillMaxWidth()
                        .padding(start = 16.dp, end = 116.dp, top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("Scheme & syllabus", color = colors.textPrimary, fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text(item.semesterLabel, color = colors.textSecondary, style = MsritianTheme.typography.caption)
                    Text(item.label, color = colors.textSecondary, style = MsritianTheme.typography.caption)
                }
                VectorStrokeArt(
                    resource = R.drawable.syllabus_pages_line,
                    width = syllabusArtWidth,
                    height = syllabusArtHeight,
                    progress = { drawIn.ink },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp).testTag("syllabus_cover_art"),
                )
            }
            if (downloading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
        }
    }
}

@Composable
internal fun ConfirmDownloadRemoval(onDismiss: () -> Unit, onRemove: () -> Unit) = AppAlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Remove download?") },
    text = { Text("You can download this PDF again.") },
    confirmButton = { DialogAction(destructive = true, onClick = onRemove) { Text("Remove") } },
    dismissButton = { DialogAction(onClick = onDismiss) { Text("Cancel") } },
)

@Composable
internal fun OfflinePdfIcon() {
    Icon(painterResource(R.drawable.ic_pdf_download), "Available offline",
        Modifier.size(18.dp), tint = MsritianTheme.colors.textSecondary)
}

@Composable
internal fun ResourceStar(saved: Boolean, title: String, onChange: (Boolean) -> Unit) {
    IconToggleButton(checked = saved, onCheckedChange = tactileToggle(onChange)) {
        Icon(painterResource(if (saved) R.drawable.ic_resource_star_filled else R.drawable.ic_resource_star),
            if (saved) "Remove $title from Favourites" else "Add $title to Favourites", Modifier.size(21.dp),
            tint = if (saved) MsritianTheme.colors.accentText else MsritianTheme.colors.textSecondary)
    }
}

private val resourceConnectors = Regex("""\b(and|of|in|for|the|to|with)\b""")
private val resourceUppercaseWords = Regex("[A-Z]+")

internal fun String.resourceTitleCase(): String {
    val withoutConnectors = replace(resourceConnectors, "")
    if (none(Char::isLetter) || withoutConnectors.any(Char::isLowerCase)) return this
    return replace(resourceUppercaseWords) { upper ->
        val word = upper.value
        when (word) {
            "AI", "ML", "ANN", "PLC", "SCADA", "CIE", "SEE", "CAD", "VLSI", "PDF", "IoT", "IOT", "DBMS", "II", "III", "IV", "VI", "VII", "VIII", "GIT" ->
                if (word == "IOT") "IoT" else if (word == "GIT") "Git" else word
            "AND", "OF", "IN", "FOR", "THE", "TO", "WITH" ->
                if (upper.range.first == 0) word.lowercase(Locale.ROOT).replaceFirstChar(Char::titlecase) else word.lowercase(Locale.ROOT)
            else -> word.lowercase(Locale.ROOT).replaceFirstChar(Char::titlecase)
        }
    }
}
