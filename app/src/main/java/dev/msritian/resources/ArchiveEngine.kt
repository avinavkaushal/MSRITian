package dev.msritian.resources

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.selects.onTimeout
import java.util.concurrent.atomic.AtomicInteger

internal data class CachedListing(val papers: List<ArchivePaper>, val savedAt: Long)

internal interface ArchiveStore {
    suspend fun read(route: ArchiveRoute): CachedListing?
    suspend fun write(route: ArchiveRoute, papers: List<ArchivePaper>)
}

internal enum class ListingProblem { TOO_LARGE, INCOMPLETE }

internal data class ArchiveSnapshot(
    val papers: List<ArchivePaper>,
    val failed: Set<ArchiveRoute>,
    val pending: Int,
    val problem: ListingProblem? = null,
    val problemRoute: ArchiveRoute? = null,
)

internal const val FRESH_MS = 24L * 60 * 60 * 1000

internal class ArchiveEngine(
    private val index: ArchiveIndex,
    private val cache: ArchiveStore,
    private val fetch: suspend (ArchiveRoute) -> List<ArchivePaper> = ::loadArchive,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun listings(plan: ArchivePlan, force: Boolean = false): Flow<ArchiveSnapshot> = flow {
        val routes = plan.routes.distinct()
        val available = mutableMapOf<ArchiveRoute, List<ArchivePaper>>()
        var problem: ListingProblem? = null
        var problemRoute: ArchiveRoute? = null
        val failed = mutableSetOf<ArchiveRoute>()
        val refresh = mutableListOf<ArchiveRoute>()

        fun update(route: ArchiveRoute, rows: List<ArchivePaper>) {
            available[route] = rows.mapNotNull { row ->
                val paper = index.apply(route, row)
                paper.takeIf {
                    // Legacy cache rows have no degree. Only reuse them on the original primary page.
                    (plan.programme in paper.programmes ||
                        (paper.programmes.isEmpty() && plan.branch != null && route == routes.first())) &&
                        (plan.semester == null || plan.semester in paper.semesters) &&
                        (plan.branch == null || paper.namedBranches.isEmpty() || plan.branch in paper.namedBranches)
                }
            }
        }

        fun snapshot(pending: Int): ArchiveSnapshot {
            val seen = HashSet<String>()
            val merged = ArrayList<ArchivePaper>(available.values.sumOf { it.size })
            for (route in routes) {
                for (row in available[route].orEmpty()) if (seen.add(row.id)) merged.add(row)
            }
            return ArchiveSnapshot(merged, failed.toSet(), pending, problem, problemRoute)
        }

        for (route in routes) {
            val cached = try {
                cache.read(route)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (cached != null) update(route, cached.papers)
            if (force || cached == null || cached.papers.isEmpty() || cached.papers.any { it.programmes.isEmpty() } ||
                clock() - cached.savedAt !in 0 until FRESH_MS) refresh += route
        }
        if (available.isNotEmpty() || refresh.isEmpty()) emit(snapshot(refresh.size))
        if (refresh.isEmpty()) return@flow

        // Only the collector mutates the merged list. Network completion order cannot change priority.
        coroutineScope {
            data class Response(val route: ArchiveRoute, val papers: List<ArchivePaper>?, val issue: ListingProblem?)
            val results = Channel<Response>(3)
            val next = AtomicInteger()
            suspend fun fetchOne(route: ArchiveRoute) {
                var issue: ListingProblem? = null
                val rows = try {
                    fetch(route).takeIf { it.isNotEmpty() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    issue = when (error) {
                        is ListingTooLarge -> ListingProblem.TOO_LARGE
                        is IncompleteListing -> ListingProblem.INCOMPLETE
                        else -> null
                    }
                    null
                }
                if (rows != null) {
                    currentCoroutineContext().ensureActive()
                    try {
                        cache.write(route, rows)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Storage failure must not discard a successful online result.
                    }
                }
                results.send(Response(route, rows, issue))
            }
            // Bound waiting responses and worker count independently of directory size.
            repeat(minOf(3, refresh.size)) {
                launch {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val route = refresh.getOrNull(next.getAndIncrement()) ?: break
                        fetchOne(route)
                    }
                }.invokeOnCompletion { failure ->
                    if (failure != null) results.close(failure)
                }
            }

            var remaining = refresh.size
            var displayed = available.values.any { it.isNotEmpty() }
            var dirty = false
            var deadline = 0L
            while (remaining > 0) {
                val wait = (deadline - System.nanoTime()) / 1_000_000
                val response = when {
                    !dirty -> results.receive()
                    wait <= 0 -> null
                    else -> select<Response?> {
                        results.onReceive { it }
                        onTimeout(wait) { null }
                    }
                }
                if (response != null) {
                    val (route, rows, issue) = response
                    if (issue != null && problem != ListingProblem.TOO_LARGE) {
                        problem = issue
                        problemRoute = route
                    }
                    if (rows == null) failed += route else update(route, rows)
                    remaining--
                    if (!dirty) deadline = System.nanoTime() + 100_000_000L
                    dirty = true
                    if (remaining > 0 && (displayed || available[route].isNullOrEmpty())) continue
                }
                // First usable result immediately, then at most one rebuild per 100 ms plus final.
                val current = snapshot(remaining)
                emit(current)
                displayed = current.papers.isNotEmpty()
                dirty = false
            }
        }
    }.flowOn(Dispatchers.IO).buffer(0)
}
