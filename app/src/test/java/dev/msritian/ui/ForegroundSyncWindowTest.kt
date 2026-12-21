package dev.msritian.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ForegroundSyncWindowTest {
    @get:Rule val folder = TemporaryFolder()
    private var job = SupervisorJob()
    private fun newStore() = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) {
        folder.root.resolve("offline.preferences_pb")
    }
    private val store by lazy { newStore() }
    @After fun close() = runBlocking { job.cancelAndJoin() }

    private fun at(utc: String) = Clock.fixed(Instant.parse(utc), ZoneOffset.ofHours(-8))
    private suspend fun open(clock: Clock, success: Long = 0L) =
        ForegroundSyncWindow.claim(store, "sample", ForegroundSyncWindow.current(clock), clock, success)

    @Test fun fourSixHourWindowsAreInclusiveInIndiaRegardlessOfDeviceZone() = runBlocking {
        assertTrue(open(at("2026-12-31T18:29:59.999Z")))
        assertTrue(open(at("2026-12-31T18:30:00Z")))
        assertFalse(open(at("2027-01-01T00:29:59.999Z")))
        assertTrue(open(at("2027-01-01T00:30:00Z")))
        assertFalse(open(at("2027-01-01T06:29:59.999Z")))
        assertTrue(open(at("2027-01-01T06:30:00Z")))
        assertFalse(open(at("2027-01-01T12:29:59.999Z")))
        assertTrue(open(at("2027-01-01T12:30:00Z")))
        assertFalse(open(at("2027-01-01T18:29:59.999Z")))
        assertTrue(open(at("2027-01-01T18:30:00Z")))
    }

    @Test fun manualSuccessCountsEvenBeforeDashboardObservesIt() = runBlocking {
        val noon = at("2026-12-20T06:30:00Z")
        assertFalse(open(noon, noon.millis()))
        store.edit { it[lastPortalSyncKey("sample")] = noon.millis() }
        assertFalse(open(at("2026-12-20T12:29:59Z")))
        assertTrue(open(at("2026-12-20T12:30:00Z")))
        assertTrue(open(at("2026-12-20T18:30:00Z")))
    }

    @Test fun interruptedAttemptSurvivesReopeningWithoutSuccess() = runBlocking {
        val morning = at("2026-12-20T01:00:00Z")
        assertTrue(open(morning))
        job.cancelAndJoin()
        job = SupervisorJob()
        val reopened = newStore()
        val window = ForegroundSyncWindow.current(morning)
        repeat(3) { assertFalse(ForegroundSyncWindow.claim(reopened, "sample", window, morning, 0L)) }
        assertTrue(ForegroundSyncWindow.claim(reopened, "second", window, morning, 0L))
    }

    @Test fun concurrentOpensAndFailureNeverRetryWithinWindow() = runBlocking {
        val morning = at("2026-12-20T06:29:59Z")
        val attempts = List(8) { async { open(morning) } }.awaitAll()
        assertEquals(1, attempts.count { it })
        assertFalse(open(morning))
        assertTrue(open(at("2026-12-20T06:30:00Z")))
    }

    @Test fun staleOpenCannotCatchUpInAnotherWindow() = runBlocking {
        val morning = at("2026-12-20T06:29:59Z")
        val noon = at("2026-12-20T06:30:00Z")
        assertFalse(ForegroundSyncWindow.claim(store, "sample", ForegroundSyncWindow.current(morning), noon, 0L))
        assertTrue(open(noon))
    }
}
