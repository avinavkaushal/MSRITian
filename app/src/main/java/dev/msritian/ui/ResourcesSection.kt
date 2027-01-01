package dev.msritian.ui

import androidx.compose.ui.input.pointer.pointerInput

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.Profile
import dev.msritian.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

internal enum class ResourceDestination(val title: String, val icon: Int) {
    SYLLABUS("Syllabus", R.drawable.ic_pdf_contents),
    PAPERS("Question papers", R.drawable.ic_resource_papers),
    SAVED("Favourites", R.drawable.ic_resource_star),
}

internal class ResourceSelection(val profile: ResourceContext, val store: ResourceContextStore) {
    var value by mutableStateOf(store.resolve(profile))
        private set

    fun update(value: ResourceContext) {
        this.value = value
        store.saveMissing(profile, value)
    }

    fun reset() {
        store.reset()
        value = profile
    }
}

@Composable
internal fun rememberResourceSelection(profile: Profile?, accountId: String?): ResourceSelection {
    val context = LocalContext.current
    val defaults = profileResourceContext(profile)
    return remember(context, accountId, defaults) {
        ResourceSelection(defaults, ResourceContextStore(context, accountId))
    }
}

@Composable
internal fun ResourcesSection(
    selection: ResourceSelection,
    openDestination: (ResourceDestination) -> Unit,
    visible: Boolean,
    session: ResourceLibrarySession,
) {
    val library = session.library
    val documents by session.documents
    val removals = rememberSavedRemovals()
    val pending by removals.state.collectAsState()
    val opener = rememberResourceOpener()
    var choosingContext by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(selection, visible) {
        if (visible && !selection.value.ready && !selection.store.asked) {
            selection.store.markAsked()
            choosingContext = true
        }
    }
    if (visible && choosingContext) ResourceContextSheet(selection) { choosingContext = false }
    Column {
        val colors = MsritianTheme.colors
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp).testTag("resources_context"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(selection.value.label, Modifier.weight(1f),
                style = MsritianTheme.typography.captionMedium, color = colors.textSecondary)
            TextButton(
                onClick = { choosingContext = true },
                modifier = Modifier.semantics { contentDescription = "Change branch and semester" },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = colors.accentText,
                ),
            ) { Text("Change") }
        }
        ResourceCard(Modifier.tourAnchor(QuickTourStep.RESOURCES)) {
            val iconSize = 19.dp
            ResourceDestination.entries.forEachIndexed { index, entry ->
                if (index > 0) HairlineDivider(startIndent = 16.dp + iconSize + 10.dp)
                ResourceRow(entry.title, chevron = true, leading = {
                    Icon(painterResource(entry.icon), null, Modifier.size(iconSize), tint = colors.textSecondary)
                }, onClick = { openDestination(entry) })
            }
        }
    }
    opener.Feedback()
    val recent = documents.recentDocuments.filter {
        !isImportedPdfKey(it.key) || (it.key !in pending.hidden && library.isAvailable(it.key))
    }.take(3)
    if (LocalTour.current == null && recent.isNotEmpty()) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ResourceSectionLabel("Recent files", Modifier.weight(1f))
                TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { clearing = true }) { Text("Clear") }
            }
            ResourceCard {
                recent.forEachIndexed { index, document ->
                    if (index > 0) SheetDivider()
                    val file = document.resourceFile(document.recent?.page)
                    ResourceRow(document.title, document.recentLabel(), chevron = true, minHeight = 52.dp,
                        titleStyle = MsritianTheme.typography.bodySecondary, verticalPadding = 5.dp,
                        onClick = { opener.open(file) }, progress = opener.busyKey == document.key)
                }
            }
        }
    }
    if (clearing) AppAlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text("Clear recent files?") },
        text = { Text("Your saved files and bookmarks will remain available.") },
        confirmButton = {
            DialogAction(destructive = true, onClick = { library.clearRecents(); clearing = false }) { Text("Clear") }
        },
        dismissButton = { DialogAction(onClick = { clearing = false }) { Text("Cancel") } },
    )
    opener.Reader()
}

