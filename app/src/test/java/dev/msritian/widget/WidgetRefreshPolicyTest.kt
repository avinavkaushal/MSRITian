package dev.msritian.widget

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class WidgetRefreshPolicyTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val yesterday = today.minusDays(1)
    private val allTimetable = intArrayOf(11, 12)
    private val allTodo = intArrayOf(21, 22)

    @Test
    fun timetableScopeSkipsTodoWidgetsAndTodoAlarmWhenHealthy() {
        val plan = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableOnly,
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(11, 12), plan.timetableIds)
        assertArrayEquals(intArrayOf(), plan.todoIds)
        assertTrue(plan.updateTimetableAlarm)
        assertFalse(plan.updateTodoAlarm)
    }

    @Test
    fun timetableIdScopeUpdatesOnlyRequestedWidgetAndPreservesSurvivingAlarm() {
        val single = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(12)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(12), single.timetableIds)
        assertArrayEquals(intArrayOf(), single.todoIds)
        assertTrue(single.updateTimetableAlarm)
        assertFalse(single.updateTodoAlarm)

        val stale = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(999)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(), stale.timetableIds)
        assertArrayEquals(intArrayOf(), stale.todoIds)
        assertFalse(stale.updateTimetableAlarm)
        assertFalse(stale.updateTodoAlarm)
    }

    @Test
    fun todoScopeSkipsTimetableWidgetsAndPreservesTimetableAlarm() {
        val plan = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TodoOnly,
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(), plan.timetableIds)
        assertArrayEquals(intArrayOf(21, 22), plan.todoIds)
        assertFalse(plan.updateTimetableAlarm)
        assertTrue(plan.updateTodoAlarm)
    }

    @Test
    fun todoIdScopeUpdatesOnlyRequestedTodoWidgetAndSkipsEmptyMatchAlarm() {
        val single = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TodoIds(setOf(21)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(), single.timetableIds)
        assertArrayEquals(intArrayOf(21), single.todoIds)
        assertFalse(single.updateTimetableAlarm)
        assertTrue(single.updateTodoAlarm)

        val stale = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TodoIds(setOf(888)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(), stale.timetableIds)
        assertArrayEquals(intArrayOf(), stale.todoIds)
        assertFalse(stale.updateTimetableAlarm)
        assertFalse(stale.updateTodoAlarm)
    }

    @Test
    fun forceAllAndDayRolloverWidenScopedRequests() {
        val forced = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = true,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(allTimetable, forced.timetableIds)
        assertArrayEquals(allTodo, forced.todoIds)
        assertTrue(forced.updateTimetableAlarm)
        assertTrue(forced.updateTodoAlarm)

        val rollover = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = yesterday,
            today = today,
        )
        assertArrayEquals(intArrayOf(11), rollover.timetableIds)
        assertArrayEquals(allTodo, rollover.todoIds)
        assertTrue(rollover.updateTimetableAlarm)
        assertTrue(rollover.updateTodoAlarm)
    }

    @Test
    fun coldStartWithNullCachedTodoDateDoesNotWidenTimetableScope() {
        val plan = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = null,
            today = today,
        )
        assertArrayEquals(intArrayOf(11), plan.timetableIds)
        assertArrayEquals(intArrayOf(), plan.todoIds)
        assertFalse(plan.updateTodoAlarm)
    }

    @Test
    fun deletingLastWidgetSkipsDataLoadAndAllowsAlarmCleanup() {
        assertFalse(needsWidgetDataLoad(intArrayOf(), intArrayOf()))
        assertTrue(needsWidgetDataLoad(intArrayOf(11), intArrayOf()))
        assertTrue(needsWidgetDataLoad(intArrayOf(), intArrayOf(21)))

        val plan = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TodoOnly,
            allTimetableIds = intArrayOf(),
            allTodoIds = intArrayOf(),
            forceAll = false,
            cachedTodoDate = today,
            today = today,
        )
        assertArrayEquals(intArrayOf(), plan.timetableIds)
        assertArrayEquals(intArrayOf(), plan.todoIds)
        assertTrue(plan.updateTimetableAlarm)
        assertTrue(plan.updateTodoAlarm)
    }

    @Test
    fun withoutItemsRemovesMatchingBatchOnceAndRejectsForeignProfile() {
        val itemA = TodoWidgetItem("a", "p1", "Task A", "CS301", "Today", false)
        val itemB = TodoWidgetItem("b", "p1", "Task B", "CS302", "Today", false)
        val itemC = TodoWidgetItem("c", "p1", "Task C", "CS303", "Tomorrow", false)
        val original = TodoWidgetSnapshot.Todo(listOf(itemA, itemB, itemC), openCount = 3, profileId = "p1")

        assertNull(original.withoutItems(emptySet()))
        assertNull(original.withoutItems(setOf("other" to "a")))
        assertNull(original.withoutItems(setOf("p1" to "missing")))

        val next = requireNotNull(original.withoutItems(setOf("p1" to "a", "p1" to "c", "other" to "b")))
        assertEquals(listOf("b"), next.items.map { it.id })
        assertEquals(1, next.openCount)
        assertNull(next.withoutItems(setOf("p1" to "a")))
    }

    @Test
    fun completionBatchDoesNotDelaySolitaryTapBeyondVisualBeat() {
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val a = "p1" to "a"
        assertEquals(350L, batch.register(a, nowMs = 0L, delayMs = 350L))
        assertEquals(0L, batch.markReadyAndWaitMs(a, nowMs = 350L))
        assertEquals(setOf(a), batch.drainReadyFor(a))
        batch.recordFlushedResults(mapOf(a to true))
        assertEquals(true, batch.consumeFlushedResult(a))
        assertNull(batch.consumeFlushedResult(a))
    }

    @Test
    fun completionBatchCoalescesRapidBurstIntoSingleDrainAndResultHandoff() {
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val a = "p1" to "a"
        val b = "p1" to "b"
        batch.register(a, nowMs = 0L, delayMs = 350L)
        batch.register(b, nowMs = 100L, delayMs = 350L)

        // At t=350, A waits 100 ms for B (due at 450 <= 600).
        assertEquals(100L, batch.markReadyAndWaitMs(a, nowMs = 350L))
        // At t=450, B becomes ready and no other items remain in flight.
        assertEquals(0L, batch.markReadyAndWaitMs(b, nowMs = 450L))
        assertEquals(0L, batch.remainingWaitMs(a, nowMs = 450L))

        // First coroutine drains both A and B together; peer receives empty drain + flushed result.
        assertEquals(setOf(a, b), batch.drainReadyFor(b))
        batch.recordFlushedResults(mapOf(a to true, b to true))
        assertEquals(emptySet<Pair<String, String>>(), batch.drainReadyFor(a))
        assertEquals(true, batch.consumeFlushedResult(b))
        assertEquals(true, batch.consumeFlushedResult(a))
        assertNull(batch.consumeFlushedResult(a))
    }

    @Test
    fun completionBatchCapsWaitWindowToPreventStarvation() {
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val a = "p1" to "a"
        val b = "p1" to "b"
        val c = "p1" to "c"
        val d = "p1" to "d"
        batch.register(a, nowMs = 0L, delayMs = 350L) // due 350, max 600
        batch.register(b, nowMs = 100L, delayMs = 350L) // due 450, max 700
        batch.register(c, nowMs = 200L, delayMs = 350L) // due 550, max 800
        batch.register(d, nowMs = 300L, delayMs = 350L) // due 650 (> A.max 600)

        assertEquals(100L, batch.markReadyAndWaitMs(a, nowMs = 350L))
        assertEquals(100L, batch.markReadyAndWaitMs(b, nowMs = 450L))
        assertEquals(100L, batch.remainingWaitMs(a, nowMs = 450L))
        assertEquals(100L, batch.markReadyAndWaitMs(c, nowMs = 550L))

        // At t=550, D is due at 650 (> A.max 600), so A stops waiting and flushes A, B, C together.
        assertEquals(0L, batch.remainingWaitMs(a, nowMs = 550L))
        assertEquals(setOf(a, b, c), batch.drainReadyFor(a))
        batch.recordFlushedResults(mapOf(a to true, b to true, c to true))

        // D flushes independently when its own beat ends.
        assertEquals(0L, batch.markReadyAndWaitMs(d, nowMs = 650L))
        assertEquals(setOf(d), batch.drainReadyFor(d))
    }

    @Test
    fun completionBatchUnregisterAndZeroDelayBehaveCleanly() {
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val a = "p1" to "a"
        val b = "p1" to "b"

        batch.register(a, nowMs = 0L, delayMs = 0L)
        batch.register(b, nowMs = 50L, delayMs = 350L)
        assertEquals(0L, batch.markReadyAndWaitMs(a, nowMs = 0L))
        assertEquals(setOf(a), batch.drainReadyFor(a))

        batch.unregister(b)
        assertEquals(0L, batch.markReadyAndWaitMs(b, nowMs = 400L))
        assertEquals(emptySet<Pair<String, String>>(), batch.drainReadyFor(b))
        assertNull(batch.consumeFlushedResult(b))
    }

    @Test
    fun todoIdsRefreshWidensWhenSharedSnapshotChangesAndStaysNarrowWhenUnchanged() {
        val itemA = TodoWidgetItem("a", "p1", "Task A", "CS301", "Today", false)
        val itemB = TodoWidgetItem("b", "p1", "Task B", "CS302", "Today", false)
        val snapV1 = TodoWidgetSnapshot.Todo(listOf(itemA), openCount = 1, profileId = "p1")
        val snapV2 = TodoWidgetSnapshot.Todo(listOf(itemA, itemB), openCount = 2, profileId = "p1")
        val single = intArrayOf(21)

        // Unchanged shared snapshot keeps narrow fast path.
        assertArrayEquals(
            single,
            resolveEffectiveTodoRefreshIds(
                plannedTodoIds = single,
                allTodoIds = allTodo,
                previousCachedTodoState = today to snapV1,
                today = today,
                nextSnapshot = snapV1,
            ),
        )

        // Changed shared snapshot widens to all pinned To-do widgets.
        assertArrayEquals(
            allTodo,
            resolveEffectiveTodoRefreshIds(
                plannedTodoIds = single,
                allTodoIds = allTodo,
                previousCachedTodoState = today to snapV1,
                today = today,
                nextSnapshot = snapV2,
            ),
        )

        // Cold cache or date change widens to all pinned To-do widgets.
        assertArrayEquals(
            allTodo,
            resolveEffectiveTodoRefreshIds(
                plannedTodoIds = single,
                allTodoIds = allTodo,
                previousCachedTodoState = null,
                today = today,
                nextSnapshot = snapV1,
            ),
        )
        assertArrayEquals(
            allTodo,
            resolveEffectiveTodoRefreshIds(
                plannedTodoIds = single,
                allTodoIds = allTodo,
                previousCachedTodoState = yesterday to snapV1,
                today = today,
                nextSnapshot = snapV1,
            ),
        )

        // Empty match stays empty.
        assertArrayEquals(
            intArrayOf(),
            resolveEffectiveTodoRefreshIds(
                plannedTodoIds = intArrayOf(),
                allTodoIds = allTodo,
                previousCachedTodoState = today to snapV1,
                today = today,
                nextSnapshot = snapV2,
            ),
        )
    }

    @Test
    fun timetableIdsRefreshWidensAfterMidnightViaDateOrPersistedAnchor() {
        val dateRollover = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
            cachedTimetableDate = yesterday,
        )
        assertArrayEquals(allTimetable, dateRollover.timetableIds)
        assertArrayEquals(intArrayOf(), dateRollover.todoIds)
        assertTrue(dateRollover.updateTimetableAlarm)
        assertFalse(dateRollover.updateTodoAlarm)

        // Process death overnight leaves cachedTimetableDate null, caught by stale persisted anchor.
        val anchorRollover = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
            cachedTimetableDate = null,
            timetableDayRolledOver = true,
        )
        assertArrayEquals(allTimetable, anchorRollover.timetableIds)
        assertTrue(anchorRollover.updateTimetableAlarm)

        // Same-day TimetableIds stays narrow.
        val sameDay = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TimetableIds(setOf(11)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = today,
            today = today,
            cachedTimetableDate = today,
            timetableDayRolledOver = false,
        )
        assertArrayEquals(intArrayOf(11), sameDay.timetableIds)
        assertTrue(sameDay.updateTimetableAlarm)

        // TodoOnly / TodoIds also widen timetable on timetable rollover and widen todo on todo rollover.
        val todoTriggered = resolveWidgetRefreshTargets(
            requested = WidgetRefreshScope.TodoIds(setOf(21)),
            allTimetableIds = allTimetable,
            allTodoIds = allTodo,
            forceAll = false,
            cachedTodoDate = yesterday,
            today = today,
            cachedTimetableDate = yesterday,
        )
        assertArrayEquals(allTimetable, todoTriggered.timetableIds)
        assertArrayEquals(allTodo, todoTriggered.todoIds)
        assertTrue(todoTriggered.updateTimetableAlarm)
        assertTrue(todoTriggered.updateTodoAlarm)
    }

    @Test
    fun completionBatchDropsResultWhenPeerUnregistersBeforeRecordAndIsolatesTokens() {
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val a = "p1" to "a"
        val b = "p1" to "b"
        batch.register(a, nowMs = 0L, delayMs = 350L, token = 1L)
        batch.register(b, nowMs = 0L, delayMs = 350L, token = 2L)
        assertEquals(0L, batch.markReadyAndWaitMs(a, nowMs = 350L, token = 1L))
        assertEquals(0L, batch.markReadyAndWaitMs(b, nowMs = 350L, token = 2L))

        val drained = batch.drainReadyEntriesFor(a, token = 1L)
        assertEquals(setOf(TodoBatchEntry(a, 1L), TodoBatchEntry(b, 2L)), drained)

        // B cancels/times out and unregisters before A records flushed results.
        batch.unregister(b, token = 2L)
        batch.recordFlushedEntries(drained, succeeded = true, excludeToken = 1L)
        assertNull(batch.consumeFlushedResult(b, token = 2L))
        assertFalse(batch.hasAnyTrackedState(b))
        assertFalse(batch.hasAnyTrackedState(a))

        // Legacy map-based recordFlushedResults also drops unregistered peers.
        batch.register(a, nowMs = 0L, delayMs = 350L, token = 3L)
        batch.register(b, nowMs = 0L, delayMs = 350L, token = 4L)
        batch.markReadyAndWaitMs(a, nowMs = 350L, token = 3L)
        batch.markReadyAndWaitMs(b, nowMs = 350L, token = 4L)
        assertEquals(setOf(a, b), batch.drainReadyFor(a, token = 3L))
        batch.unregister(b, token = 4L)
        batch.recordFlushedResults(mapOf(a to true, b to true))
        assertEquals(true, batch.consumeFlushedResult(a, token = 3L))
        assertFalse(batch.hasAnyTrackedState(b))
        assertFalse(batch.hasAnyTrackedState(a))

        // Late unregister/abandon/consume with a stale token cannot affect a newer same-key token.
        batch.register(a, nowMs = 100L, delayMs = 350L, token = 10L)
        batch.unregister(a, token = 10L)
        batch.register(a, nowMs = 200L, delayMs = 350L, token = 11L)
        batch.unregister(a, token = 10L)
        assertEquals(0L, batch.markReadyAndWaitMs(a, nowMs = 550L, token = 11L))
        val newDrained = batch.drainReadyEntriesFor(a, token = 11L)
        assertEquals(setOf(TodoBatchEntry(a, 11L)), newDrained)
        batch.abandonFlushing(setOf(TodoBatchEntry(a, 10L)))
        batch.recordFlushedEntries(newDrained, succeeded = true)
        assertNull(batch.consumeFlushedResult(a, token = 10L))
        assertEquals(true, batch.consumeFlushedResult(a, token = 11L))
        assertFalse(batch.hasAnyTrackedState(a))
    }

    @Test
    fun confirmedCompletionSlowWriteAndInterveningRejectedRefreshAlwaysReconciles() = runBlocking {
        val pending = ConcurrentHashMap<Pair<String, String>, Long>()
        val batch = TodoCompletionBatch()
        val refreshMutex = Mutex()
        val clockMs = AtomicLong(0L)
        val delays = mutableListOf<Long>()
        val aCommitGate = CompletableDeferred<Unit>()
        val aCommitStarted = CompletableDeferred<Unit>()
        val refreshes = AtomicInteger(0)
        val reminderReconciles = AtomicInteger(0)
        val fallbackReconciles = AtomicInteger(0)
        val fallbackReminders = AtomicInteger(0)

        val a = "p1" to "a"
        val b = "p1" to "b"
        val jobA = async(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending,
                token = 1L,
                batch = batch,
                useBatch = true,
                delayMs = 350L,
                nowMs = clockMs::get,
                delay = { ms -> delays.add(ms) },
                commit = { onCommitted ->
                    aCommitStarted.complete(Unit)
                    aCommitGate.await()
                    onCommitted()
                    true
                },
                withRefreshLock = { block -> refreshMutex.withLock { block() } },
                refreshTodoLocked = { refreshes.incrementAndGet() },
                refreshTodo = { refreshes.incrementAndGet() },
                reconcileReminders = { reminderReconciles.incrementAndGet() },
                scheduleTodoReconcile = { fallbackReconciles.incrementAndGet() },
                scheduleReminderReconcile = { fallbackReminders.incrementAndGet() },
            )
        }
        aCommitStarted.await()
        assertEquals(1L, pending[a])
        assertFalse(batch.hasAnyTrackedState(a))

        // Intervening rejected tap B refreshes Room while A is still pending (never overwrites an optimistic removal).
        clockMs.set(100L)
        val resultB = runConfirmedTodoCompletion(
            key = b,
            pendingTodos = pending,
            token = 2L,
            batch = batch,
            useBatch = true,
            delayMs = 350L,
            nowMs = clockMs::get,
            delay = { ms -> delays.add(ms) },
            commit = { false },
            withRefreshLock = { block -> refreshMutex.withLock { block() } },
            refreshTodoLocked = { refreshes.incrementAndGet() },
            refreshTodo = { refreshes.incrementAndGet() },
            reconcileReminders = { reminderReconciles.incrementAndGet() },
            scheduleTodoReconcile = { fallbackReconciles.incrementAndGet() },
            scheduleReminderReconcile = { fallbackReminders.incrementAndGet() },
        )
        assertFalse(resultB)
        assertEquals(1, refreshes.get())
        assertEquals(1L, pending[a])
        assertNull(pending[b])

        // Slow Room write for A completes after >350 ms; A must reconcile immediately and authoritatively.
        clockMs.set(500L)
        aCommitGate.complete(Unit)
        assertTrue(jobA.await())
        assertEquals(2, refreshes.get())
        assertEquals(1, reminderReconciles.get())
        assertEquals(0, fallbackReconciles.get())
        assertEquals(0, fallbackReminders.get())
        assertTrue(delays.isEmpty())
        assertTrue(pending.isEmpty())
        assertFalse(batch.hasAnyTrackedState(a))
    }

    @Test
    fun confirmedCompletionBurstPreservesVisualBeatAndCoalescesSingleRefresh() = runBlocking {
        val pending = ConcurrentHashMap<Pair<String, String>, Long>()
        val batch = TodoCompletionBatch(maxBatchWaitMs = 250L)
        val refreshMutex = Mutex()
        val clockMs = AtomicLong(0L)
        val aBeatStarted = CompletableDeferred<Unit>()
        val aBeatRelease = CompletableDeferred<Unit>()
        val bBeatStarted = CompletableDeferred<Unit>()
        val bBeatRelease = CompletableDeferred<Unit>()
        val aCoalesceWait = CompletableDeferred<Long>()
        val aCoalesceRelease = CompletableDeferred<Unit>()
        val recordedDelays = ConcurrentHashMap<String, MutableList<Long>>()
        val refreshes = AtomicInteger(0)
        val reminderReconciles = AtomicInteger(0)

        val a = "p1" to "a"
        val b = "p1" to "b"
        val jobA = async(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending,
                token = 1L,
                batch = batch,
                useBatch = true,
                delayMs = 350L,
                nowMs = clockMs::get,
                delay = { ms ->
                    recordedDelays.computeIfAbsent("a") { mutableListOf() }.add(ms)
                    if (!aBeatStarted.isCompleted) {
                        aBeatStarted.complete(Unit)
                        aBeatRelease.await()
                    } else {
                        aCoalesceWait.complete(ms)
                        aCoalesceRelease.await()
                    }
                },
                commit = { onCommitted ->
                    clockMs.set(10L)
                    onCommitted()
                    true
                },
                withRefreshLock = { block -> refreshMutex.withLock { block() } },
                refreshTodoLocked = { refreshes.incrementAndGet() },
                refreshTodo = { refreshes.incrementAndGet() },
                reconcileReminders = { reminderReconciles.incrementAndGet() },
                scheduleTodoReconcile = { throw AssertionError("unexpected fallback refresh") },
                scheduleReminderReconcile = { throw AssertionError("unexpected fallback reminder") },
            )
        }
        aBeatStarted.await()

        clockMs.set(100L)
        val jobB = async(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = b,
                pendingTodos = pending,
                token = 2L,
                batch = batch,
                useBatch = true,
                delayMs = 350L,
                nowMs = clockMs::get,
                delay = { ms ->
                    recordedDelays.computeIfAbsent("b") { mutableListOf() }.add(ms)
                    bBeatStarted.complete(Unit)
                    bBeatRelease.await()
                },
                commit = { onCommitted ->
                    clockMs.set(110L)
                    onCommitted()
                    true
                },
                withRefreshLock = { block -> refreshMutex.withLock { block() } },
                refreshTodoLocked = { refreshes.incrementAndGet() },
                refreshTodo = { refreshes.incrementAndGet() },
                reconcileReminders = { reminderReconciles.incrementAndGet() },
                scheduleTodoReconcile = { throw AssertionError("unexpected fallback refresh") },
                scheduleReminderReconcile = { throw AssertionError("unexpected fallback reminder") },
            )
        }
        bBeatStarted.await()

        // A's beat finishes at 350 ms; sees confirmed B due at 450 ms and waits 100 ms.
        clockMs.set(350L)
        aBeatRelease.complete(Unit)
        assertEquals(100L, aCoalesceWait.await())

        // B's beat finishes at 450 ms, drains both A+B, and runs a single authoritative refresh.
        clockMs.set(450L)
        bBeatRelease.complete(Unit)
        assertTrue(jobB.await())
        aCoalesceRelease.complete(Unit)
        assertTrue(jobA.await())

        assertEquals(listOf(340L, 100L), recordedDelays["a"])
        assertEquals(listOf(340L), recordedDelays["b"])
        assertEquals(1, refreshes.get())
        assertEquals(2, reminderReconciles.get())
        assertTrue(pending.isEmpty())
        assertFalse(batch.hasAnyTrackedState(a))
        assertFalse(batch.hasAnyTrackedState(b))
    }

    @Test
    fun cancellationAfterCommitOrFlushSchedulesAuthoritativeReconciliationAndPeersRecover() = runBlocking {
        // Case 1: Cancelled during delay after commit succeeded.
        val pending1 = ConcurrentHashMap<Pair<String, String>, Long>()
        val batch1 = TodoCompletionBatch()
        val mutex1 = Mutex()
        val delayEntered = CompletableDeferred<Unit>()
        val todoFallback1 = AtomicInteger(0)
        val reminderFallback1 = AtomicInteger(0)
        val a = "p1" to "a"
        val job1 = launch(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending1,
                token = 1L,
                batch = batch1,
                useBatch = true,
                delayMs = 350L,
                nowMs = { 0L },
                delay = {
                    delayEntered.complete(Unit)
                    CompletableDeferred<Unit>().await()
                },
                commit = { onCommitted -> onCommitted(); true },
                withRefreshLock = { block -> mutex1.withLock { block() } },
                refreshTodoLocked = {},
                refreshTodo = {},
                reconcileReminders = {},
                scheduleTodoReconcile = { todoFallback1.incrementAndGet() },
                scheduleReminderReconcile = { reminderFallback1.incrementAndGet() },
            )
        }
        delayEntered.await()
        job1.cancel()
        job1.join()
        assertEquals(1, todoFallback1.get())
        assertEquals(1, reminderFallback1.get())
        assertTrue(pending1.isEmpty())
        assertFalse(batch1.hasAnyTrackedState(a))

        // Case 2: Cancelled during drain flush; peer B must recover and reconcile authoritatively.
        val pending2 = ConcurrentHashMap<Pair<String, String>, Long>()
        val batch2 = TodoCompletionBatch()
        val mutex2 = Mutex()
        val b = "p1" to "b"
        val aReady = CompletableDeferred<Unit>()
        val bReady = CompletableDeferred<Unit>()
        val aEnteredFlush = CompletableDeferred<Unit>()
        val aFlushCancelGate = CompletableDeferred<Unit>()
        val todoFallback2 = AtomicInteger(0)
        val reminderFallback2 = AtomicInteger(0)
        val peerRefreshes = AtomicInteger(0)

        val drainer = launch(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending2,
                token = 10L,
                batch = batch2,
                useBatch = true,
                delayMs = 0L,
                nowMs = { 0L },
                delay = {},
                commit = { onCommitted -> onCommitted(); true },
                withRefreshLock = { block ->
                    aReady.complete(Unit)
                    bReady.await()
                    mutex2.withLock { block() }
                },
                refreshTodoLocked = {
                    aEnteredFlush.complete(Unit)
                    aFlushCancelGate.await()
                },
                refreshTodo = {},
                reconcileReminders = {},
                scheduleTodoReconcile = { todoFallback2.incrementAndGet() },
                scheduleReminderReconcile = { reminderFallback2.incrementAndGet() },
            )
        }
        val peer = async(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = b,
                pendingTodos = pending2,
                token = 11L,
                batch = batch2,
                useBatch = true,
                delayMs = 0L,
                nowMs = { 0L },
                delay = {},
                commit = { onCommitted -> onCommitted(); true },
                withRefreshLock = { block ->
                    aReady.await()
                    bReady.complete(Unit)
                    aEnteredFlush.await()
                    mutex2.withLock { block() }
                },
                refreshTodoLocked = { peerRefreshes.incrementAndGet() },
                refreshTodo = { peerRefreshes.incrementAndGet() },
                reconcileReminders = {},
                scheduleTodoReconcile = {},
                scheduleReminderReconcile = {},
            )
        }
        aEnteredFlush.await()
        drainer.cancel()
        drainer.join()
        assertTrue(peer.await())
        assertEquals(1, todoFallback2.get())
        assertEquals(1, reminderFallback2.get())
        assertEquals(1, peerRefreshes.get())
        assertTrue(pending2.isEmpty())
        assertFalse(batch2.hasAnyTrackedState(a))
        assertFalse(batch2.hasAnyTrackedState(b))

        // Case 3: Cancelled inside commit after onCommitted() fired.
        val todoFallback3 = AtomicInteger(0)
        val reminderFallback3 = AtomicInteger(0)
        val cancelledDuringCommit = runCatching {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending1,
                token = 12L,
                batch = batch1,
                useBatch = true,
                delayMs = 0L,
                nowMs = { 0L },
                delay = {},
                commit = { onCommitted ->
                    onCommitted()
                    throw CancellationException("timeout after commit")
                },
                withRefreshLock = { block -> mutex1.withLock { block() } },
                refreshTodoLocked = {},
                refreshTodo = {},
                reconcileReminders = {},
                scheduleTodoReconcile = { todoFallback3.incrementAndGet() },
                scheduleReminderReconcile = { reminderFallback3.incrementAndGet() },
            )
        }
        assertTrue(cancelledDuringCommit.exceptionOrNull() is CancellationException)
        assertEquals(1, todoFallback3.get())
        assertEquals(1, reminderFallback3.get())
        assertTrue(pending1.isEmpty())
    }

    @Test
    fun earlyRemovalAndLateFinallyNeverClobbersNewerSameKeyInvocation() = runBlocking {
        val pending = ConcurrentHashMap<Pair<String, String>, Long>()
        val batch = TodoCompletionBatch()
        val mutex = Mutex()
        val t1SuspendedInRefresh = CompletableDeferred<Unit>()
        val t1ReleaseRefresh = CompletableDeferred<Unit>()
        val t2DelayEntered = CompletableDeferred<Unit>()
        val t2ReleaseDelay = CompletableDeferred<Unit>()
        val t2Refreshes = AtomicInteger(0)
        val t2Reminders = AtomicInteger(0)
        val t1Fallback = AtomicInteger(0)
        val a = "p1" to "a"

        // T1 is rejected, removes its own token early, then cancels while suspended in refreshTodo.
        val t1 = launch(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending,
                token = 1L,
                batch = batch,
                useBatch = true,
                delayMs = 350L,
                nowMs = { 0L },
                delay = {},
                commit = { false },
                withRefreshLock = { block -> mutex.withLock { block() } },
                refreshTodoLocked = {},
                refreshTodo = {
                    t1SuspendedInRefresh.complete(Unit)
                    t1ReleaseRefresh.await()
                },
                reconcileReminders = {},
                scheduleTodoReconcile = { t1Fallback.incrementAndGet() },
                scheduleReminderReconcile = {},
            )
        }
        t1SuspendedInRefresh.await()
        assertNull(pending[a])

        // While T1 is suspended in refreshTodo, T2 starts for the same key with token 2.
        val t2 = async(start = CoroutineStart.UNDISPATCHED) {
            runConfirmedTodoCompletion(
                key = a,
                pendingTodos = pending,
                token = 2L,
                batch = batch,
                useBatch = true,
                delayMs = 350L,
                nowMs = { 0L },
                delay = {
                    t2DelayEntered.complete(Unit)
                    t2ReleaseDelay.await()
                },
                commit = { onCommitted -> onCommitted(); true },
                withRefreshLock = { block -> mutex.withLock { block() } },
                refreshTodoLocked = { t2Refreshes.incrementAndGet() },
                refreshTodo = { t2Refreshes.incrementAndGet() },
                reconcileReminders = { t2Reminders.incrementAndGet() },
                scheduleTodoReconcile = { throw AssertionError("unexpected fallback refresh") },
                scheduleReminderReconcile = { throw AssertionError("unexpected fallback reminder") },
            )
        }
        t2DelayEntered.await()
        assertEquals(2L, pending[a])
        assertTrue(batch.hasAnyTrackedState(a))

        // T1 is cancelled and executes finally; T2's pending entry and batch state must stay intact.
        t1.cancel()
        t1.join()
        assertEquals(1, t1Fallback.get())
        assertEquals(2L, pending[a])
        assertTrue(batch.hasAnyTrackedState(a))

        // T2 proceeds and completes cleanly.
        t2ReleaseDelay.complete(Unit)
        assertTrue(t2.await())
        assertEquals(1, t2Refreshes.get())
        assertEquals(1, t2Reminders.get())
        assertTrue(pending.isEmpty())
        assertFalse(batch.hasAnyTrackedState(a))
    }
}
