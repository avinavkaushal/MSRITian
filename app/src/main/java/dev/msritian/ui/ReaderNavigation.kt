package dev.msritian.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.resources.CoursePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ReaderTab(val label: String) {
    Contents("Contents"),
    Pages("Pages"),
    Bookmarks("Bookmarks"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderNavigation(
    file: File,
    page: Int,
    count: Int,
    courses: List<CoursePage>,
    bookmarks: Set<Int>,
    close: () -> Unit,
    select: (Int) -> Unit,
) {
    val colors = MsritianTheme.colors
    val tabs = remember(courses.isEmpty()) {
        if (courses.isEmpty()) listOf(ReaderTab.Pages, ReaderTab.Bookmarks) else ReaderTab.entries
    }
    var tab by rememberSaveable { mutableStateOf(ReaderTab.Pages) }
    var query by rememberSaveable { mutableStateOf("") }
    val emptyMotion = remember { PlannerEmptyMotion() }
    val safeCount = count.coerceAtLeast(0)
    val safePage = if (safeCount > 0) page.coerceIn(1, safeCount) else 1
    val gridState = rememberLazyGridState(safePage - 1)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val contentsState = androidx.compose.foundation.lazy.rememberLazyListState()
    val bookmarksState = androidx.compose.foundation.lazy.rememberLazyListState()
    val atTop by remember(tab) { derivedStateOf {
        when (tab) {
            ReaderTab.Pages -> !gridState.canScrollBackward
            ReaderTab.Contents -> !contentsState.canScrollBackward
            ReaderTab.Bookmarks -> !bookmarksState.canScrollBackward
        }
    } }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val top = WindowInsets.safeDrawing.getTop(density)
    val fullHeight = with(density) { (LocalWindowInfo.current.containerSize.height - top).coerceAtLeast(1).toDp() }
    AppBottomSheet(onDismissRequest = close, sheetState = state,
        modifier = Modifier.heightIn(max = fullHeight),
        sheetGesturesEnabled = atTop,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        dragHandle = {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(32.dp), contentAlignment = Alignment.Center) {
                val expanded = state.currentValue == SheetValue.Expanded
                androidx.compose.foundation.layout.Box(
                    Modifier.size(72.dp, 32.dp).clickable(role = Role.Button) {
                        scope.launch { if (expanded) state.partialExpand() else state.expand() }
                    }.semantics { contentDescription = if (expanded) "Half-height navigation" else "Expand navigation" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp, 4.dp).background(colors.textSecondary.copy(alpha = .55f), RoundedCornerShape(2.dp)))
                }
            }
        }) {
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        fun jumpTo(number: Int) {
            focus.clearFocus()
            keyboard?.hide()
            scope.launch {
                // Apply the jump after the keyboard and navigation sheet have left the reader.
                state.hide()
                select(number)
            }
        }
        SearchFocusArea { dismissFocus ->
        Column(dismissFocus.fillMaxWidth().fillMaxHeight().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Document navigation", Modifier.weight(1f).semantics { heading() },
                    style = MsritianTheme.typography.headline)
                ReaderIcon(R.drawable.ic_pdf_close, "Close navigation", action = close)
            }
            SegmentedControl(tabs, tab, { tab = it }, { it.label },
                modifier = Modifier.padding(horizontal = 16.dp), fitLabels = true)
            when (tab) {
                ReaderTab.Pages -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 88.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(safeCount) { index ->
                        PageThumbnail(file, index, selected = safePage == index + 1) { jumpTo(index + 1) }
                    }
                }
                ReaderTab.Contents -> {
                    val term = query.trim()
                    val matches = remember(courses, term) {
                        courses.filter {
                            it.title.contains(term, ignoreCase = true) ||
                                it.code.contains(term, ignoreCase = true) || it.matches(term)
                        }
                    }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ResourceSearch(query, { query = it }, "Course name or code")
                    }
                    LazyColumn(Modifier.weight(1f), state = contentsState, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        if (matches.isEmpty()) item { EmptyCourseSearch(emptyMotion) }
                        items(matches) { course ->
                            ResourceRow(course.title, "${course.code} · Page ${course.number}", chevron = true) {
                                jumpTo(course.number)
                            }
                        }
                    }
                }
                ReaderTab.Bookmarks -> LazyColumn(Modifier.weight(1f), state = bookmarksState, contentPadding = PaddingValues(12.dp)) {
                    val pages = bookmarks.filter { it in 1..safeCount }.sorted()
                    if (pages.isEmpty()) item {
                        AcademicEmptyState("No bookmarks yet", "Tap the bookmark icon to save a page here.",
                            "reader_empty_bookmarks", emptyMotion, R.drawable.empty_bookmark)
                    }
                    items(pages, key = { it }) { bookmarked ->
                        ResourceRow("Page $bookmarked", chevron = true, leading = {
                            Icon(painterResource(R.drawable.ic_pdf_bookmark_filled), null, tint = colors.accentText)
                        }) { jumpTo(bookmarked) }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun PageThumbnail(file: File, index: Int, selected: Boolean, select: () -> Unit) {
    val colors = MsritianTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val bitmap by produceState<Bitmap?>(null, file, index) {
        value = withContext(Dispatchers.IO) { renderPdfThumbnail(file, index) }
    }
    Column(
        Modifier.clip(shape)
            .background(if (selected) colors.accentContainer else colors.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.accent else colors.cardBorder, shape)
            .selectable(selected, role = Role.Button, onClick = select)
            .semantics { if (selected) stateDescription = "Current page" }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(.76f), contentAlignment = Alignment.Center) {
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        }
        Text("Page ${index + 1}", color = colors.textPrimary, style = MaterialTheme.typography.labelMedium)
    }
}
