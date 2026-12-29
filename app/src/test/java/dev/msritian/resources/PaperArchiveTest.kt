package dev.msritian.resources

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.URL

class PaperArchiveTest {
    private fun listing(
        session: String = "May 2025",
        tag: String = "SEE (F1)",
        host: String = "drive.google.com",
    ) = """
        <details class="course"><summary><h3>Circuits &amp; Systems</h3>
        <div class="meta"><span><b>ZZ31, ZZ41</b></span><span>Semester <!-- -->3, 4</span></div></summary>
        <ul><li><div class="paper"><span class="name">$session<span class="tag see">$tag</span>
        <small>ZZ31 sample.pdf</small></span>
        <a href="https://$host/file/d/sample_ABC-123/view">View</a></div></li></ul></details>
    """.trimIndent()

    private fun preferences(stored: MutableMap<Any, Any> = mutableMapOf()) =
        Proxy.newProxyInstance(javaClass.classLoader,
            arrayOf(SharedPreferences::class.java, SharedPreferences.Editor::class.java)) { proxy, method, args ->
            when (method.name) {
                "getAll" -> stored.toMap()
                "remove" -> proxy.also { stored.remove(args[0]) }
                "edit" -> proxy
                "apply" -> null
                "getStringSet", "getLong", "getInt" -> stored[args[0]] ?: args[1]
                "putStringSet", "putLong", "putInt" -> proxy.also { stored[args[0]] = args[1] }
                else -> error(method.name)
            }
        } as SharedPreferences

    private fun directory(vararg departments: String) = departments.joinToString("", postfix = "</main>") {
        """<a class="dept" href="/?dept=$it"><small>1</small></a>"""
    }

    private fun yearLink(dept: String, year: String) =
        """<a href="/?dept=$dept&amp;year=$year"><em>1</em></a></main>"""

    @Test fun firstEightFailuresCannotStarveLaterDepartmentsAcrossRestarts() = runBlocking {
        val prefs = preferences()
        val directory = directory(*(0..199).map { "dept" + it.toString().padStart(3, '0') }.toTypedArray())
        val attempts = mutableListOf<String>()
        val index = ArchiveIndex(emptySequence())
        var now = 1_000_000L
        fun discovery() = ArchiveDiscovery(prefs, { now }) { url ->
            if (url == ARCHIVE_HOME) directory else {
                val dept = url.substringAfter("dept=")
                attempts.add(dept)
                if (dept < "dept008") throw java.io.IOException("unavailable")
                yearLink(dept, "2")
            }
        }
        repeat(25) {
            val before = attempts.size
            discovery().tryRefresh(index, false)
            assertEquals(8, attempts.size - before)
        }
        assertEquals(200, attempts.distinct().size)
        assertEquals(192, discovery().routes("2").size)
        discovery().tryRefresh(index, false)
        assertEquals(200, attempts.size)
        now += 300_000
        discovery().tryRefresh(index, false)
        assertEquals(208, attempts.size)
        discovery().tryRefresh(index, true)
        assertEquals(216, attempts.size)
        assertTrue(attempts.takeLast(8).all { it >= "dept008" })
    }

    @Test fun homeBackoffEscalatesAndManualSuccessResetsIt() = runBlocking {
        var now = 1_000_000L
        var requests = 0
        var offline = true
        val discovery = ArchiveDiscovery(preferences(), { now }) { url ->
            if (url == ARCHIVE_HOME) {
                requests++
                if (offline) throw java.io.IOException("offline")
                directory("example")
            } else yearLink("example", "1")
        }
        val index = ArchiveIndex(emptySequence())
        for (minutes in listOf(5, 15, 60, 360, 1440, 1440)) {
            val before = requests
            assertFalse(discovery.tryRefresh(index, false))
            now += minutes * 60_000L - 1
            assertFalse(discovery.tryRefresh(index, false))
            assertEquals(before + 1, requests)
            now++
        }
        assertFalse(discovery.tryRefresh(index, false))
        offline = false
        assertTrue(discovery.tryRefresh(index, true))
        offline = true
        assertFalse(discovery.tryRefresh(index, true))
        now += 300_000
        offline = false
        assertTrue(discovery.tryRefresh(index, false))
    }