@Composable
internal fun ResourceDestinationScreen(
    destination: ResourceDestination,
    resourceScroll: androidx.compose.foundation.lazy.LazyListState,
    selection: ResourceSelection,
    librarySession: ResourceLibrarySession,
    preparing: Boolean,
    offscreen: () -> Boolean,
    topInset: Dp,
    bottomInset: Dp,
    query: String = "",
    saved: SavedResourcesUi,
    onBack: () -> Unit,
    enrollment: ArchiveEnrollment,
    emptyMotion: PlannerEmptyMotion = remember { PlannerEmptyMotion() },
) {
    // Keep the scroll viewport behind the glass. The lists reserve dock clearance at their end.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var choosingContext by rememberSaveable(destination) { mutableStateOf(false) }
    // Keep the picker open while the last selection replaces the empty page with results.
    if (choosingContext) ResourceContextSheet(selection) { choosingContext = false }
    val browse = remember(destination, selection.value) { selection.value.canBrowse(destination) }
    CompositionLocalProvider(LocalResourceQuery provides query) {
    Column(Modifier.fillMaxSize()
        .pointerInput(focus) {
            awaitPointerEventScope {
                while (true) if (awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    .changes.any { it.pressed && !it.previousPressed }) focus.clearFocus()
            }
        }
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        if (!browse) {
            ResourceSetup(destination, selection.value, topInset + headerHeight(selection.value.headerSubtitle != null),
                bottomInset, emptyMotion) { choosingContext = true }
        } else when (destination) {
            ResourceDestination.SYLLABUS -> SyllabusDestination(selection.value, bottomInset, onBack, emptyMotion, resourceScroll, topInset, offscreen)
            ResourceDestination.PAPERS -> key(selection.value, enrollment) {
                PapersDestination(selection.value, enrollment, bottomInset, onBack, librarySession, resourceScroll, topInset, preparing)
            }
            ResourceDestination.SAVED -> FavouritesDestination(saved, bottomInset, onBack, emptyMotion, resourceScroll, topInset)
        }
    }
    }
}

@Composable
internal fun ResourceTopBar(
    title: String, onBack: () -> Unit, subtitle: String? = null,
    parent: String? = null,
    action: @Composable RowScope.() -> Unit = {},
) {
    val previous = parent ?: AcademicsSection.RESOURCES.label
    Box(Modifier.padding(horizontal = 20.dp)) {
        DetailPageHeader(previous, title, if (parent == null) "Back" else "Back to $previous",
            onBack, subtitle, action = action)
    }
}

@Composable
private fun ResourceContextSheet(selection: ResourceSelection, dismiss: () -> Unit) {
    val current = selection.value
    var branchPicker by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val profileBranch = selection.profile.branch
    GroupedSheet(
        title = "Branch & semester", dismiss = { if (branchPicker) branchPicker = false else dismiss() },
        fullHeight = branchPicker,
        trailingDismiss = true,
        page = if (branchPicker) SheetPage("Branch", { branchPicker = false }, scrollContent = false) {
            ResourceSearch(query, { query = it }, "Search branches")
            fun select(branch: ResourceBranch) {
                selection.update(current.withBranch(branch))
                branchPicker = false
            }
            if (profileBranch != null) {
                SheetGroup {
                    SheetChoiceRow("My branch", profileBranch.name, current.branch == profileBranch) { select(profileBranch) }
                }
            }
            val matches = resourceBranches.sortedBy { it.name }.filter { branch ->
                query.trim().split(Regex("""\s+""")).all { term ->
                    (listOf(branch.code, branch.name) + branch.aliases).any { it.contains(term, true) }
                }
            }
            val motion = remember { PlannerEmptyMotion() }
            if (matches.isEmpty()) Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                AcademicEmptyState("No matching branches", "Try a branch name or code.",
                    "empty_branch_search", motion, R.drawable.empty_papers)
            }
            else Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SheetGroup {
                    matches.forEachIndexed { index, branch ->
                        if (index > 0) SheetDivider()
                        SheetChoiceRow(branch.name, branch.code, current.branch == branch) { select(branch) }
                    }
                }
            }
        } else null,
    ) {
        val semesters = (1..((current.branch?.years ?: 5) * 2)).toList()
        SheetGroup {
            SheetRow("Branch", value = current.branch?.code ?: "Choose", onClick = {
                query = ""
                branchPicker = true
            })
            SheetDivider()
            SheetMenu("Semester", current.semester?.toString() ?: "Choose", true, semesters.map(Int::toString),
                semesters.indexOf(current.semester)) { selection.update(current.copy(semester = semesters[it])) }
        }
        SheetGroup {
            SheetRow("Reset to my profile", action = true, onClick = selection::reset, trailing = {})
        }
    }
}

