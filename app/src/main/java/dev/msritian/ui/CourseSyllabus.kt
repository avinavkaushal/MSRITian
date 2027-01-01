package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.msritian.resources.*
import kotlinx.coroutines.*
import java.io.File

// Only immutable catalogue entries shipped in this APK. Never cache students or file status.
@Volatile private var bundledIndexes: Map<String, CourseIndex>? = null

@Composable
internal fun rememberIndexes(): Map<String, CourseIndex> {
    val assets = LocalContext.current.assets
    return produceState(bundledIndexes ?: emptyMap(), assets) {
        if (value.isNotEmpty()) return@produceState
        value = withContext(Dispatchers.IO) { assets.courseIndexes().also { bundledIndexes = it } }
    }.value
}

internal data class Destination(val item: Syllabus, val page: CoursePage)

@Composable
internal fun CoursePicker(entries: List<Destination>, dismiss: () -> Unit, select: (Destination) -> Unit) {
    var query by remember { mutableStateOf("") }
    val emptyMotion = remember { PlannerEmptyMotion() }
    val filtered = entries.filter {
        it.page.code.contains(query.trim(), true) || it.page.title.contains(query.trim(), true) ||
            it.page.matches(query)
    }
    GroupedSheet("Course syllabus", dismiss = dismiss, closeLabel = "Close") {
        ResourceSearch(query, { query = it }, "Course name or code")
        if (filtered.isEmpty()) EmptyCourseSearch(emptyMotion)
        else SheetGroup {
            filtered.forEachIndexed { index, entry ->
                if (index > 0) SheetDivider()
                ResourceRow(entry.page.title, "${entry.item.department.code} · ${entry.item.label} · ${entry.page.code} · p. ${entry.page.number}",
                    onClick = { select(entry) })
            }
        }
    }
}

@Composable
internal fun RowScope.CourseSyllabusAction(code: String, semester: Int) {
    CourseSyllabusControl(code, semester) { Spacer(Modifier.weight(1f)) }
}

// The shared header hosts the button, so registering it must not add a list row.
@Composable
internal fun CourseSyllabusControl(code: String, semester: Int, beforeButton: @Composable () -> Unit = {}) {
    val indexes = rememberIndexes()
    val context = LocalContext.current
    val matches = remember(indexes, code, semester) {
        catalogue.filter { semester in it.semesters }.flatMap { item ->
            indexes[item.indexId]?.pages.orEmpty()
                .filter { it.matches(code) && (it.schemeSemester == null || it.schemeSemester == semester) }
                .map { Destination(item, it) }
        }.distinctBy { it.item.indexId to it.page.number }
    }
    if (matches.isEmpty()) return
    var choosing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Destination?>(null) }
    var reader by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun file(item: Syllabus) = File(context.filesDir, "syllabus/${item.key}.pdf")
    fun open(entry: Destination) {
        choosing = false
        selected = entry
        failed = false
        busy = true
        scope.launch {
            try {
                val target = file(entry.item)
                if (!target.isFile) entry.item.saveTo(target)
                reader = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    val launch = { if (matches.size == 1) open(matches.single()) else choosing = true }
    val label = if (busy) "Downloading…" else "View syllabus"
    val controls = LocalPageControls.current
    if (controls != null) {
        controls.Publish(if (busy) HeaderIcon.LOADING else HeaderIcon.BOOK, label, !busy, launch)
    } else {
        beforeButton()
        TextButton(colors = accentButtonColors(), enabled = !busy, onClick = launch) { Text(label) }
    }
    if (choosing) CoursePicker(matches, { choosing = false }, ::open)
    if (failed) AppAlertDialog(onDismissRequest = { failed = false },
        title = { Text("Couldn’t download syllabus") },
        text = { Text("Check your connection or visit the department page in Resources.") },
        confirmButton = { DialogAction(onClick = { failed = false }) { Text("Close") } })
    selected?.let { entry ->
        if (reader) SyllabusReader(file(entry.item), entry.item, entry.page.number) { reader = false }
    }
}
