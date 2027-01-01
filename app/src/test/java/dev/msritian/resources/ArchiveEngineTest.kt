package dev.msritian.resources

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ArchiveEngineTest {
    private val fy = ArchiveRoute("fy", "1")
    private val mat = ArchiveRoute("mat", "1")
    private val index = ArchiveIndex(sequenceOf(
        "route|B.E.|fy|1|ZZ11",
        "route|B.E.|mat|1|ZZ12",
        "route|B.E.|me|1|ZZ13",
        "route|B.E.|phy|other|",
        "route|MCA|mca|1|ZZ14",
        "paper|synthetic0001|B.E.|2|ZZ22|Updated subject|EIE|mat|1",
    ))
    private val plan = ArchivePlan("B.E.", listOf(fy, mat), "EIE")
    private val paper = ArchivePaper("synthetic0000", "Subject", "ZZ11", listOf(1), "May 2026",
        "SEE", "sample.pdf", 0, setOf("B.E."))

    private class Store : ArchiveStore {
        val data = ConcurrentHashMap<ArchiveRoute, CachedListing>()
        override suspend fun read(route: ArchiveRoute) = data[route]
        override suspend fun write(route: ArchiveRoute, papers: List<ArchivePaper>) {
            data[route] = CachedListing(papers, 100)
        }
    }

    @Test fun departmentalFirstYearAndExactCourseRouting() {
        val branch = ResourceBranch("EIE", "Synthetic", "eie")
        assertEquals(listOf(fy, mat), index.plan(branch, 1).routes)
        assertEquals("https://msrit-question-papers.vercel.app/?dept=mat&year=1", mat.url)
        assertEquals(listOf(fy, mat, ArchiveRoute("me", "1")), index.plan(branch, 1, setOf("zz13")).routes)
        assertEquals(listOf(ArchiveRoute("phy", "other")), index.unclassified("B.E.").routes)
        assertThrows(IllegalArgumentException::class.java) { ArchiveRoute("../cache", "1") }
    }

    @Test fun cachedAndLiveMergeInSourceOrderWithoutGroupCollisions() = runBlocking {
        val store = Store()
        val ready = CompletableDeferred<Unit>()
        val engine = ArchiveEngine(index, store, { route ->
            if (route == mat) {
                ready.complete(Unit)
                listOf(paper.copy(subject = "Duplicate"), paper.copy(id = "synthetic0002"))
            } else {
                ready.await()
                delay(30)
                listOf(paper)
            }
        }, { 101 })
        val events = withTimeout(3000) { engine.listings(plan).toList() }
        assertEquals(listOf(1, 0), events.map { it.pending })
        assertEquals(listOf(fy, mat), events.last().papers.map { it.source })
        assertEquals(2, events.last().papers.archiveSubjects().size)
        assertEquals(events.last(), engine.listings(plan).toList().single())
    }

    @Test fun staleAndForcedRefreshRetainFailedSourceOnly() = runBlocking {
        val store = Store()
        store.write(fy, listOf(paper))
        store.write(mat, listOf(paper.copy(id = "synthetic0001")))
        val engine = ArchiveEngine(index, store, { route ->
            if (route == mat) throw IOException()
            listOf(paper.copy(subject = "New"))
        }, { 100 + 86_400_000L })
        val events = engine.listings(plan).toList()
        assertEquals("Subject", events.first().papers.first().subject)
        assertEquals("New", events.last().papers.first().subject)
        assertEquals("Updated subject", events.last().papers.last().subject)
        assertEquals(setOf(mat), events.last().failed)
        val empty = ArchiveEngine(index, store, { emptyList() }, { 102 })
        assertEquals(setOf(fy, mat), empty.listings(plan, true).last().failed)
        assertEquals("New", store.data[fy]!!.papers.single().subject)
    }

    @Test fun correctionsPrecedeProgrammeBranchAndSemesterChecks() = runBlocking {
        val store = Store()
        store.write(mat, listOf(paper.copy(id = "synthetic0001"), paper.copy(programmes = setOf("M.Tech"))))
        val engine = ArchiveEngine(index, store, { emptyList() }, { 101 })
        val corrected = engine.listings(plan.copy(semester = 2)).last().papers.single()
        assertEquals("ZZ22", corrected.codes)
        assertEquals(listOf(2), corrected.semesters)
        assertTrue(engine.listings(plan.copy(branch = "CV")).last().papers.isEmpty())
        assertTrue(engine.listings(plan.copy(semester = 1)).last().papers.isEmpty())
    }

    @Test fun manualRetryReplacesOfflineRowsAndClearsFailures() = runBlocking {
        val store = Store()
        store.write(fy, listOf(paper))
        var online = false
        val corrected = paper.copy(subject = "Revised")
        val engine = ArchiveEngine(index, store, {
            if (!online) throw IOException()
            listOf(corrected)
        }, { 101 })
        val offline = engine.listings(plan, force = true).last()
        assertEquals(setOf(fy, mat), offline.failed)
        assertEquals("Subject", offline.papers.single().subject)
        online = true
        val events = engine.listings(plan, force = true).toList()
        assertEquals(offline.papers, events.first().papers)
        assertTrue(events.last().failed.isEmpty())
        assertEquals("Revised", events.last().papers.single().subject)
        assertEquals("Revised", store.read(fy)!!.papers.single().subject)
    }

    @Test fun oldCacheIsImmediatelyVisibleOfflineAndRetried() = runBlocking {
        val store = Store()
        store.write(fy, listOf(paper.copy(programmes = emptySet())))
        val engine = ArchiveEngine(index, store, { throw IOException() }, { 101 })
        val events = engine.listings(plan).toList()
        assertEquals(2, events.first().pending)
        assertEquals(listOf(paper.id), events.first().papers.map { it.id })
        assertEquals(events.first().papers, events.last().papers)
        assertEquals(setOf(fy, mat), events.last().failed)
    }

    @Test fun rejectedRefreshReportsReasonAndRetainsCachedRows() = runBlocking {
        val store = Store()
        store.write(fy, listOf(paper))
        for ((error, expected) in listOf(ListingTooLarge() to ListingProblem.TOO_LARGE,
            IncompleteListing() to ListingProblem.INCOMPLETE)) {
            val engine = ArchiveEngine(index, store, { throw error })
            val result = engine.listings(plan.copy(routes = listOf(fy)), force = true).last()
            assertEquals(expected, result.problem)
            assertEquals(fy, result.problemRoute)
            assertEquals(listOf(paper.id), result.papers.map { it.id })
            assertEquals(listOf(paper), store.data.getValue(fy).papers)
        }
    }

    @Test fun storageFailureDoesNotDiscardFreshPapers() = runBlocking {
        val broken = object : ArchiveStore {
            override suspend fun read(route: ArchiveRoute): CachedListing = throw IOException()
            override suspend fun write(route: ArchiveRoute, papers: List<ArchivePaper>): Unit = throw IOException()
        }
        val result = ArchiveEngine(index, broken, { listOf(paper) }).listings(plan).last()
        assertEquals(paper.id, result.papers.single().id)
        assertTrue(result.failed.isEmpty())
    }

    @Test fun cancelledFetchDoesNotWaitForMissingResult() = runBlocking {
        val engine = ArchiveEngine(index, Store(), { throw kotlinx.coroutines.CancellationException("stopped") })
        try {
            withTimeout(2000) { engine.listings(plan).last() }
            fail("Expected cancellation")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertEquals("stopped", e.message)
        }
    }

    @Test fun cancelledPlanDoesNotOwnNewPlanPermits() = runBlocking {
        val active = AtomicInteger()
        val ready = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val slow = ArchiveEngine(index, Store(), {
            withContext(NonCancellable) {
                if (active.incrementAndGet() == 3) ready.complete(Unit)
                finish.await()
            }
            listOf(paper)
        })
        val old = launch { slow.listings(plan.copy(routes = listOf(fy, mat, ArchiveRoute("me", "1")))).last() }
        try {
            withTimeout(3000) { ready.await() }
            old.cancel()
            val current = ArchiveEngine(index, Store(), { listOf(paper) })
            assertEquals(1, withTimeout(3000) { current.listings(plan).last() }.papers.size)
        } finally {
            finish.complete(Unit)
            old.cancel()
        }
    }

    @Test fun burstUpdatesCoalesceWithoutLosingRowsOrRouteOrder() = runBlocking {
        val routes = (1..100).map { ArchiveRoute("dept$it", "1") }
        val engine = ArchiveEngine(index, Store(), { route ->
            listOf(paper.copy(id = "synthetic-${route.department}"))
        })
        val snapshots = withTimeout(5000) { engine.listings(plan.copy(routes = routes)).toList() }
        assertEquals(99, snapshots.first().pending)
        assertTrue(snapshots.size < routes.size)
        assertEquals(0, snapshots.last().pending)
        assertEquals(routes, snapshots.last().papers.map { it.source })
    }

    @Test fun simultaneousRequestsAreBounded() = runBlocking {
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val engine = ArchiveEngine(index, Store(), {
            val count = active.incrementAndGet()
            maximum.updateAndGet { old -> maxOf(old, count) }
            delay(25)
            active.decrementAndGet()
            listOf(paper)
        })
        val routes = listOf("fy", "mat", "hum", "me", "cse", "phy").map { ArchiveRoute(it, "1") }
        assertEquals(0, engine.listings(plan.copy(routes = routes)).last().pending)
        assertTrue(maximum.get() in 1..3)
    }
}
