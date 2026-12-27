package dev.msritian.resources

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class SavedRemovalState(
    val pending: Map<String, Long> = emptyMap(),
    val deletedImports: Set<String> = emptySet(),
    val retrying: Boolean = false,
) {
    val hidden get() = pending.keys + deletedImports
}

private const val RetryDelay = 5_000L

/** Journal removals before hiding the rows. A pending import remains the identical file until its deadline. */
internal class SavedRemovals private constructor(private val app: Context) {
    private val prefs = app.getSharedPreferences("saved_pdf_removals", Context.MODE_PRIVATE)
    private val papers = PapersStore(app.filesDir)
    private val library = ResourceLibrary(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(SavedRemovalState(
        pending = prefs.all.mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }.toMap(),
    ))
    val state = mutableState.asStateFlow()
    private var worker: Job? = null

    init {
        scope.launch { mutex.withLock { schedule() } }
    }

    suspend fun stage(keys: Set<String>, undoMillis: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(keys.all { isImportedPdfKey(it) || archiveId(it) != null || catalogue.any { item -> item.key == it } })
            val current = state.value
            val deadline = System.currentTimeMillis() + undoMillis
            val entries = keys.filterNot { it in current.hidden }.associateWith { deadline }
            if (entries.isEmpty()) return@withLock
            persist(current.copy(pending = current.pending + entries))
            schedule()
        }
    }

    suspend fun undo(keys: Set<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = state.value
            val now = System.currentTimeMillis()
            val undoable = keys.filter { (current.pending[it] ?: Long.MIN_VALUE) > now }
            if (undoable.isEmpty()) return@withLock
            persist(current.copy(pending = current.pending - undoable.toSet(), retrying = false))
            schedule()
        }
    }

    private fun persist(next: SavedRemovalState) {
        val previous = state.value.pending
        val editor = prefs.edit()
        (previous.keys - next.pending.keys).forEach(editor::remove)
        next.pending.forEach { (key, deadline) ->
            if (previous[key] != deadline) editor.putLong(key, deadline)
        }
        if (!editor.commit()) throw IOException("Couldn’t update pending removals")
        mutableState.value = next
    }

    private fun schedule(retryDelay: Long = 0L) {
        worker?.cancel()
        val deadline = state.value.pending.values.minOrNull() ?: return
        worker = scope.launch {
            delay((deadline - System.currentTimeMillis()).coerceAtLeast(retryDelay))
            mutex.withLock {
                worker = null
                var failed = false
                val due = state.value.pending.filterValues { it <= System.currentTimeMillis() }.keys
                for (key in due) {
                    val imported = isImportedPdfKey(key)
                    try {
                        if (imported) {
                            papers.removeImported(key) { forgetResource(app, key, durable = true) }
                        } else {
                            library.setFavourite(key, false, durable = true)
                        }
                        val current = state.value
                        persist(current.copy(
                            pending = current.pending - key,
                            deletedImports = if (imported) current.deletedImports + key else current.deletedImports,
                        ))
                    } catch (_: IOException) {
                        failed = true
                    }
                }
                mutableState.value = state.value.copy(retrying = failed)
                schedule(if (failed) RetryDelay else 0L)
            }
        }
    }

    companion object {
        private var instance: SavedRemovals? = null

        @Synchronized
        fun get(context: Context): SavedRemovals =
            instance ?: SavedRemovals(context.applicationContext).also { instance = it }
    }
}
