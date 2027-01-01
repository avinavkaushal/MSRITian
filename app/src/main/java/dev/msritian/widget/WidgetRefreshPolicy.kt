package dev.msritian.widget

import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal sealed interface WidgetRefreshScope {
    data object All : WidgetRefreshScope
    data object TimetableOnly : WidgetRefreshScope
    data object TodoOnly : WidgetRefreshScope
    data class TimetableIds(val ids: Set<Int>) : WidgetRefreshScope
    data class TodoIds(val ids: Set<Int>) : WidgetRefreshScope
}

internal data class ResolvedWidgetRefresh(
    val timetableIds: IntArray,
    val todoIds: IntArray,
    val updateTimetableAlarm: Boolean,
    val updateTodoAlarm: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResolvedWidgetRefresh) return false
        return timetableIds.contentEquals(other.timetableIds) &&
            todoIds.contentEquals(other.todoIds) &&
            updateTimetableAlarm == other.updateTimetableAlarm &&
            updateTodoAlarm == other.updateTodoAlarm
    }

    override fun hashCode(): Int {
        var result = timetableIds.contentHashCode()
        result = 31 * result + todoIds.contentHashCode()
        result = 31 * result + updateTimetableAlarm.hashCode()
        result = 31 * result + updateTodoAlarm.hashCode()
        return result
    }
}

internal fun needsWidgetDataLoad(
    allTimetableIds: IntArray,
    allTodoIds: IntArray,
): Boolean = allTimetableIds.isNotEmpty() || allTodoIds.isNotEmpty()

/**
 * Narrows widget IPC work to the requested widget subset while widening back to [WidgetRefreshScope.All]
 * or the affected widget family whenever privacy/recovery state is active, the user is signed out,
 * or the calendar day has rolled over since the cached snapshot was produced.
 */
internal fun resolveWidgetRefreshTargets(
    requested: WidgetRefreshScope,
    allTimetableIds: IntArray,
    allTodoIds: IntArray,
    forceAll: Boolean,
    cachedTodoDate: LocalDate?,
    today: LocalDate,
    cachedTimetableDate: LocalDate? = null,
    timetableDayRolledOver: Boolean = false,
): ResolvedWidgetRefresh {
    val todoRolledOver = allTodoIds.isNotEmpty() && cachedTodoDate != null && cachedTodoDate != today
    val timetableRolledOver = allTimetableIds.isNotEmpty() && (
        timetableDayRolledOver || (cachedTimetableDate != null && cachedTimetableDate != today)
    )
    if (forceAll || requested == WidgetRefreshScope.All) {
        return ResolvedWidgetRefresh(
            timetableIds = allTimetableIds,
            todoIds = allTodoIds,
            updateTimetableAlarm = true,
            updateTodoAlarm = true,
        )
    }
    return when (requested) {
        WidgetRefreshScope.TimetableOnly -> ResolvedWidgetRefresh(
            timetableIds = allTimetableIds,
            todoIds = if (todoRolledOver) allTodoIds else IntArray(0),
            updateTimetableAlarm = true,
            updateTodoAlarm = allTodoIds.isEmpty() || todoRolledOver,
        )
        is WidgetRefreshScope.TimetableIds -> {
            val matched = allTimetableIds.filter { it in requested.ids }.toIntArray()
            val targetTimetableIds = if (timetableRolledOver) allTimetableIds else matched
            ResolvedWidgetRefresh(
                timetableIds = targetTimetableIds,
                todoIds = if (todoRolledOver) allTodoIds else IntArray(0),
                updateTimetableAlarm = allTimetableIds.isEmpty() || targetTimetableIds.isNotEmpty(),
                updateTodoAlarm = allTodoIds.isEmpty() || todoRolledOver,
            )
        }
        WidgetRefreshScope.TodoOnly -> ResolvedWidgetRefresh(
            timetableIds = if (timetableRolledOver) allTimetableIds else IntArray(0),
            todoIds = allTodoIds,
            updateTimetableAlarm = allTimetableIds.isEmpty() || timetableRolledOver,
            updateTodoAlarm = true,
        )
        is WidgetRefreshScope.TodoIds -> {
            val matched = allTodoIds.filter { it in requested.ids }.toIntArray()
            val targetTodoIds = if (todoRolledOver) allTodoIds else matched
            ResolvedWidgetRefresh(
                timetableIds = if (timetableRolledOver) allTimetableIds else IntArray(0),
                todoIds = targetTodoIds,
                updateTimetableAlarm = allTimetableIds.isEmpty() || timetableRolledOver,
                updateTodoAlarm = allTodoIds.isEmpty() || targetTodoIds.isNotEmpty(),
            )
        }
        WidgetRefreshScope.All -> error("Unreachable")
    }
}

