package dev.msritian.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberSavedRemovals(): SavedRemovals {
    val app = LocalContext.current.applicationContext
    return remember(app) { SavedRemovals.get(app) }
}

@Composable
internal fun rememberSavedResourcesUi(): SavedResourcesUi {
    val removals = rememberSavedRemovals()
    val scope = rememberCoroutineScope()
    val accessibility = LocalAccessibilityManager.current
    val undoMillis = accessibility?.calculateRecommendedTimeoutMillis(
        5000L, containsText = true, containsControls = true,
    ) ?: 5000L
    val selected = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(emptyList<String>()) }
    return remember(removals, scope, undoMillis) { SavedResourcesUi(removals, scope, undoMillis, selected) }
}

internal class SavedResourcesUi(
    val removals: SavedRemovals,
    private val scope: CoroutineScope,
    private val undoMillis: Long,
    selection: MutableState<List<String>>,
) {
    var available by mutableStateOf(emptyList<String>())
    var selected by selection
    var confirmation by mutableStateOf(emptySet<String>())
    var error by mutableStateOf<String?>(null)
        private set

    fun toggle(key: String) {
        selected = if (key in selected) selected - key else selected + key
    }

    fun remove(keys: Set<String>) {
        confirmation = emptySet()
        selected = selected.filterNot { it in keys }
        error = null
        scope.launch {
            try {
                removals.stage(keys, undoMillis)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: java.io.IOException) {
                error = "Couldn’t remove the selected files."
            }
        }
    }

    fun undo() {
        val keys = removals.state.value.pending.keys
        scope.launch {
            try {
                removals.undo(keys)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: java.io.IOException) {
                error = "Couldn’t undo the removal."
            }
        }
    }
}

private enum class SavedGroup(val label: String) {
    SYLLABUS("Syllabus"), PAPERS("Papers"), IMPORTED("Imported"),
}

private data class SavedResource(val source: ResourceFile) {
    val group get() = when {
        isImportedPdfKey(source.key) -> SavedGroup.IMPORTED
        catalogue.any { it.key == source.key } -> SavedGroup.SYLLABUS
        else -> SavedGroup.PAPERS
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavouritesDestination(
    ui: SavedResourcesUi,
    dockClearance: Dp,
    onBack: () -> Unit,
    emptyMotion: PlannerEmptyMotion = remember { PlannerEmptyMotion() },
    scroll: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    inset: Dp = 0.dp,
) {
    val app = LocalContext.current
    val store = remember(app) { PapersStore(app.filesDir) }
    val library = rememberResourceLibrary()
    val documents by library.observeState()
    val removals by ui.removals.state.collectAsState()
    val opener = rememberResourceOpener()
    val scope = rememberCoroutineScope()
    val haptics = rememberActionHaptics()
    var imports by remember { mutableStateOf<List<SavedPaper>?>(null) }
    var importBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var readingFailed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }

    LaunchedEffect(error, ui.error, readingFailed) {
        if (error != null || ui.error != null || readingFailed) {
            dev.msritian.diagnostics.AppLogs.event(app, dev.msritian.diagnostics.AppEvent.RESOURCE_ERROR)
        }
    }
    LaunchedEffect(store, revision, removals.deletedImports) {
        readingFailed = false
        try {
            imports = store.list()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readingFailed = true
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !importBusy) {
            importBusy = true
            error = null
            scope.launch {
                try {
                    val resolver = app.contentResolver
                    val name = withContext(Dispatchers.IO) {
                        runCatching {
                            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                                if (it.moveToFirst()) it.getString(0) else null
                            }
                        }.getOrNull() ?: "Imported PDF"
                    }
                    when (val result = store.add(PaperDetails.imported(name), open = {
                        checkNotNull(resolver.openInputStream(uri))
                    })) {
                        is PaperImport.Added -> {
                            imports = imports.orEmpty() + result.paper
                            revision++
                        }
                        is PaperImport.Duplicate -> error = "This PDF is already in Favourites."
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: PaperTooLarge) {
                    error = "This PDF exceeds 50 MB."
                } catch (_: Exception) {
                    error = "Couldn’t import this PDF. Choose a readable PDF and try again."
                } finally {
                    importBusy = false
                }
            }
        }
    }
    val groups = remember(documents, imports, removals) {
        val starred = documents.documents.values
            .filter { it.favourite && !isImportedPdfKey(it.key) }
            .map { SavedResource(it.resourceFile(it.recent?.page)) }
        val imported = imports.orEmpty().map { paper ->
            val subtitle = listOf(paper.details.code, paper.details.sessionLabel).filter(String::isNotBlank).joinToString(" · ")
            val recent = documents.documents[paper.key]?.recent?.page
            SavedResource(ResourceFile(paper.key, paper.details.title, subtitle, recent))
        }
        (starred + imported).filter { it.source.key !in removals.hidden }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { row: SavedResource -> row.source.title })
            .groupBy(SavedResource::group)
    }
    val keys = remember(groups) { SavedGroup.entries.flatMap { group -> groups[group].orEmpty().map { it.source.key } } }
    SideEffect { if (ui.available != keys) ui.available = keys }
    val selecting = ui.selected.isNotEmpty()
    val bookmarks = remember(documents, removals) {
        documents.pageBookmarks.filter { bookmark ->
            val key = bookmark.document.key
            !isImportedPdfKey(key) || key !in removals.hidden
        }
    }
    val noticeClearance = if (removals.pending.isNotEmpty() && !removals.retrying) 64.dp else 0.dp
    val showEmptyState = keys.isEmpty() && bookmarks.isEmpty() && imports != null && !importBusy && !readingFailed
    var addButtonBounds by remember { mutableStateOf<Rect?>(null) }