    @Test fun weeklyReconciliationFindsNewYearsAndRetiresOnlyConfirmedAbsences() = runBlocking {
        val index = ArchiveIndex(sequenceOf("total|arch|1", "route|B.Arch|arch|4|ZZ71"))
        val branch = findResourceBranch("ARCH")!!
        val prefs = preferences()
        var now = 1_000_000L
        var page = yearLink("arch", "5")
        val discovery = ArchiveDiscovery(prefs, { now }) { url ->
            if (url == ARCHIVE_HOME) directory("arch") else page
        }
        fun fourth() = discovery.known(index.plan(branch, 4), "4", branch, emptySet(), false).routes
        discovery.refresh(index, false)
        assertTrue(discovery.routes("5").isEmpty())
        now += 7 * FRESH_MS
        discovery.refresh(index, false)
        assertEquals(listOf(ArchiveRoute("arch", "5")), discovery.routes("5"))
        assertTrue(fourth().isNotEmpty())
        now += FRESH_MS
        page = page.substringBefore("</main>")
        discovery.refresh(index, true)
        assertTrue(fourth().isNotEmpty())
        page = yearLink("arch", "5")
        discovery.refresh(index, true)
        assertTrue(fourth().isEmpty())
        page = yearLink("arch", "4")
        discovery.refresh(index, true)
        assertTrue(fourth().isNotEmpty())
    }

    @Test fun removedDepartmentNeedsTwoCompleteDirectoryChecks() = runBlocking {
        var now = 1_000_000L
        var home = directory("live", "retiring")
        val discovery = ArchiveDiscovery(preferences(), { now }) { url ->
            if (url == ARCHIVE_HOME) home else yearLink(url.substringAfter("dept="), "2")
        }
        val index = ArchiveIndex(emptySequence())
        discovery.refresh(index, false)
        home = directory("live")
        now += FRESH_MS
        discovery.refresh(index, false)
        assertEquals(2, discovery.routes("2").size)
        now += FRESH_MS
        discovery.refresh(index, false)
        assertEquals(listOf(ArchiveRoute("live", "2")), discovery.routes("2"))
    }

    @Test fun newRouteIsLearnedInPersonalScopeWithoutAnAllPapersVisit() = runBlocking {
        val index = ArchiveIndex(emptySequence())
        val branch = findResourceBranch("EIE")!!
        val plan = index.plan(branch, 2)
        val route = ArchiveRoute("example", "2")
        val prefs = preferences()
        val discovery = ArchiveDiscovery(prefs, { 1000L }) { url ->
            when (url) {
                ARCHIVE_HOME -> directory("example")
                route.url -> """<p class="count"><b>1</b> paper</p>""" +
                    listing().replace("<summary>", "<summary><span>B.E.</span>")
                else -> yearLink("example", "2")
            }
        }
        discovery.refresh(index, false)
        assertEquals(listOf(route), discovery.probes("2", emptyList(), false))
        discovery.probe(route)
        val restored = ArchiveDiscovery(prefs, { 1000L }) { error("offline") }
        assertTrue(restored.probes("2", emptyList(), false).isEmpty())
        assertEquals(listOf(route), restored.known(plan, "2", branch, setOf("ZZ31"), false).routes)
        assertTrue(restored.known(plan, "2", branch, setOf("ZZ32"), false).routes.isEmpty())
        assertTrue(restored.known(plan.copy(programme = "MBA"), "2", branch, setOf("ZZ31"), true).routes.isEmpty())
    }

    @Test fun optionalDiscoveryFailurePreservesExistingRoutesAndCancellation() = runBlocking {
        val prefs = preferences(mutableMapOf("year/2" to setOf("eie")))
        val index = ArchiveIndex(emptySequence())
        val unavailable = ArchiveDiscovery(prefs) { throw java.io.IOException("offline") }
        assertFalse(unavailable.tryRefresh(index, true))
        assertEquals(listOf(ArchiveRoute("eie", "2")), unavailable.routes("2"))
        val cancelled = ArchiveDiscovery(prefs) { throw kotlinx.coroutines.CancellationException("stop") }
        try {
            cancelled.tryRefresh(index, true)
            fail("Cancellation must propagate")
        } catch (expected: kotlinx.coroutines.CancellationException) {
            assertEquals("stop", expected.message)
        }
    }

