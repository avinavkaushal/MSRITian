package dev.msritian.resources

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import java.io.IOException

private const val LibraryPreferences = "resource_library"
private const val RecentLimit = 10
private const val TitlePrefix = "title/"
private val libraryLock = Any()

internal data class RecentDocument(val page: Int, val order: Long)

internal data class LibraryDocument(
    val key: String,
    val title: String,
    val subtitle: String,
    val favourite: Boolean = false,
    val bookmarks: Set<Int> = emptySet(),
    val recent: RecentDocument? = null,
    val examSession: String? = null,
    val archiveFormat: ArchiveFormat? = null,
) {
    val hasLibraryEntry get() = favourite || bookmarks.isNotEmpty() || recent != null
}

internal data class ResourceBookmark(val document: LibraryDocument, val page: Int)

internal data class ResourceLibraryState(val documents: Map<String, LibraryDocument> = emptyMap()) {
    val recentDocuments: List<LibraryDocument>
        get() = documents.values.filter { it.recent != null }.sortedByDescending { it.recent?.order }

    val pageBookmarks: List<ResourceBookmark>
        get() = documents.values.asSequence().filter { it.bookmarks.isNotEmpty() }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, LibraryDocument::title).thenBy(LibraryDocument::key))
            .flatMap { document -> document.bookmarks.sorted().map { ResourceBookmark(document, it) } }
            .toList()

    fun open(key: String, title: String, subtitle: String, page: Int, pageCount: Int, examSession: String? = null): ResourceLibraryState {
        if (page !in 1..pageCount) return this
        val previous = documents[key] ?: LibraryDocument(key, title, subtitle)
        val order = (recentDocuments.firstOrNull()?.recent?.order ?: 0L) + 1L
        val updated = put(previous.copy(
            title = title,
            subtitle = subtitle,
            bookmarks = previous.bookmarks.filterTo(mutableSetOf()) { it in 1..pageCount },
            recent = RecentDocument(page, order),
            archiveFormat = if (archiveId(key) != null) ArchiveFormat.PDF else previous.archiveFormat,
            examSession = examSession ?: previous.examSession,
        ))
        val overflow = updated.recentDocuments.drop(RecentLimit)
        return overflow.fold(updated) { state, document -> state.removeRecent(document.key) }
    }

    fun savePage(key: String, page: Int): ResourceLibraryState {
        val document = documents[key] ?: return this
        val recent = document.recent ?: return this
        if (page < 1 || page == recent.page) return this
        return put(document.copy(recent = recent.copy(page = page)))
    }

    fun setFavourite(
        key: String, favourite: Boolean, title: String? = null, subtitle: String = "", examSession: String? = null,
        archiveFormat: ArchiveFormat? = null,
    ): ResourceLibraryState {
        val document = documents[key] ?: title?.let { LibraryDocument(key, it, subtitle) } ?: return this
        return put(document.copy(
            favourite = favourite, examSession = examSession ?: document.examSession,
            archiveFormat = archiveFormat ?: document.archiveFormat,
        ))
    }

    fun setBookmark(key: String, page: Int, bookmarked: Boolean): ResourceLibraryState {
        if (page < 1) return this
        return updateDocument(key) { document ->
            document.copy(bookmarks = if (bookmarked) document.bookmarks + page else document.bookmarks - page)
        }
    }

    fun refreshFormats(rows: List<ArchivePaper>): ResourceLibraryState {
        if (documents.isEmpty()) return this
        val changed = mutableMapOf<String, LibraryDocument>()
        for (paper in rows) {
            val saved = documents[paper.key] ?: continue
            if (saved.archiveFormat != paper.format) changed[saved.key] = saved.copy(archiveFormat = paper.format)
        }
        return if (changed.isEmpty()) this else ResourceLibraryState(documents + changed)
    }

    fun removeRecent(key: String): ResourceLibraryState = updateDocument(key) { it.copy(recent = null) }

    fun resetPages(key: String): ResourceLibraryState = updateDocument(key) {
        it.copy(bookmarks = emptySet(), recent = null)
    }

    fun clearRecents(): ResourceLibraryState = ResourceLibraryState(documents.mapValues { (_, document) ->
        document.copy(recent = null)
    }.filterValues { it.hasLibraryEntry })

    fun retain(available: (String) -> Boolean): ResourceLibraryState =
        ResourceLibraryState(documents.filterKeys(available))

    fun forget(key: String): ResourceLibraryState = ResourceLibraryState(documents - key)

    private fun updateDocument(key: String, transform: (LibraryDocument) -> LibraryDocument): ResourceLibraryState =
        documents[key]?.let { put(transform(it)) } ?: this

    private fun put(document: LibraryDocument): ResourceLibraryState = if (document.hasLibraryEntry) {
        ResourceLibraryState(documents + (document.key to document))
    } else {
        forget(document.key)
    }
}

internal class ResourceLibrary(context: Context) {
    private val directory = File(context.filesDir, "syllabus")
    private val prefs = context.getSharedPreferences(LibraryPreferences, Context.MODE_PRIVATE)

