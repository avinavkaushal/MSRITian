package dev.msritian.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
internal val resourceListSpacing = Arrangement.spacedBy(12.dp)

@Composable
internal fun ColumnScope.SyllabusDestination(context: ResourceContext, dockClearance: Dp, onBack: () -> Unit) {
    val app = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = LocalUriHandler.current
    val opener = rememberResourceOpener()
    val indexes = rememberIndexes()
    val editions = remember(context) { syllabusEditions(context.branch?.department, context.semester) }
    var editionKey by rememberSaveable(context.branch?.code, context.year) { mutableStateOf<String?>(null) }
    val item = editions.firstOrNull { it.key == editionKey } ?: editions.firstOrNull()
    var query by rememberSaveable(item?.key) { mutableStateOf("") }
    var choosingEdition by remember(context.branch?.code, context.semester) { mutableStateOf(false) }
    var options by remember(item?.key) { mutableStateOf(false) }
    var removing by remember(item?.key) { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val path = item?.let { resourceFile(app, it.key) }
    var downloaded by remember(path) { mutableStateOf(path?.isFile == true) }
    LaunchedEffect(opener.busyKey, path) { downloaded = path?.isFile == true }
    val source = item?.let {
        ResourceFile(it.key, it.title, it.semesterLabel, 1)
    }
    val courses = indexes[item?.indexId]?.pages.orEmpty()
    val matches = remember(courses, query, item, context.semester) {
        val terms = query.trim().split(Regex("\\s+"))
        courses.filter { course ->
            terms.all {
                course.code.contains(it, true) || course.title.contains(it, true)
            } || course.matches(query)
        }.filter { it.schemeSemester == null || item?.semesters?.contains(it.schemeSemester) == true }
            .sortedBy { if (it.schemeSemester == context.semester) 0 else 1 }
    }

    ResourceTopBar("Syllabus", onBack, subtitle = context.label)
    if (courses.isNotEmpty()) ResourceSearch(query, { query = it }, "Search courses",
        Modifier.padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 6.dp))
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = resourceListPadding(dockClearance)) {
        if (source != null && item != null) {
            item {
                SyllabusCoverCard(item, opener.downloading(source), { opener.open(source) }, { options = true })
            }
            item { opener.Feedback() }
            if (courses.isNotEmpty()) {
                if (matches.isEmpty()) item { ResourceStatus("No matching courses") }
                val groups = matches.groupBy(CoursePage::group)
                CourseGroup.entries.forEach { group ->
                    val entries = groups[group] ?: return@forEach
                    item(key = "course-group-${group.name}") {
                        ResourceSectionLabel(group.label, Modifier.padding(top = 10.dp, bottom = 4.dp))
                    }
                    itemsIndexed(entries, key = { index, course -> "${course.code}-${course.number}-$index" }) { index, course ->
                        val target = source.copy(page = course.number, indexedPage = true)
                        ResourceGroupItem(index, entries.lastIndex) {
                            ResourceRow(course.title.resourceTitleCase(), "${course.code} · p. ${course.number}",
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
        } else {
            item {
                ResourceStatus(if (context.branch == null || context.year == null) {
                    "Choose a branch and semester in Resources."
                } else "No verified syllabus for this branch and semester.")
            }
        }
        context.branch?.let { branch ->
            item {
                TextButton(onClick = {
                    runCatching { browser.openUri(branch.website) }.onFailure { notice = "Couldn’t open the browser." }
                }) { Text("Department website ↗") }
            }
        }
        notice?.let { item { ResourceStatus(it) } }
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
                SheetRow("Change edition", value = item?.label, onClick = { options = false; choosingEdition = true })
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
private fun SyllabusCoverCard(item: Syllabus, downloading: Boolean, open: () -> Unit, options: () -> Unit) {
    val colors = MsritianTheme.colors
    ResourceCard(Modifier.padding(bottom = 12.dp)) {
        Box(Modifier.fillMaxWidth().height(124.dp).clipToBounds()
            .combinedClickable(role = Role.Button, enabled = !downloading, onClick = open,
                onLongClick = options, onLongClickLabel = "Syllabus options")) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Scheme & syllabus", color = colors.textPrimary, fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.semesterLabel, color = colors.textSecondary, style = MsritianTheme.typography.caption,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.label, color = colors.textSecondary, style = MsritianTheme.typography.caption,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Canvas(Modifier.width(108.dp).fillMaxHeight().clipToBounds()) {
                    val page = Size(41.dp.toPx(), 78.dp.toPx())
                    val corner = CornerRadius(4.dp.toPx())
                    listOf(-14f, -2f, 11f).forEachIndexed { index, rotation ->
                        val origin = Offset((12 + index * 19).dp.toPx(), size.height * .55f)
                        rotate(rotation, origin + Offset(page.width / 2f, page.height / 2f)) {
                            drawRoundRect(colors.control, origin, page, corner)
                            drawRoundRect(colors.cardBorder, origin, page, corner, style = Stroke(1.dp.toPx()))
                            repeat(3) { line ->
                                val y = origin.y + (13 + line * 7).dp.toPx()
                                drawLine(colors.textSecondary.copy(alpha = .42f), Offset(origin.x + 8.dp.toPx(), y),
                                    Offset(origin.x + (31 - line * 3).dp.toPx(), y), 1.dp.toPx())
                            }
                        }
                    }
                }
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
    confirmButton = { TextButton(onClick = onRemove) { Text("Remove", color = MsritianTheme.colors.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
)

@Composable
internal fun OfflinePdfIcon() {
    Icon(painterResource(R.drawable.ic_pdf_download), "Available offline",
        Modifier.size(18.dp), tint = MsritianTheme.colors.textSecondary)
}

@Composable
internal fun ResourceStar(saved: Boolean, title: String, onChange: (Boolean) -> Unit) {
    IconToggleButton(checked = saved, onCheckedChange = onChange) {
        Icon(painterResource(if (saved) R.drawable.ic_resource_star_filled else R.drawable.ic_resource_star),
            if (saved) "Remove $title from Favourites" else "Add $title to Favourites", Modifier.size(21.dp),
            tint = if (saved) MsritianTheme.colors.accent else MsritianTheme.colors.textSecondary)
    }
}

internal fun String.resourceTitleCase(): String {
    val withoutConnectors = replace(Regex("""\b(and|of|in|for|the|to|with)\b"""), "")
    if (none(Char::isLetter) || withoutConnectors.any(Char::isLowerCase)) return this
    return replace(Regex("[A-Z]+")) { upper ->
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
