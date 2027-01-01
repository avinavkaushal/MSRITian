package dev.msritian.resources

import dev.msritian.data.Profile
import org.junit.Assert.*
import org.junit.Test

class PaperBrowsingTest {
    @Test fun resourceLabelKeepsYearForRoutingOnly() {
        val selected = profileResourceContext(Profile("sample", "Sample", 5, branch = "EIE"))
        assertEquals("EIE · Sem 5", selected.label)
        assertEquals(3, selected.year)
    }

    private val context = profileResourceContext(Profile("sample", "Sample", 2, branch = "EIE"))
    private val curriculum = ArchiveCurriculum(sequenceOf("course|EIE|2|26ZZ21|required|Signals"))
    private val enrollment = ArchiveEnrollment(context, mapOf("26ZZ21" to "SIGNALS"))
    private val signals = ArchivePaper(
        "synthetic-id", "Signals", "26ZZ21", listOf(2), "May 2026", "SEE", "sample.PDF ",
        programmes = setOf("B.E."), source = ArchiveRoute("mat", "1"),
    )
    private val shared = signals.copy(id = "synthetic-shared", subject = "Shared", codes = "ZZ12",
        semesters = listOf(1, 2), source = ArchiveRoute("fy", "1"))
    private val other = shared.copy(id = "synthetic-other", namedBranches = setOf("ME"))
    private fun visible(scope: PaperScope, semester: Int?) =
        curriculum.results(listOf(other, shared, signals), context, "B.E.", enrollment, scope)
            .visible(scope, semester)

    @Test fun yearViewUsesOnlyCodesFromTheApplicableTerm() {
        val first = signals.copy(semesters = listOf(1), codes = "26ZZ21, ZZ11")
        val second = signals.copy(codes = "27ZZ22, 26ZZ21")
        val rules = ArchiveCurriculum(sequenceOf("course|EIE|1|ZZ11|required|Example"))
        fun code(vararg papers: ArchivePaper) = papers.toList().groupCourseCode(context, PaperPeriod.YEAR,
            enrollment.courses.keys, rules)
        assertEquals("ZZ11", code(first))
        assertEquals("26ZZ21", code(first, second))
        assertEquals("26ZZ21", listOf(second).groupCourseCode(context, PaperPeriod.YEAR, emptySet(), curriculum))
        assertEquals("27ZZ22", listOf(second).groupCourseCode(context, PaperPeriod.UNCLASSIFIED,
            enrollment.courses.keys, curriculum))
    }

    @Test fun groupedFiltersKeepTheSamePaperMatchesAsIndividualFilters() {
        val rows = listOf(signals, shared, other.copy(session = "June 2029", tag = "CIE"))
        val groups = PaperGroups(rows)
        assertSame(groups.subjects, groups.filter(" ", null, null))
        assertEquals(listOf(2029, 2026), groups.years)
        for (query in listOf("Signals", " zz12   june ", "PDF", "missing", "")) {
            for (type in listOf(null, PaperType.SEE, PaperType.CIE)) {
                assertEquals(rows.filter { it.matches(query, null, null, type) },
                    groups.filter(query, null, type).flatMap { it.papers })
            }
        }
    }

    @Test fun scopeControlsFallbackAndSharedPapersAppearOnce() {
        assertEquals(listOf(PaperScope.BRANCH, PaperScope.ALL), PaperScope.entries.toList())
        assertEquals(listOf(signals, shared), visible(PaperScope.BRANCH, 2))
        assertEquals(listOf(shared), visible(PaperScope.BRANCH, 1))
        assertEquals(2, visible(PaperScope.BRANCH, null).size)
        assertEquals(listOf(other, shared), visible(PaperScope.ALL, 1))
    }

    @Test fun widerRoutesAreExplicitAndProgrammeLimited() {
        val index = ArchiveIndex(sequenceOf("route|B.E.|fy|1|ZZ12", "route|B.E.|me|1|ME11",
            "route|B.E.|hum|other|ZZ", "route|MBA|mba|1|XX11"))
        fun routes(scope: PaperScope, period: PaperPeriod = PaperPeriod.YEAR) =
            index.browsePlan(context.branch!!, 1, scope, period, emptySet(), curriculum).routes
        assertEquals(listOf(ArchiveRoute("fy", "1")), routes(PaperScope.BRANCH))
        assertEquals(listOf("fy", "me"), routes(PaperScope.ALL).map { it.department })
        assertEquals(listOf(ArchiveRoute("hum", "other")), routes(PaperScope.ALL, PaperPeriod.UNCLASSIFIED))
        for (term in 1..10) assertEquals(term, PaperPeriod.current(term).semester((term + 1) / 2))
    }