    fun snapshot(): ResourceLibraryState {
        val values = prefs.all
        val documents = values.keys.asSequence().filter { it.startsWith(TitlePrefix) }.mapNotNull { titleKey ->
            val key = titleKey.removePrefix(TitlePrefix)
            val title = values[titleKey] as? String ?: return@mapNotNull null
            val page = values["page/$key"] as? Int
            val order = values["recent/$key"] as? Long
            val bookmarks = (values["bookmarks/$key"] as? Set<*>).orEmpty().mapNotNullTo(mutableSetOf()) {
                (it as? String)?.toIntOrNull()?.takeIf { number -> number > 0 }
            }
            LibraryDocument(
                key = key,
                title = title,
                subtitle = values["subtitle/$key"] as? String ?: "",
                favourite = values["favourite/$key"] == true,
                bookmarks = bookmarks,
                recent = if (page != null && page > 0 && order != null && order > 0) RecentDocument(page, order) else null,
                examSession = values["exam_session/$key"] as? String,
                archiveFormat = ArchiveFormat.entries.find { it.name == values["archive_format/$key"] },
            ).takeIf { it.hasLibraryEntry }
        }.associateBy { it.key }
        return ResourceLibraryState(documents)
    }

    fun observe(): Flow<ResourceLibraryState> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(snapshot()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(snapshot())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun open(key: String, title: String, subtitle: String, page: Int, pageCount: Int, examSession: String? = null) = update {
        if (isAvailable(key)) it.open(key, title, subtitle, page, pageCount, examSession) else it.forget(key)
    }

    fun savePage(key: String, page: Int) = update { it.savePage(key, page) }

    fun setFavourite(
        key: String, favourite: Boolean, title: String? = null, subtitle: String = "",
        examSession: String? = null, durable: Boolean = false,
        archiveFormat: ArchiveFormat? = null,
    ) = update(durable) { it.setFavourite(key, favourite, title, subtitle, examSession, archiveFormat) }

    fun setBookmark(key: String, page: Int, bookmarked: Boolean) = update { it.setBookmark(key, page, bookmarked) }

    fun refreshFormats(rows: List<ArchivePaper>) = update { it.refreshFormats(rows) }
    fun removeRecent(key: String) = update { it.removeRecent(key) }

    fun clearRecents() = update { it.clearRecents() }

    fun forget(key: String, durable: Boolean = false) = update(durable) { it.forget(key) }

    fun resetPages(key: String) = update { it.resetPages(key) }

    fun pruneMissing() = update { state -> state.retain { archiveId(it) != null || isAvailable(it) } }

    fun isAvailable(key: String): Boolean = key.isNotBlank() && key.none { it == '/' || it == '\\' || it == '\u0000' } &&
        File(directory, "$key.pdf").isFile

    private fun update(durable: Boolean = false, transform: (ResourceLibraryState) -> ResourceLibraryState) {
        synchronized(libraryLock) {
            val previous = snapshot()
            val next = transform(previous)
            if (!durable && previous == next) return
            val editor = prefs.edit().apply {
                for (key in previous.documents.keys - next.documents.keys) removeDocument(key)
                for ((key, document) in next.documents) {
                    if (document != previous.documents[key]) putDocument(document)
                }
            }
            if (durable) {
                if (!editor.putLong("durable_revision", System.nanoTime()).commit()) throw IOException("Couldn’t write the resource library")
            } else editor.apply()
        }
    }
}

private fun SharedPreferences.Editor.putDocument(document: LibraryDocument) {
    val key = document.key
    putString(TitlePrefix + key, document.title)
    putString("subtitle/$key", document.subtitle)
    putString("exam_session/$key", document.examSession)
    putString("archive_format/$key", document.archiveFormat?.name)
    putBoolean("favourite/$key", document.favourite)
    putStringSet("bookmarks/$key", document.bookmarks.mapTo(mutableSetOf()) { it.toString() })
    val recent = document.recent
    if (recent != null) {
        putInt("page/$key", recent.page)
        putLong("recent/$key", recent.order)
    } else {
        remove("page/$key")
        remove("recent/$key")
    }
}

private fun SharedPreferences.Editor.removeDocument(key: String) {
    remove(TitlePrefix + key)
    remove("subtitle/$key")
    remove("exam_session/$key")
    remove("archive_format/$key")
    remove("favourite/$key")
    remove("bookmarks/$key")
    remove("page/$key")
    remove("recent/$key")
}

internal fun forgetResource(context: Context, key: String, durable: Boolean = false) {
    ResourceLibrary(context).forget(key, durable)
    clearLegacyPage(context, key, durable)
}

internal fun resetResourcePages(context: Context, key: String) {
    ResourceLibrary(context).resetPages(key)
    clearLegacyPage(context, key)
}

private fun clearLegacyPage(context: Context, key: String, durable: Boolean = false) {
    val editor = context.getSharedPreferences("syllabus", Context.MODE_PRIVATE).edit().remove(key)
    if (durable) {
        if (!editor.commit()) throw IOException("Couldn’t clear the saved page")
    } else editor.apply()
}