    @Test fun damagedDiscoveryEntriesAreRepairedWithoutLosingHealthyRoutes() = runBlocking {
        val stored = mutableMapOf<Any, Any>("schema" to 1, "year/1" to "bad", "year/2" to setOf("eie", "../bad", "fy"),
            "year/3" to setOf("me"), "codes/me/3" to 13, "total/me" to 5)
        val discovery = ArchiveDiscovery(preferences(stored)) { url ->
            if (url == ARCHIVE_HOME) """<a href="/?dept=me"><small>5</small></a>"""
            else """<a href="/?dept=me&amp;year=1"></a>"""
        }
        assertTrue(discovery.routes("1").isEmpty())
        assertEquals(listOf(ArchiveRoute("eie", "2")), discovery.routes("2"))
        assertTrue(discovery.candidates("3", ResourceBranch("EIE", "Example", "eie"), setOf("ZZ31")).isEmpty())
        assertFalse(stored.containsKey("codes/me/3"))
        stored["checked"] = "corrupt"
        stored["total/me"] = "bad"
        assertTrue(discovery.tryRefresh(ArchiveIndex(emptySequence()), false))
        assertEquals(listOf(ArchiveRoute("me", "1")), discovery.routes("1"))
        assertEquals(listOf(ArchiveRoute("me", "3")), discovery.routes("3"))
        assertEquals(5, stored["total/me"])
    }

    @Test fun newDepartmentIsDiscoveredOnceAndPublicCodesGuideLaterRouting() = runBlocking {
        val prefs = preferences()
        val calls = mutableListOf<String>()
        val index = ArchiveIndex(sequenceOf("total|known|25"))
        val next = ArchiveRoute("newdept", "2")
        val discovery = ArchiveDiscovery(prefs) { url ->
            calls.add(url)
            when (url) {
                ARCHIVE_HOME -> """<a href="/?dept=known"><small>25</small></a><a href="/?dept=newdept"><small>1</small></a>"""
                "$ARCHIVE_HOME?dept=known" -> """<a href="/?dept=known&amp;year=1"></a>"""
                "$ARCHIVE_HOME?dept=newdept" -> """<a href="/?dept=newdept&amp;year=2"></a>"""
                next.url -> """<p class="count"><b>1</b> paper</p>""" +
                    listing().replace("<summary>", "<summary><span>B.E.</span>")
                else -> error("Unexpected request")
            }
        }
        discovery.refresh(index, false)
        discovery.refresh(index, false)
        assertEquals(2, calls.size)
        assertEquals(listOf(next), discovery.routes("2"))
        assertTrue(discovery.routes("1").isEmpty())
        discovery.fetch(next)
        val branch = ResourceBranch("EIE", "Synthetic", "eie")
        assertEquals(listOf(next), discovery.candidates("2", branch, setOf("ZZ31")))
        assertTrue(discovery.candidates("2", branch, setOf("ZZ32")).isEmpty())
        discovery.refresh(index, true)
        // Manual refresh reconciles year links even when the directory totals did not change.
        assertEquals(listOf(ARCHIVE_HOME, "$ARCHIVE_HOME?dept=known", "$ARCHIVE_HOME?dept=newdept"),
            calls.drop(3))
        assertTrue(calls.none { "ZZ31" in it || "ZZ32" in it })
    }

    @Test fun listingPreservesMultipleSemestersAndDuplicateLinksAreCollapsed() {
        val paper = parseArchive(listing() + listing()).single()
        assertEquals("Circuits & Systems", paper.subject)
        assertEquals("ZZ31, ZZ41", paper.codes)
        assertEquals(listOf(3, 4), paper.semesters)
        assertEquals(2025, paper.year)
        assertEquals(PaperType.SEE, paper.type)
        assertTrue(paper.matches("zz31 systems", 4, 2025, PaperType.SEE))
        assertFalse(paper.matches("zz31", 2, 2025, null))
        assertFalse(paper.matches("", null, 2024, null))
        assertFalse(paper.matches("", null, null, PaperType.CIE))
    }