    @Test fun discoveryUsesOnlyPublicRelativeLinksAndKnownYearShapes() {
        val directory = """<a href="/?dept=new_lab"><small>1,012<!-- --> papers</small></a>
            <a href="https://example.org/?dept=fake"><small>42</small></a>
            <a href="/?dept=../bad"><small>12</small></a>"""
        assertEquals(mapOf("new_lab" to 1012), archiveTotals(directory))
        val links = """<a href="/?dept=new_lab&amp;year=5"></a><a href="/?dept=new_lab&year=other"></a>
            <a href="/?dept=another&amp;year=1"></a><a href="/?dept=new_lab&amp;year=6"></a>"""
        assertEquals(setOf("5", "other"), archiveYears("new_lab", links))
        assertThrows(IllegalArgumentException::class.java) { ArchiveRoute("bad&query=1", "1") }
    }

    @Test fun historicalMcaDoesNotChangeCurrentProgrammeAndSupportIsDepartmentOnly() {
        val index = ArchiveIndex(sequenceOf("route|MCA|mca|3|ZZ51", "route|MCA|mca|1|ZZ11",
            "route|B.E.|fy|1|YY11", "route|B.E.|mat|1|XX11", "route|B.Arch|arch|2|AR31",
            "route|B.Arch|hum|2|AR42"))
        val mca = findResourceBranch("MCA")!!
        assertEquals(2, mca.years)
        assertEquals(listOf(ArchiveRoute("mca", "3")), index.browsePlan(mca, 1, PaperScope.ALL,
            PaperPeriod.HISTORICAL_MCA, emptySet(), curriculum).routes)
        assertEquals(listOf(ArchiveRoute("mat", "1")), index.plan(findResourceBranch("MATH")!!, 1).routes)
        assertEquals(listOf("arch", "hum"), index.plan(findResourceBranch("ARCH")!!, 2).routes.map { it.department })
    }

    @Test fun laterYearsUseRequiredCodesAndAvoidUnrelatedSupportingRoutes() {
        val index = ArchiveIndex(sequenceOf("route|B.E.|eie|3|AB51", "route|B.E.|ch|3|ZZ58",
            "route|B.E.|mat|3|XX58"))
        val rules = ArchiveCurriculum(sequenceOf("course|EIE|5|ZZ58|required|Shared course"))
        val plan = index.browsePlan(context.branch!!, 3, PaperScope.BRANCH, PaperPeriod.YEAR, emptySet(), rules)
        assertEquals(listOf("eie", "ch"), plan.routes.map { it.department })
    }

    @Test fun cardPrefersCurrentOrEnrolledCodesOverOldGroupSuffixes() {
        val group = listOf(signals.copy(codes = "25ZZ21, 24ZZ21, ZZ21(OO), ZZ21"))
        assertEquals("25ZZ21", group.displayCourseCode(emptySet()))
        assertEquals("24ZZ21", group.displayCourseCode(setOf("24ZZ21")))
    }

    @Test fun onlyPdfUsesReaderAndExternalFavouritesKeepFormat() {
        assertFalse(signals.format.external)
        for ((name, format) in mapOf("a.DoC" to ArchiveFormat.DOC, "b.DOCX" to ArchiveFormat.DOCX,
            "c.jpg" to ArchiveFormat.IMAGE, "x.pdf.zip" to ArchiveFormat.OTHER, "" to ArchiveFormat.OTHER)) {
            val paper = signals.copy(filename = name)
            assertEquals(format, paper.format)
            assertTrue(format.external)
            val saved = ResourceLibraryState().setFavourite(paper.key, true, "Example", archiveFormat = format)
            assertEquals(format, saved.documents.getValue(paper.key).archiveFormat)
        }
        assertEquals("https://drive.google.com/file/d/synthetic-id/view", signals.viewUrl)
        assertNull(archiveViewUrl("archive-synthetic-id/other"))
    }
}