@Composable
internal fun ResourceSearch(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    SheetGroup(modifier) { SheetField(query, { onChange(it.take(120)) }, hint) }
}

@Composable
internal fun ResourceSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp, vertical = 2.dp).semantics { heading() },
        style = MsritianTheme.typography.captionMedium, color = MsritianTheme.colors.textSecondary)
}

@Composable
internal fun ResourceStatus(text: String, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(text, color = MsritianTheme.colors.textSecondary, style = MsritianTheme.typography.bodySecondary)
        if (retry != null) TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = retry) { Text("Retry") }
    }
}

@Composable
internal fun ResourceRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    chevron: Boolean = false,
    progress: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    accessory: (@Composable RowScope.() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    indication: (@Composable () -> Unit)? = null,
    minHeight: Dp = 56.dp,
    startInset: Dp = 16.dp,
    verticalPadding: Dp = 8.dp,
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    mutedTitle: Boolean = false,
    titleMaxLines: Int = 2,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = minHeight), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = minHeight).combinedClickable(
                enabled = !progress, role = Role.Button, onClick = tactileClick(onClick),
                onLongClick = onLongClick, onLongClickLabel = longClickLabel,
            ).padding(start = startInset, end = if (accessory == null) 16.dp else 4.dp, top = verticalPadding, bottom = verticalPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.invoke()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis,
                        style = titleStyle, color = if (mutedTitle) colors.textSecondary else colors.textPrimary)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MsritianTheme.typography.caption, color = colors.textSecondary)
                }
                indication?.invoke()
                if (chevron) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(14.dp), colors.textSecondary)
            }
            accessory?.invoke(this)
        }
        if (progress) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Downloading PDF" })
    }
}

@Composable
internal fun ResourceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MsritianTheme.colors
    GroupedListCard(modifier, border = colors.cardStroke ?: BorderStroke(.5.dp, colors.divider.copy(alpha = .4f)),
        content = content)
}

@Composable
internal fun ResourceGroupItem(
    index: Int,
    lastIndex: Int,
    modifier: Modifier = Modifier,
    fill: androidx.compose.ui.graphics.Color = MsritianTheme.colors.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val first = index == 0
    val last = index == lastIndex
    val top = if (first) 14.dp else 0.dp
    val bottom = if (last) 14.dp else 0.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val colors = MsritianTheme.colors
    val rim = if (colors.isDark) colors.cardBorder else colors.divider.copy(alpha = .4f)
    Column(modifier.fillMaxWidth().clip(shape).background(fill).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = if (colors.isDark) 2.dp.toPx() else 1.dp.toPx()
        onDrawWithContent {
            drawContent()
            clipRect(top = if (first) 0f else stroke / 2, bottom = size.height - if (last) 0f else stroke / 2) {
                drawOutline(outline, rim, style = Stroke(stroke))
            }
        }
    }) {
        if (!first) SheetDivider()
        content()
    }
}

private fun LibraryDocument.recentLabel(): String = when {
    catalogue.any { it.key == key } -> listOfNotNull("Syllabus", recent?.page?.let { "Page $it" }).joinToString(" · ")
    archiveId(key) != null -> listOfNotNull("Question paper", examSession
        ?: subtitle.substringBefore(" · ").takeIf { Regex("""\b(?:19|20)\d{2}\b""").containsMatchIn(it) })
        .joinToString(" · ")
    else -> "Imported PDF"
}