/**
 * Widens a scoped To-do refresh to all pinned To-do widgets whenever the shared cached snapshot
 * changes, while keeping the narrow fast path when the snapshot is unchanged.
 */
internal fun resolveEffectiveTodoRefreshIds(
    plannedTodoIds: IntArray,
    allTodoIds: IntArray,
    previousCachedTodoState: Pair<LocalDate, TodoWidgetSnapshot>?,
    today: LocalDate,
    nextSnapshot: TodoWidgetSnapshot,
): IntArray {
    if (plannedTodoIds.isEmpty() || plannedTodoIds.size == allTodoIds.size) return plannedTodoIds
    return if (previousCachedTodoState == (today to nextSnapshot)) plannedTodoIds else allTodoIds
}

internal data class TodoBatchEntry(
    val key: Pair<String, String>,
    val token: Long,
)

/**
 * Coordinates rapid To-do widget completion flushes so taps landing close together update
 * the widget list once instead of emitting serial reloads, without starving earlier items or
 * delaying a solitary tap beyond its own visual beat.
 *
 * Each entry is scoped by a per-invocation [token] so late cleanup or cancellation of an earlier
 * attempt can never interfere with a newer tap for the same key or leak flushed results.
 */
internal class TodoCompletionBatch(
    private val maxBatchWaitMs: Long = TODO_COMPLETION_MAX_BATCH_WAIT_MS,
) {
    private data class PendingEntry(
        val token: Long,
        val dueAtMs: Long,
        val maxFlushAtMs: Long,
    )

    private data class ReadyEntry(
        val token: Long,
        val maxFlushAtMs: Long,
    )

    private data class FlushedEntry(
        val token: Long,
        val succeeded: Boolean,
    )

    private val lock = Any()
    private val inFlight = LinkedHashMap<Pair<String, String>, PendingEntry>()
    private val ready = LinkedHashMap<Pair<String, String>, ReadyEntry>()
    private val flushing = HashMap<Pair<String, String>, Long>()
    private val flushedResults = HashMap<Pair<String, String>, FlushedEntry>()

    fun register(
        key: Pair<String, String>,
        nowMs: Long,
        delayMs: Long,
        token: Long = 0L,
    ): Long {
        val safeDelay = delayMs.coerceAtLeast(0L)
        val dueAt = nowMs + safeDelay
        val maxFlushAt = if (safeDelay == 0L) dueAt else dueAt + maxBatchWaitMs.coerceAtLeast(0L)
        synchronized(lock) {
            flushedResults.remove(key)
            flushing.remove(key)
            ready.remove(key)
            inFlight[key] = PendingEntry(token = token, dueAtMs = dueAt, maxFlushAtMs = maxFlushAt)
        }
        return dueAt
    }

    /**
     * Marks [key] (for [token]) ready to flush and returns how many milliseconds to wait for an
     * already in-flight completion whose deadline falls within this entry's bounded batch window.
     */
    fun markReadyAndWaitMs(
        key: Pair<String, String>,
        nowMs: Long,
        token: Long = 0L,
    ): Long {
        synchronized(lock) {
            val entry = inFlight[key] ?: return 0L
            if (entry.token != token) return 0L
            inFlight.remove(key)
            ready[key] = ReadyEntry(token = token, maxFlushAtMs = entry.maxFlushAtMs)
            val earliestPeerDue = inFlight.values
                .asSequence()
                .map { it.dueAtMs }
                .filter { it <= entry.maxFlushAtMs }
                .minOrNull()
                ?: return 0L
            return (earliestPeerDue - nowMs).coerceAtLeast(0L)
        }
    }

    /**
     * Returns any remaining bounded wait time for [key] (for [token]) without re-adding it to
     * [ready] if it was already flushed by a peer coroutine.
     */
    fun remainingWaitMs(
        key: Pair<String, String>,
        nowMs: Long,
        token: Long = 0L,
    ): Long {
        synchronized(lock) {
            val flushed = flushedResults[key]
            if (flushed != null && flushed.token == token) return 0L
            val readyEntry = ready[key] ?: return 0L
            if (readyEntry.token != token) return 0L
            val earliestPeerDue = inFlight.values
                .asSequence()
                .map { it.dueAtMs }
                .filter { it <= readyEntry.maxFlushAtMs }
                .minOrNull()
                ?: return 0L
            return (earliestPeerDue - nowMs).coerceAtLeast(0L)
        }
    }

    /**
     * Atomically returns all currently ready keys for a single widget reload, or an empty set if
     * [key] (for [token]) was already flushed by a peer batch or unregistered.
     */
    fun drainReadyFor(
        key: Pair<String, String>,
        token: Long = 0L,
    ): Set<Pair<String, String>> = drainReadyEntriesFor(key, token).mapTo(LinkedHashSet()) { it.key }

    /**
     * Atomically transitions all currently ready entries into [flushing] and returns them with
     * their per-invocation tokens, or an empty set if [key] (for [token]) is not ready.
     */
    fun drainReadyEntriesFor(
        key: Pair<String, String>,
        token: Long = 0L,
    ): Set<TodoBatchEntry> {
        synchronized(lock) {
            val flushed = flushedResults[key]
            if (flushed != null && flushed.token == token) return emptySet()
            val readyEntry = ready[key] ?: return emptySet()
            if (readyEntry.token != token) return emptySet()
            val drained = LinkedHashSet<TodoBatchEntry>(ready.size)
            for ((entryKey, entryValue) in ready) {
                flushing[entryKey] = entryValue.token
                drained.add(TodoBatchEntry(entryKey, entryValue.token))
            }
            ready.clear()
            return drained
        }
    }

    /**
     * Records flushed results only for keys still actively in [flushing], dropping entries whose
     * owning invocation already unregistered (e.g. due to cancellation or timeout).
     */
    fun recordFlushedResults(results: Map<Pair<String, String>, Boolean>) {
        synchronized(lock) {
            for ((key, succeeded) in results) {
                val activeToken = flushing.remove(key) ?: continue
                flushedResults[key] = FlushedEntry(token = activeToken, succeeded = succeeded)
            }
        }
    }

    /**
     * Records a batch outcome only for [entries] whose exact token is still actively in [flushing],
     * optionally skipping [excludeToken] when the draining invocation handles its own result.
     */
    fun recordFlushedEntries(
        entries: Set<TodoBatchEntry>,
        succeeded: Boolean,
        excludeToken: Long? = null,
    ) {
        synchronized(lock) {
            for (entry in entries) {
                val activeToken = flushing[entry.key]
                if (activeToken != entry.token) continue
                flushing.remove(entry.key)
                if (excludeToken == null || entry.token != excludeToken) {
                    flushedResults[entry.key] = FlushedEntry(token = entry.token, succeeded = succeeded)
                }
            }
        }
    }

    /**
     * Clears [flushing] entries matching the exact tokens in [entries] after a failed or cancelled
     * flush so peers fall back to authoritative reconciliation instead of hanging or seeing stale state.
     */
    fun abandonFlushing(entries: Set<TodoBatchEntry>) {
        synchronized(lock) {
            for (entry in entries) {
                if (flushing[entry.key] == entry.token) {
                    flushing.remove(entry.key)
                }
            }
        }
    }

    fun consumeFlushedResult(
        key: Pair<String, String>,
        token: Long = 0L,
    ): Boolean? = synchronized(lock) {
        val entry = flushedResults[key] ?: return@synchronized null
        if (entry.token != token) return@synchronized null
        flushedResults.remove(key)
        entry.succeeded
    }

    fun unregister(
        key: Pair<String, String>,
        token: Long = 0L,
    ) {
        synchronized(lock) {
            if (inFlight[key]?.token == token) inFlight.remove(key)
            if (ready[key]?.token == token) ready.remove(key)
            if (flushing[key] == token) flushing.remove(key)
            if (flushedResults[key]?.token == token) flushedResults.remove(key)
        }
    }

    internal fun hasAnyTrackedState(key: Pair<String, String>): Boolean = synchronized(lock) {
        key in inFlight || key in ready || key in flushing || key in flushedResults
    }
}