    val controls = LocalPageControls.current
    val showImportHint = showEmptyState && !LocalHeaderSyncActive.current
    fun importPdf() {
        runCatching { picker.launch(arrayOf("application/pdf")) }
            .onFailure { error = "Couldn’t open the file picker." }
    }
    if (controls != null) {
        if (!selecting) controls.Publish(HeaderIcon.ADD, "Import PDF", !importBusy, ::importPdf)
    } else ResourceTopBar(if (selecting) "${ui.selected.size} selected" else "Favourites", onBack,
        parent = AcademicsSection.RESOURCES.label) {
        if (!selecting) IconButton(onClick = ::importPdf,
            modifier = Modifier.onGloballyPositioned { addButtonBounds = it.boundsInRoot() }, enabled = !importBusy) {
            Icon(painterResource(R.drawable.ic_plan_add), "Import PDF", Modifier.size(26.dp), tint = MsritianTheme.colors.accentText)
        }
    }
    val showBookmarks = !selecting && bookmarks.isNotEmpty()
    // Header clearance (6 + 8 dp) and the label's own 2 dp give the first section 16 dp.
    val firstSectionGap = if (controls == null || importBusy || error != null || ui.error != null ||
        removals.retrying || readingFailed) 10.dp else 0.dp
    val firstGroup = if (showBookmarks) null else SavedGroup.entries.firstOrNull { it in groups }
    val top = if (controls == null) 8.dp else inset + headerHeight() + 8.dp
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(
        start = 20.dp, end = 20.dp, top = top, bottom = dockClearance + noticeClearance + 24.dp)) {
        if (showImportHint) item { BelowAddHint("import a PDF", controls?.rightBounds ?: addButtonBounds) }
        if (importBusy) item {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            ResourceStatus("Importing PDF…")
        }
        (error ?: ui.error)?.let { message -> item { ResourceStatus(message) } }
        if (removals.retrying) item { ResourceStatus("Couldn’t finish the removal. Retrying…") }
        if (readingFailed) item { ResourceStatus("Couldn’t read the saved PDFs.") { revision++ } }
        if (keys.isEmpty() && bookmarks.isEmpty() && imports == null && !readingFailed) item {
            ResourceStatus("Loading saved files…")
        }
        if (showEmptyState) item(key = "favourites-empty") {
            EmptyStateGroup(
                resource = R.drawable.empty_favourites_folder,
                title = "No favourites yet",
                subtitle = "Star a file, bookmark a page, or import a PDF.",
                motionKey = "favourites",
                bottomClearance = dockClearance + noticeClearance,
                motion = emptyMotion,
                testTag = "resources_empty_favourites",
            )
        }
        item { opener.Feedback() }
        if (showBookmarks) {
            item(key = "page-bookmarks") {
                ResourceSectionLabel("Bookmarks", Modifier.padding(top = firstSectionGap, bottom = 5.dp))
            }
            itemsIndexed(bookmarks, key = { _, bookmark -> "bookmark-${bookmark.document.key}-${bookmark.page}" }) { index, bookmark ->
                val document = bookmark.document
                val source = document.resourceFile(bookmark.page)
                ResourceGroupItem(index, bookmarks.lastIndex) {
                    ResourceRow(document.title, "Page ${bookmark.page}", chevron = true,
                        modifier = Modifier.testTag("pdf_bookmark_${document.key}_${bookmark.page}"),
                        progress = opener.downloading(source), onClick = { opener.open(source) })
                }
            }
        }
        SavedGroup.entries.forEach { group ->
            val entries = groups[group] ?: return@forEach
            item(key = "saved-${group.name}") {
                ResourceSectionLabel(group.label, Modifier.padding(
                    top = if (group == firstGroup) firstSectionGap else 10.dp, bottom = 5.dp))
            }
            itemsIndexed(entries, key = { _, row -> row.source.key }) { index, row ->
                val source = row.source
                val checked = source.key in ui.selected
                val onRemove = {
                    if (row.group == SavedGroup.IMPORTED) ui.confirmation = setOf(source.key)
                    else ui.remove(setOf(source.key))
                }
                val onSelect = { ui.toggle(source.key) }
                val swipe = rememberSwipeToDismissBoxState()
                val top = if (index == 0) 14.dp else 0.dp
                val bottom = if (index == entries.lastIndex) 14.dp else 0.dp
                SwipeToDismissBox(swipe, enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = !selecting,
                    onDismiss = {
                        if (!selecting) onRemove()
                        scope.launch { swipe.reset() }
                    },
                    modifier = Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)),
                    backgroundContent = {
                        val revealing = swipe.dismissDirection != SwipeToDismissBoxValue.Settled
                        val fill = if (revealing) MsritianTheme.colors.error else MsritianTheme.colors.surface
                        Box(Modifier.fillMaxSize().background(fill), contentAlignment = Alignment.CenterEnd) {
                            if (revealing) Text("Remove", Modifier.padding(end = 16.dp),
                                color = MaterialTheme.colorScheme.onError)
                        }
                    },
                ) {
                    val fill = if (checked) androidx.compose.ui.graphics.lerp(MsritianTheme.colors.surface,
                        MsritianTheme.colors.accentContainer, .45f) else MsritianTheme.colors.surface
                    ResourceGroupItem(index, entries.lastIndex, fill = fill) {
                        val subtitle = if (source.opensInDrive(app)) {
                            listOf("${source.archiveFormat?.label ?: "Google Drive"} ↗", source.subtitle)
                                .filter(String::isNotBlank).joinToString(" · ")
                        } else source.subtitle
                        ResourceRow(source.title, subtitle, progress = opener.busyKey == source.key,
                            modifier = Modifier.testTag("saved_pdf_${source.key}").semantics {
                                if (selecting) selected = checked
                                else customActions = listOf(
                                    CustomAccessibilityAction("Select") { haptics.trigger(ActionHapticKind.SELECTION); onSelect(); true },
                                    CustomAccessibilityAction("Remove from Favourites") { onRemove(); true },
                                )
                            },
                            chevron = !selecting, onLongClick = onSelect, longClickLabel = "Select",
                            indication = if (selecting) ({
                                Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(24.dp))
                            }) else null,
                            onClick = { if (selecting) onSelect() else opener.open(source) })
                    }
                }
            }
        }
    }
    val confirmation = ui.confirmation
    if (confirmation.isNotEmpty()) {
        val includesImports = confirmation.any(::isImportedPdfKey)
        AppAlertDialog(
            onDismissRequest = { ui.confirmation = emptySet() },
            title = { Text(if (confirmation.size == 1 && includesImports) "Remove imported PDF?"
                else "Remove ${confirmation.size} from Favourites?") },
            text = {
                Text(if (includesImports) "Imported copies are deleted after the Undo window."
                    else "Offline copies and bookmarks stay on this device.")
            },
            dismissButton = { TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { ui.confirmation = emptySet() }) { Text("Cancel") } },
            confirmButton = {
                TertiaryButton(onClick = { ui.remove(confirmation) }, hapticEnabled = true) {
                    Text(if (confirmation.size == 1) "Remove" else "Delete", color = MsritianTheme.colors.error)
                }
            },
        )
    }
    opener.Reader()
}
