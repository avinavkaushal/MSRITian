package dev.msritian.resources

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val BATCH = 8
private const val WEEK = 7 * FRESH_MS
private val directoryLock = Mutex()
private val retryMinutes = listOf(5L, 15L, 60L, 360L, 1440L)

internal fun archiveTotals(html: String) = directoryLinks(html).counts.filterValues { it >= 0 }
internal fun archiveYears(department: String, html: String) = directoryLinks(html, department).counts.keys

/** Directory maintenance is optional and runs after the selected listings are available. */
internal class ArchiveDiscovery(
    private val prefs: SharedPreferences,
    private val clock: () -> Long = System::currentTimeMillis,
    private val html: suspend (String) -> String = ::archiveHtml,
) {
    // Older installations have no schema marker. Preserve their valid public metadata.
    init {
        if (read("schema", 0) { prefs.getInt("schema", 0) } != 1) {
            prefs.edit().putInt("schema", 1).remove("checked").apply()
        }
    }

    private inline fun <T> read(key: String, fallback: T, getter: () -> T): T = try {
        getter()
    } catch (_: ClassCastException) {
        repair(key)
        fallback
    }

    private fun repair(key: String, valid: Set<String> = emptySet()) {
        val edit = prefs.edit().remove("checked")
        if (valid.isEmpty()) edit.remove(key) else edit.putStringSet(key, valid)
        // Without a year index we cannot tell which learned totals need checking again.
        if (key.startsWith("year/")) {
            prefs.all.keys.filter { it.startsWith("total/") }.forEach { edit.remove(it) }
        }
        edit.apply()
    }

    private fun strings(key: String, valid: (String) -> Boolean): Set<String> {
        val raw: Set<*> = read(key, emptySet<String>()) { prefs.getStringSet(key, null).orEmpty() }
        val values = raw.filterIsInstance<String>().filterTo(mutableSetOf(), valid)
        if (values.size != raw.size) repair(key, values)
        return values
    }

    private fun departmentsFor(year: String) = strings("year/$year") {
        ArchiveRoute.valid(it, year)
    }

    fun routes(year: String): List<ArchiveRoute> = departmentsFor(year).sorted().map { ArchiveRoute(it, year) }

    private fun number(key: String) = read(key, 0L) { prefs.getLong(key, 0L) }
    private fun names(key: String) = strings(key, departmentSlug::matches)
    private fun fresh(key: String, now: Long, age: Long): Boolean {
        val timestamp = number(key)
        return timestamp > 0 && now - timestamp in 0 until age
    }

    private fun cooling(key: String, now: Long) = number("retry/$key") - now in 1..FRESH_MS

    private fun failed(key: String, now: Long) {
        val step = read("fail/$key", 0) { prefs.getInt("fail/$key", 0) }.coerceIn(0, retryMinutes.lastIndex)
        prefs.edit().putInt("fail/$key", step + 1)
            .putLong("retry/$key", now + retryMinutes[step] * 60_000).apply()
    }

    private fun SharedPreferences.Editor.reset(key: String) =
        remove("fail/$key").remove("retry/$key")

    // Only public metadata is persisted. Never store course enrollment or profile identifiers.
    suspend fun fetch(route: ArchiveRoute): List<ArchivePaper> {
        val key = "${route.department}/${route.year}"
        try {
            val rows = completeListing(html(route.url))
            currentCoroutineContext().ensureActive()
            prefs.edit().putStringSet("codes/$key", rows.listingCodes())
                .putStringSet("degrees/$key", rows.flatMapTo(mutableSetOf()) { it.programmes })
                .putLong("fetched/$key", clock()).reset(key).apply()
            return rows
        } catch (failure: IOException) {
            failed(key, clock())
            throw failure
        }
    }

    fun candidates(year: String, branch: ResourceBranch, codes: Set<String>): List<ArchiveRoute> =
        routes(year).filter { route ->
            route.department == branch.archiveDepartment || (!branch.supportingDepartment &&
                strings("codes/${route.department}/$year") { it.isNotBlank() }.any(codes::contains))
        }

    fun known(plan: ArchivePlan, year: String, branch: ResourceBranch, codes: Set<String>, all: Boolean): ArchivePlan {
        val retired = names("retired/$year")
        val learned = if (all) routes(year) else candidates(year, branch, codes)
        val eligible = learned.filter { route ->
            val degrees = strings("degrees/${route.department}/$year") { it.isNotBlank() }
            plan.programme in degrees || (degrees.isEmpty() && !all)
        }
        return plan.copy(routes = (plan.routes + eligible).distinct().filterNot { it.department in retired })
    }

    // Probe only the requested year. Learn public codes before narrowing future visits.
    fun probes(year: String, alreadyLoaded: List<ArchiveRoute>, force: Boolean): List<ArchiveRoute> {
        val now = clock()
        return (routes(year) - alreadyLoaded.toSet()).filter { route ->
            val key = "${route.department}/$year"
            val fetched = number("fetched/$key")
            (force || !cooling(key, now)) && (fetched == 0L || fetched > now ||
                fetched < number("inspect/${route.department}"))
        }.sortedBy { number("probe/${it.department}/$year") }.take(BATCH)
    }

    suspend fun probe(route: ArchiveRoute): List<ArchivePaper> {
        prefs.edit().putLong("probe/${route.department}/${route.year}", clock()).apply()
        return fetch(route)
    }

    suspend fun tryRefresh(index: ArchiveIndex, force: Boolean): Boolean = try {
        refresh(index, force)
        true
    } catch (_: IOException) {
        false
    }

    suspend fun refresh(index: ArchiveIndex, force: Boolean) = withContext(Dispatchers.IO) {
        directoryLock.withLock { refreshBatch(index, force) }
    }

    private suspend fun refreshBatch(index: ArchiveIndex, force: Boolean) {
        val now = clock()
        val pending = names("pending").toMutableSet()
        var incomplete = false
        if (force || !fresh("checked", now, FRESH_MS)) {
            if (!force && cooling("home", now)) {
                incomplete = true
            } else try {
                val page = html(ARCHIVE_HOME)
                val directory = directoryLinks(page)
                val totals = directory.counts.filterValues { it >= 0 }
                if (totals.isEmpty()) throw IOException("Missing department directory")
                val editor = prefs.edit().reset("home").putLong("checked", now)
                val baseline = number("baseline")
                if (baseline == 0L || baseline > now) editor.putLong("baseline", now)
                for ((dept, count) in totals) {
                    val key = "total/$dept"
                    val old = read(key, -1) { prefs.getInt(key, index.totals[dept] ?: -1) }
                    val last = number("inspect/$dept").takeIf { it > 0 } ?: baseline
                    if (force || old != count || (last > 0 && now - last !in 0 until WEEK)) {
                        pending.add(dept)
                        editor.putInt("target/$dept", count)
                    }
                }
                // Only a complete directory can provide evidence of absence.
                if (directory.complete) {
                    val previous = names("directory") + index.totals.keys +
                        ArchiveRoute.years.flatMap { departmentsFor(it) }
                    for (dept in previous - totals.keys) {
                        pending.remove(dept)
                        prefs.edit().also { reconcile(it, index, dept, emptySet(), now) }.apply()
                        editor.remove("total/$dept").remove("target/$dept").remove("inspect/$dept")
                            .remove("turn/$dept").reset("dept/$dept")
                    }
                    editor.putStringSet("directory", totals.keys)
                }
                editor.putStringSet("pending", pending.toSet()).apply()
            } catch (_: IOException) {
                failed("home", now)
                incomplete = true
            }
        }
        // Oldest attempt first, including across process death and forced refreshes.
        val batch = pending.filter { force || !cooling("dept/$it", now) }
            .sortedWith(compareBy<String> { number("turn/$it") }.thenBy { it }).take(BATCH)
        var turn = number("sequence")
        for (dept in batch) {
            currentCoroutineContext().ensureActive()
            turn++
            prefs.edit().putLong("turn/$dept", turn).putLong("sequence", turn).apply()
            try {
                val page = html("$ARCHIVE_HOME?dept=$dept")
                val years = directoryLinks(page, dept)
                val links = years.counts.keys
                if (links.isEmpty()) throw IOException("Missing year links")
                currentCoroutineContext().ensureActive()
                val editor = prefs.edit().reset("dept/$dept")
                val count = read("target/$dept", -1) { prefs.getInt("target/$dept", -1) }
                reconcile(editor, index, dept, links, now, years.complete && years.counts.values.sumOf { it.toLong() } == count.toLong())
                pending.remove(dept)
                editor.putInt("total/$dept", count).putLong("inspect/$dept", now)
                    .remove("target/$dept").putStringSet("pending", pending.toSet()).apply()
            } catch (_: IOException) {
                failed("dept/$dept", now)
                incomplete = true
            }
        }
        if (incomplete || pending.isNotEmpty() && batch.isEmpty()) throw IOException("Incomplete department directory")
    }

    private fun reconcile(
        editor: SharedPreferences.Editor, index: ArchiveIndex, dept: String,
        links: Set<String>, now: Long, allowRemoval: Boolean = true,
    ) {
        for (year in ArchiveRoute.years) {
            if (!ArchiveRoute.valid(dept, year)) continue
            val active = departmentsFor(year)
            val retired = names("retired/$year")
            val key = "$dept/$year"
            val missing = "missing/$key"
            if (year in links) {
                editor.remove(missing)
                if (dept !in active) editor.putStringSet("year/$year", active + dept)
                if (dept in retired) editor.putStringSet("retired/$year", retired - dept)
            } else if (allowRemoval && dept !in retired &&
                (dept in active || ArchiveRoute(dept, year) in index.bundledRoutes)) {
                val since = number(missing)
                if (since <= 0 || since > now) {
                    editor.putLong(missing, now)
                } else if (now - since >= FRESH_MS) {
                    editor.putStringSet("year/$year", active - dept)
                        .remove(missing).remove("codes/$key").remove("degrees/$key")
                        .remove("fetched/$key").remove("probe/$key").reset(key)
                    if (ArchiveRoute(dept, year) in index.bundledRoutes) {
                        editor.putStringSet("retired/$year", retired + dept)
                    }
                }
            }
        }
    }
}