/**
 * Coordinates a To-do completion by committing to Room first, coalescing only confirmed writes
 * within the 350 ms visual beat, and guaranteeing authoritative widget and reminder reconciliation
 * on rejection, failure, or cancellation without holding locks across I/O or delaying cleanup.
 */
internal suspend fun runConfirmedTodoCompletion(
    key: Pair<String, String>,
    pendingTodos: ConcurrentHashMap<Pair<String, String>, Long>,
    token: Long,
    batch: TodoCompletionBatch,
    useBatch: Boolean,
    delayMs: Long,
    nowMs: () -> Long,
    delay: suspend (Long) -> Unit,
    commit: suspend (onCommitted: () -> Unit) -> Boolean,
    withRefreshLock: suspend (suspend () -> Unit) -> Unit,
    refreshTodoLocked: suspend () -> Unit,
    refreshTodo: suspend () -> Unit,
    reconcileReminders: suspend () -> Unit,
    scheduleTodoReconcile: () -> Unit,
    scheduleReminderReconcile: () -> Unit,
): Boolean {
    if (pendingTodos.putIfAbsent(key, token) != null) return false
    val committed = AtomicBoolean(false)
    var reconciled = false
    var reminderReconciled = false
    var registered = false
    try {
        val startedAtMs = nowMs()
        val changed = try {
            commit { committed.set(true) }.also { if (it) committed.set(true) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!changed) {
            pendingTodos.remove(key, token)
            refreshTodo()
            reconciled = true
            return false
        }
        if (!useBatch) {
            pendingTodos.remove(key, token)
            refreshTodo()
            reconciled = true
            reconcileReminders()
            reminderReconciled = true
            return true
        }

        val safeDelay = delayMs.coerceAtLeast(0L)
        val remainingBeatMs = if (safeDelay == 0L) {
            0L
        } else {
            (safeDelay - (nowMs() - startedAtMs)).coerceAtLeast(0L)
        }
        batch.register(key, nowMs(), remainingBeatMs, token = token)
        registered = true
        if (remainingBeatMs > 0L) delay(remainingBeatMs)

        var waitMs = batch.markReadyAndWaitMs(key, nowMs(), token = token)
        while (waitMs > 0L) {
            delay(waitMs)
            waitMs = batch.remainingWaitMs(key, nowMs(), token = token)
        }

        withRefreshLock {
            val peerResult = batch.consumeFlushedResult(key, token = token)
            if (peerResult == true) {
                reconciled = true
                return@withRefreshLock
            }
            val drained = batch.drainReadyEntriesFor(key, token = token)
            if (drained.isEmpty()) {
                // A peer's flush was abandoned or failed before recording success; reconcile authoritatively.
                pendingTodos.remove(key, token)
                refreshTodoLocked()
                reconciled = true
                return@withRefreshLock
            }
            for (entry in drained) {
                pendingTodos.remove(entry.key, entry.token)
            }
            try {
                refreshTodoLocked()
                batch.recordFlushedEntries(drained, succeeded = true, excludeToken = token)
                reconciled = true
            } catch (t: Throwable) {
                batch.abandonFlushing(drained)
                throw t
            }
        }

        reconcileReminders()
        reminderReconciled = true
        return true
    } finally {
        if (registered) batch.unregister(key, token = token)
        pendingTodos.remove(key, token)
        if (!reconciled) scheduleTodoReconcile()
        if (committed.get() && !reminderReconciled) scheduleReminderReconcile()
    }
}

internal const val TODO_COMPLETION_VISUAL_DELAY_MS = 350L
internal const val TODO_COMPLETION_MAX_BATCH_WAIT_MS = 250L