    @Test fun expandedListingsKeepProgrammeAndRejectPartialRefresh() {
        val expanded = listing().replace("<summary>", "<summary><span>B.E.</span>")
            .replace("course\">", "course\" open=\"\">")
        val count = """<p class="count"><b>1</b> subject, <b>1</b> paper</p>"""
        assertEquals(setOf("B.E."), completeListing(count + expanded).single().programmes)
        assertThrows(java.io.IOException::class.java) { completeListing(expanded) }
        assertThrows(java.io.IOException::class.java) {
            completeListing(count.replace("1</b> paper", "2</b> papers") + expanded)
        }
        assertThrows(java.io.IOException::class.java) { completeListing(listing()) }
    }

    @Test fun keepsListingSubjectsInOrderWithoutMergingAliases() {
        val first = ArchivePaper("paper-first", "ANN & Fuzzy Logic", "EI502 / IT502", listOf(5),
            "May 2025", "SEE", "original-one.pdf")
        val second = first.copy(id = "paper-second", subject = "Artificial Neural Networks and Fuzzy Logic",
            codes = "IT502, EI502", session = "May 2024", filename = "original-two.pdf")
        val unrelated = first.copy(id = "paper-unrelated", subject = "Linear Systems")
        val differentCode = second.copy(id = "paper-other-code", codes = "EI502, IT503")
        val differentTerm = second.copy(id = "paper-other-term", semesters = listOf(6))
        val missingCodes = listOf(first.copy(id = "paper-unknown-one", codes = "N/A"),
            second.copy(id = "paper-unknown-two", codes = "N/A"))
        val groups = (listOf(first, second, unrelated, differentCode, differentTerm) + missingCodes).archiveSubjects()

        assertEquals(listOf(first, second, unrelated, differentCode, differentTerm) + missingCodes, groups.flatMap { it.papers })
        assertEquals(listOf(second), groups[1].matching("artificial neural", 5, null, null)?.papers)
        assertEquals(listOf(first), groups[0].matching("EI502 IT502", 5, null, null)?.papers)
        assertEquals("IT502", groups[0].papers.displayCourseCode(setOf("IT502")))
        assertEquals(7, groups.sumOf { it.papers.size })
        assertEquals(7, groups.size)
        val originalGroup = listOf(first.copy(listingGroup = 0), first.copy(id = "another-paper", listingGroup = 0),
            first.copy(id = "separate-subject", listingGroup = 1))
        assertEquals(listOf(2, 1), originalGroup.archiveSubjects().map { it.papers.size })
    }

    @Test fun supplementaryAndUnlabelledRecordsKeepTheirSourceMeaning() {
        val extra = parseArchive(listing("Dec 2022 (Supplementary)", "Question paper")).single()
        assertEquals(PaperType.SUPPLEMENTARY, extra.type)
        val unknown = parseArchive(listing("Undated", "Question paper")).single()
        assertNull(unknown.year)
        assertEquals(PaperType.OTHER, unknown.type)
        assertTrue(parseArchive("<html>Unavailable</html>").isEmpty())
        assertTrue(parseArchive(listing(host = "example.org")).isEmpty())
    }

    @Test fun onlySupportedPublicHttpsDownloadTargetsAreAccepted() {
        assertTrue(approvedDriveUrl(URL("https://drive.google.com/uc")))
        assertTrue(approvedDriveUrl(URL("https://drive.usercontent.google.com/download")))
        assertFalse(approvedDriveUrl(URL("https://drive.google.com.example.org/")))
        assertFalse(approvedDriveUrl(URL("http://drive.google.com/")))
        assertFalse(approvedDriveUrl(URL("https://other@drive.google.com/")))
        assertFalse(approvedDriveUrl(URL("https://drive.google.com:8443/")))
    }

    @Test fun commonFirstYearUsesItsOwnListing() {
        assertEquals(ARCHIVE_HOME + "?dept=fy&year=1", archiveUrl("eie", 1))
        assertEquals(ARCHIVE_HOME + "?dept=cse&year=3", archiveUrl("cse", 3))
        assertThrows(IllegalArgumentException::class.java) { archiveUrl("unknown", 1) }
        assertThrows(IllegalArgumentException::class.java) { archiveUrl("cse", 5) }
    }
}