internal data class ResourceFile(
    val key: String, val title: String, val subtitle: String, val page: Int? = null,
    val indexedPage: Boolean = false, val examSession: String? = null,
    val archiveFormat: ArchiveFormat? = null,
)
internal fun LibraryDocument.resourceFile(page: Int? = null) =
    ResourceFile(key, title, subtitle, page, examSession = examSession, archiveFormat = archiveFormat)
internal fun ResourceFile.opensInDrive(context: Context): Boolean = archiveViewUrl(key) != null &&
    (archiveFormat?.external ?: (page == null && !resourceFile(context, key).isFile))

internal fun resourceFile(context: Context, key: String) = File(context.filesDir, "syllabus/$key.pdf")

private val readerSaver = listSaver<MutableState<ResourceFile?>, Any>(
    save = { state -> state.value?.let { listOf(it.key, it.title, it.subtitle, it.page ?: 0, it.indexedPage, it.examSession.orEmpty()) }.orEmpty() },
    restore = { values -> mutableStateOf(if (values.isEmpty()) null else ResourceFile(
        values[0] as String, values[1] as String, values[2] as String, (values[3] as Int).takeIf { it > 0 }, values.getOrNull(4) == true,
        (values.getOrNull(5) as? String)?.ifBlank { null },
    )) },
)

@Composable
internal fun rememberResourceOpener(): ResourceOpener {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = rememberSaveable(saver = readerSaver) { mutableStateOf<ResourceFile?>(null) }
    val uriHandler = LocalUriHandler.current
    return remember(context, scope, reader, uriHandler) { ResourceOpener(context, scope, reader, uriHandler::openUri) }
}

internal class ResourceOpener(
    private val context: Context,
    private val scope: CoroutineScope,
    private val reader: MutableState<ResourceFile?>,
    private val openUri: (String) -> Unit,
) {
    private var downloading by mutableStateOf<ResourceFile?>(null)
    val busyKey get() = downloading?.key
    fun downloading(source: ResourceFile) = downloading == source
    private var failed by mutableStateOf<ResourceFile?>(null)
    private var message by mutableStateOf<String?>(null)

    fun open(source: ResourceFile, refresh: Boolean = false) {
        if (busyKey != null) return
        val file = resourceFile(context, source.key)
        failed = null
        message = null
        val drive = archiveViewUrl(source.key)
        if (drive != null && source.opensInDrive(context)) {
            openDrive(source, drive)
            return
        }
        if (file.isFile && !refresh) {
            reader.value = source
            return
        }
        val syllabus = catalogue.firstOrNull { it.key == source.key }
        if (syllabus == null && drive == null) {
            message = "This PDF is no longer on this device."
            return
        }
        downloading = source
        scope.launch {
            try {
                if (syllabus == null) downloadArchivePdf(context.filesDir, source.key)
                else syllabus.saveTo(file) { resetResourcePages(context, source.key) }
                reader.value = source
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = source
                message = if (refresh && file.isFile) "Refresh failed. The offline copy is still available."
                    else "Couldn’t download this PDF. Check your connection and try again."
            } finally {
                downloading = null
            }
        }
    }

    private fun openDrive(source: ResourceFile, url: String) {
        try {
            openUri(url)
        } catch (_: Exception) {
            failed = source
            message = "Couldn’t open Google Drive. Check that a browser or Drive app is available."
        }
    }

    @Composable
    fun Feedback() {
        val text = message ?: return
        val retry = failed?.let { file -> { open(file, refresh = resourceFile(context, file.key).isFile) } }
        ResourceStatus(text, retry)
    }

    @Composable
    fun Reader() {
        val source = reader.value ?: return
        val file = resourceFile(context, source.key)
        val syllabus = catalogue.firstOrNull { it.key == source.key }
        if (syllabus == null) ResourceReader(file, source.key, source.title, source.subtitle, source.page, source.examSession) { reader.value = null }
        else SyllabusReader(file, syllabus, source.page, resumePage = source.page != null && !source.indexedPage) { reader.value = null }
    }
}
