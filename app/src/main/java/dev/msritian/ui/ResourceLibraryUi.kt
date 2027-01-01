package dev.msritian.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.msritian.resources.LibraryDocument
import dev.msritian.resources.ResourceLibrary
import dev.msritian.resources.ResourceLibraryState
import kotlinx.coroutines.delay

@Composable
internal fun ResourceLibrary.rememberReaderDocument(
    key: String,
    title: String,
    subtitle: String,
    page: Int,
    pageCount: Int,
    examSession: String?,
): LibraryDocument? {
    val state by observeState()
    val latestPage by rememberUpdatedState(page)

    DisposableEffect(this, key, title, subtitle, pageCount, examSession) {
        open(key, title, subtitle, page, pageCount, examSession)
        onDispose { savePage(key, latestPage) }
    }
    LaunchedEffect(this, key, page) {
        delay(250)
        savePage(key, page)
    }

    return state.documents[key]
}

@Composable
internal fun rememberResourceLibrary(): ResourceLibrary {
    val context = LocalContext.current.applicationContext
    return remember(context) { ResourceLibrary(context) }
}

@Composable
internal fun ResourceLibrary.observeState() =
    remember(this) { observe() }.collectAsState(initial = remember(this) { snapshot() })

// The Resources parent stays mounted behind its details. Use its existing snapshot
// and preference listener instead of reading and parsing the library again on entry.
internal class ResourceLibrarySession(val library: ResourceLibrary, val documents: State<ResourceLibraryState>)

@Composable
internal fun rememberLibrarySession(): ResourceLibrarySession {
    val library = rememberResourceLibrary()
    val documents = library.observeState()
    return remember(library, documents) { ResourceLibrarySession(library, documents) }
}
