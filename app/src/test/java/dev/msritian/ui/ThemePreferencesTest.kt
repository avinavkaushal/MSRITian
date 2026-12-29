package dev.msritian.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class FakePreferencesDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {
    private val backing = MutableStateFlow(initial)
    @Volatile var readFailure: (() -> IOException?)? = null
    @Volatile var writeFailure: IOException? = null
    @Volatile var beforeCommit: (suspend (Preferences) -> Unit)? = null
    @Volatile var beforeEmit: (suspend (Preferences) -> Unit)? = null

    override val data: Flow<Preferences> = flow {
        readFailure?.invoke()?.let { throw it }
        backing.collect { prefs ->
            beforeEmit?.invoke(prefs)
            emit(prefs)
        }
    }

    var afterPublish: suspend () -> Unit = {}

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        beforeCommit?.invoke(backing.value)
        writeFailure?.let { throw it }
        val updated = transform(backing.value.toMutablePreferences())
        backing.value = updated
        afterPublish()
        return updated
    }

    fun emitDirect(prefs: Preferences) {
        backing.value = prefs
    }

    fun current(): Preferences = backing.value
}

class ThemePreferencesTest {
    @Test
    fun coldStartWithHigherStoredSequenceAndDelayedReadPreservesExplicitUserChoice() = runBlocking {
        val store = FakePreferencesDataStore(
            mutablePreferencesOf(accentPrefKey to "GREEN", legacyAccentSeqPrefKey to 10L),
        )
        val cache = InMemoryThemeCache() // Missing cache on cold start
        val tracker = ThemeWriteTracker()
        val readGate = CompletableDeferred<Unit>()
        val writeGate = CompletableDeferred<Unit>()
        store.beforeEmit = { readGate.await() }
        store.beforeCommit = { writeGate.await() }

        val controller = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })
        val observed = mutableListOf<AccentColor>()
        val observerJob = launch(start = CoroutineStart.UNDISPATCHED) {
            controller.observeAccent().take(2).toList(observed)
        }

        // User picks PINK before delayed initial read completes:
        val token = controller.beginAccentSelection(AccentColor.PINK)
        val writeJob = async { controller.persistAccentSelection(AccentColor.PINK, token) }

        // Release delayed initial GREEN (seq=10) read — must NOT overwrite PINK:
        readGate.complete(Unit)
        assertEquals(AccentColor.PINK, controller.accent.value)

        // Release delayed persistence — must write PINK and remove legacy seq key:
        store.beforeEmit = null
        writeGate.complete(Unit)
        assertEquals(PersistOutcome.WRITTEN, writeJob.await())
        withTimeout(5_000) { observerJob.join() }

        assertEquals("PINK", store.current()[accentPrefKey])
        assertNull(store.current()[legacyAccentSeqPrefKey])
        assertEquals(AccentColor.PINK, controller.accent.value)
        assertFalse(cache.readAccent()!!.pending)

        // Cold restart with brand-new tracker preserves PINK:
        val cold = ThemePreferenceController(store, cache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(AccentColor.PINK, cold.accent.value)
        assertEquals(AccentColor.PINK, cold.observeAccent().first())
    }

    @Test
    fun outdatedCacheSequenceAllowsNewerUserChoiceAndDataStoreRefreshesWhenIdle() = runBlocking {
        val store = FakePreferencesDataStore(
            mutablePreferencesOf(themePrefKey to "DARK", legacyThemeSeqPrefKey to 10L),
        )
        val cache = InMemoryThemeCache().apply {
            writeAppearance(Appearance.SYSTEM, writeId = "old-2", pending = false)
        }
        val controller = ThemePreferenceController(store, cache, ThemeWriteTracker(), retryDelayMillis = { 0L })

        // User explicitly selects LIGHT despite outdated cache and stored legacy seq=10:
        val token = controller.beginAppearanceSelection(Appearance.LIGHT)
        assertEquals(PersistOutcome.WRITTEN, controller.persistAppearanceSelection(Appearance.LIGHT, token))
        assertEquals("LIGHT", store.current()[themePrefKey])
        assertNull(store.current()[legacyThemeSeqPrefKey])
        assertEquals(Appearance.LIGHT, controller.appearance.value)

        // Separate idle controller with outdated non-pending cache adopts durable DataStore value:
        val staleCache = InMemoryThemeCache().apply {
            writeAppearance(Appearance.SYSTEM, writeId = "old-1", pending = false)
        }
        val idle = ThemePreferenceController(store, staleCache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(Appearance.LIGHT, idle.observeAppearance().first())
        assertEquals(Appearance.LIGHT, staleCache.readAppearance()?.value)
        assertFalse(staleCache.readAppearance()!!.pending)
    }

    @Test
    fun sameCollectorRecoversFromRepeatedTransientReadErrors() = runBlocking {
        val backing = MutableStateFlow(mutablePreferencesOf(accentPrefKey to "GREEN"))
        var attempts = 0
        val flakyStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                attempts++
                if (attempts <= 2) throw IOException("Transient failure #$attempts")
                backing.collect { emit(it) }
            }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                backing.value
        }
        val cache = InMemoryThemeCache().apply {
            writeAccent(AccentColor.TEAL, writeId = "prev", pending = false)
        }
        val controller = ThemePreferenceController(flakyStore, cache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        val recovered = withTimeout(5_000) {
            controller.observeAccent().first { it == AccentColor.GREEN }
        }
        assertEquals(AccentColor.GREEN, recovered)
        assertEquals(3, attempts)
    }

    @Test
    fun observerRespectsCoroutineCancellationDuringReadErrorRetry() = runBlocking {
        var attempts = 0
        val failingStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                attempts++
                throw IOException("Persistent failure #$attempts")
            }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                emptyPreferences()
        }
        val controller = ThemePreferenceController(failingStore, InMemoryThemeCache(), ThemeWriteTracker(), retryDelayMillis = { 60_000L })
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            controller.observeAccent().collect { }
        }
        assertEquals(1, attempts)
        job.cancel()
        withTimeout(5_000) { job.join() }
        assertTrue(job.isCancelled)
    }

    @Test
    fun rapidConsecutiveAndInterleavedSelectionsReturnExplicitOutcomes() = runBlocking {
        val store = FakePreferencesDataStore(
            mutablePreferencesOf(
                themePrefKey to "DARK",
                legacyThemeSeqPrefKey to 99L,
                accentPrefKey to "GREEN",
                legacyAccentSeqPrefKey to 99L,
            ),
        )
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val controller = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })

        val a1 = controller.beginAppearanceSelection(Appearance.LIGHT)
        val c1 = controller.beginAccentSelection(AccentColor.PINK)
        val a2 = controller.beginAppearanceSelection(Appearance.SYSTEM)
        val c2 = controller.beginAccentSelection(AccentColor.YELLOW)
        val c3 = controller.beginAccentSelection(AccentColor.MONOCHROME)

        assertEquals(PersistOutcome.SUPERSEDED, controller.persistAppearanceSelection(Appearance.LIGHT, a1))
        assertEquals(PersistOutcome.SUPERSEDED, controller.persistAccentSelection(AccentColor.PINK, c1))
        assertEquals(PersistOutcome.SUPERSEDED, controller.persistAccentSelection(AccentColor.YELLOW, c2))
        assertEquals(PersistOutcome.WRITTEN, controller.persistAppearanceSelection(Appearance.SYSTEM, a2))
        assertEquals(PersistOutcome.WRITTEN, controller.persistAccentSelection(AccentColor.MONOCHROME, c3))

        assertEquals("SYSTEM", store.current()[themePrefKey])
        assertEquals("MONOCHROME", store.current()[accentPrefKey])
        assertNull(store.current()[legacyThemeSeqPrefKey])
        assertNull(store.current()[legacyAccentSeqPrefKey])
        assertFalse(tracker.appearance.hasInFlight())
        assertFalse(tracker.accent.hasInFlight())
    }

    @Test
    fun cancellationAndWriteFailureNeverLeaveInFlightStuckAndPreserveSelection() = runBlocking {
        val store = FakePreferencesDataStore(mutablePreferencesOf(accentPrefKey to "GREEN"))
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val controller = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })

        // Cancel while suspended inside write:
        val gate = CompletableDeferred<Unit>()
        store.beforeCommit = { gate.await() }
        val t1 = controller.beginAccentSelection(AccentColor.PINK)
        val cancelledJob = launch(start = CoroutineStart.UNDISPATCHED) {
            controller.persistAccentSelection(AccentColor.PINK, t1)
        }
        assertTrue(tracker.accent.hasInFlight())
        cancelledJob.cancel(CancellationException("Model destroyed"))
        withTimeout(5_000) { cancelledJob.join() }
        assertFalse(tracker.accent.hasInFlight())
        assertTrue(cache.readAccent()!!.pending)
        assertEquals(AccentColor.PINK, cache.readAccent()?.value)

        // IOException on subsequent write also clears in-flight cleanly:
        store.beforeCommit = null
        store.writeFailure = IOException("Disk full")
        val t2 = controller.beginAccentSelection(AccentColor.RED)
        var failed = false
        try {
            controller.persistAccentSelection(AccentColor.RED, t2)
        } catch (_: IOException) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(tracker.accent.hasInFlight())
        assertEquals(AccentColor.RED, cache.readAccent()?.value)
        assertTrue(cache.readAccent()!!.pending)

        // Later recovery write succeeds cleanly:
        store.writeFailure = null
        val t3 = controller.beginAccentSelection(AccentColor.ORANGE)
        assertEquals(PersistOutcome.WRITTEN, controller.persistAccentSelection(AccentColor.ORANGE, t3))
        assertEquals("ORANGE", store.current()[accentPrefKey])
        assertFalse(cache.readAccent()!!.pending)
    }

    @Test
    fun resetDuringPendingWritesPreventsStaleResurrectionAndAllowsNewSelection() = runBlocking {
        val store = FakePreferencesDataStore(emptyPreferences())
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val writeGate = CompletableDeferred<Unit>()
        store.beforeCommit = { writeGate.await() }

        val controller = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })
        val t1 = controller.beginAccentSelection(AccentColor.PURPLE)
        val t2 = controller.beginAccentSelection(AccentColor.RED)
        val w1 = async(start = CoroutineStart.UNDISPATCHED) { controller.persistAccentSelection(AccentColor.PURPLE, t1) }
        val w2 = async(start = CoroutineStart.UNDISPATCHED) { controller.persistAccentSelection(AccentColor.RED, t2) }

        // Simulate environment reset (cache cleared + tracker epoch bumped + DataStore cleared):
        cache.clear()
        tracker.reset()
        store.beforeCommit = null
        store.emitDirect(emptyPreferences())
        writeGate.complete(Unit)

        assertEquals(PersistOutcome.SUPERSEDED, w1.await())
        assertEquals(PersistOutcome.SUPERSEDED, w2.await())
        assertNull(store.current()[accentPrefKey])
        assertNull(cache.readAccent())
        assertFalse(tracker.accent.hasInFlight())

        // Recreated controller starts at defaults and accepts a fresh post-reset selection:
        val afterReset = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })
        assertEquals(AccentColor.BLUE, afterReset.accent.value)
        assertEquals(AccentColor.BLUE, afterReset.observeAccent().first())

        val t3 = afterReset.beginAccentSelection(AccentColor.TEAL)
        assertEquals(PersistOutcome.WRITTEN, afterReset.persistAccentSelection(AccentColor.TEAL, t3))
        assertEquals("TEAL", store.current()[accentPrefKey])
    }

    @Test
    fun multipleActiveControllersStaySynchronizedAndSurviveOneClosing() = runBlocking {
        val store = FakePreferencesDataStore(emptyPreferences())
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val first = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })
        val second = ThemePreferenceController(store, cache, tracker, retryDelayMillis = { 0L })

        val seenBySecond = mutableListOf<AccentColor>()
        val secondJob = launch(start = CoroutineStart.UNDISPATCHED) {
            second.observeAccent().take(2).toList(seenBySecond)
        }

        val token = first.beginAccentSelection(AccentColor.PINK)
        assertEquals(PersistOutcome.WRITTEN, first.persistAccentSelection(AccentColor.PINK, token))
        withTimeout(5_000) { secondJob.join() }

        assertEquals(AccentColor.PINK, second.accent.value)
        assertEquals(AccentColor.PINK, seenBySecond.last())
        assertFalse(cache.readAccent()!!.pending)
    }

    @Test
    fun missingKeysInvalidValuesAndLegacyEntriesHandledCleanly() = runBlocking {
        val emptyController = ThemePreferenceController(FakePreferencesDataStore(), InMemoryThemeCache(), ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(Appearance.SYSTEM, emptyController.observeAppearance().first())
        assertEquals(AccentColor.BLUE, emptyController.observeAccent().first())

        val invalidStore = FakePreferencesDataStore(mutablePreferencesOf(themePrefKey to "SEPIA", accentPrefKey to "NEON"))
        val invalidController = ThemePreferenceController(invalidStore, InMemoryThemeCache(), ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(Appearance.SYSTEM, invalidController.observeAppearance().first())
        assertEquals(AccentColor.BLUE, invalidController.observeAccent().first())

        val legacyStore = FakePreferencesDataStore(mutablePreferencesOf(themePrefKey to "DARK"))
        val legacyCache = InMemoryThemeCache()
        val legacyController = ThemePreferenceController(legacyStore, legacyCache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(Appearance.DARK, legacyController.observeAppearance().first())
        assertEquals(AccentColor.BLUE, legacyController.observeAccent().first())
        assertEquals(Appearance.DARK, legacyCache.readAppearance()?.value)
    }

    @Test
    fun cacheLostAfterCompletedWriteRecoversFromDataStore() = runBlocking {
        val store = FakePreferencesDataStore(emptyPreferences())
        val firstCache = InMemoryThemeCache()
        val first = ThemePreferenceController(store, firstCache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        val t = first.beginAccentSelection(AccentColor.ORANGE)
        assertEquals(PersistOutcome.WRITTEN, first.persistAccentSelection(AccentColor.ORANGE, t))

        val wipedCache = InMemoryThemeCache()
        val reopened = ThemePreferenceController(store, wipedCache, ThemeWriteTracker(), retryDelayMillis = { 0L })
        assertEquals(AccentColor.ORANGE, reopened.observeAccent().first())
        assertEquals(AccentColor.ORANGE, wipedCache.readAccent()?.value)
    }

    @Test
    fun bothFieldsReachOtherControllerBeforeEditReturns() = runBlocking {
        val store = FakePreferencesDataStore()
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val writer = ThemePreferenceController(store, cache, tracker)
        val reader = ThemePreferenceController(store, cache, tracker)
        val accents = async(start = CoroutineStart.UNDISPATCHED) { reader.observeAccent().take(2).toList() }
        val pink = writer.beginAccentSelection(AccentColor.PINK)
        store.afterPublish = { withTimeout(5000) { accents.await() } }
        writer.persistAccentSelection(AccentColor.PINK, pink)
        assertEquals(AccentColor.PINK, accents.await().last())
        assertEquals(AccentColor.PINK, reader.accent.value)

        val modes = async(start = CoroutineStart.UNDISPATCHED) { reader.observeAppearance().take(2).toList() }
        val dark = writer.beginAppearanceSelection(Appearance.DARK)
        store.afterPublish = { withTimeout(5000) { modes.await() } }
        writer.persistAppearanceSelection(Appearance.DARK, dark)
        assertEquals(Appearance.DARK, modes.await().last())
    }

    @Test
    fun pendingWriteRecoversOnReopenWithoutAnotherSelection() = runBlocking {
        val store = FakePreferencesDataStore(mutablePreferencesOf(accentPrefKey to "GREEN"))
        val cache = InMemoryThemeCache()
        val first = ThemePreferenceController(store, cache, ThemeWriteTracker()) { 0L }
        val token = first.beginAccentSelection(AccentColor.PINK)
        store.writeFailure = IOException("Unavailable")
        try {
            first.persistAccentSelection(AccentColor.PINK, token)
            error("Expected write failure")
        } catch (_: IOException) { }
        store.writeFailure = null
        val reopened = ThemePreferenceController(store, cache, ThemeWriteTracker()) { 0L }
        assertEquals(AccentColor.PINK, reopened.observeAccent().first())
        assertEquals("PINK", store.current()[accentPrefKey])
        assertFalse(cache.readAccent()!!.pending)
    }

    @Test
    fun rapidSelectionsSurviveDelayedSnapshotAndWriterClosing() = runBlocking {
        val store = FakePreferencesDataStore(mutablePreferencesOf(accentPrefKey to "GREEN"))
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        val writer = ThemePreferenceController(store, cache, tracker)
        val reader = ThemePreferenceController(store, cache, tracker)
        val gate = CompletableDeferred<Unit>()
        store.beforeEmit = { gate.await() }
        val observed = async(start = CoroutineStart.UNDISPATCHED) { reader.observeAccent().take(2).toList() }
        val pink = writer.beginAccentSelection(AccentColor.PINK)
        val published = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        store.afterPublish = { published.complete(Unit); finish.await() }
        val oldWrite = launch { writer.persistAccentSelection(AccentColor.PINK, pink) }
        withTimeout(5000) { published.await() }
        val teal = reader.beginAccentSelection(AccentColor.TEAL)
        oldWrite.cancel()
        oldWrite.join()
        assertTrue(tracker.accent.hasInFlight())
        store.afterPublish = {}
        reader.persistAccentSelection(AccentColor.TEAL, teal)
        gate.complete(Unit)
        assertEquals(listOf(AccentColor.TEAL, AccentColor.TEAL), withTimeout(5000) { observed.await() })
        assertEquals(AccentColor.TEAL, writer.accent.value)
        assertEquals("TEAL", store.current()[accentPrefKey])
    }

    @Test
    fun sameSessionRetriesTransientFailureAndRecreationResumesCancelledAppearance() = runBlocking {
        val store = FakePreferencesDataStore()
        val cache = InMemoryThemeCache()
        val tracker = ThemeWriteTracker()
        var retries = 0
        val first = ThemePreferenceController(store, cache, tracker) {
            retries++
            store.writeFailure = null
            0L
        }
        store.writeFailure = IOException("Temporary")
        val pink = first.beginAccentSelection(AccentColor.PINK)
        first.persistAccentSelection(AccentColor.PINK, pink)
        assertEquals(1, retries)
        assertEquals("PINK", store.current()[accentPrefKey])

        val gate = CompletableDeferred<Unit>()
        store.beforeCommit = { gate.await() }
        val dark = first.beginAppearanceSelection(Appearance.DARK)
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            first.persistAppearanceSelection(Appearance.DARK, dark)
        }
        job.cancel()
        job.join()
        store.beforeCommit = null
        val second = ThemePreferenceController(store, cache, tracker)
        assertEquals(Appearance.DARK, second.observeAppearance().first())
        assertEquals("DARK", store.current()[themePrefKey])
        assertFalse(cache.readAppearance()!!.pending)
        assertEquals(AccentColor.PINK, second.accent.value)
    }
}
