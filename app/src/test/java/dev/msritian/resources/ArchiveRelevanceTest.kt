package dev.msritian.resources

import dev.msritian.data.Course
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import org.junit.Assert.*
import org.junit.Test

class ArchiveRelevanceTest {
    private val profile = Profile("sample", "Sample", 2, branch = "EIE")
    private val context = profileResourceContext(profile)
    private val curriculum = ArchiveCurriculum(sequenceOf(
        "course|EIE|2|26ZZ21|required|Signals & Systems",
        "course|EIE|2|26ZZ22|enrolled|Synthetic elective",
        "course|EIE|2|26PYE22|required|Physics",
        "course|EIE|2|26CYE22|required|Chemistry",
        "course|EIE|1|26ZZ11|required|First course",
        "cycle|EIE|2|PHYSICS",
        "prior|reviewed-id|25ZZ21|26ZZ21",
        "printed|shared-id|25ZZ12 25ZZ22",
    ))
    private val base = ArchivePaper(
        "synthetic-id", "Signals and Systems", "26ZZ21", listOf(2), "May 2026", "SEE", "sample.pdf",
        programmes = setOf("B.E."), source = ArchiveRoute("mat", "1"),
    )
    private val prior = base.copy(id = "reviewed-id", codes = "25ZZ21", namedBranches = setOf("EIE"))
    private val choice = base.copy(id = "choice-id", codes = "26ZZ22", subject = "Synthetic elective")
    private fun course(code: String, name: String = base.subject, owner: String = profile.id) =
        Course("example", owner, code, name, CourseType.THEORY)
    private fun input(vararg courses: Course) = ArchiveEnrollment.from(profile, courses.toList())
    private fun engine(vararg courses: Course) = ArchiveRelevance(curriculum, context, "B.E.", input(*courses))

    @Test fun activeProfileOnlyAndExactCodesBeforeReviewedHistory() {
        val relevance = engine(course(" 26-zz 21 "), course("26ZZ22", choice.subject, "another"))
        assertEquals(listOf(base, prior), relevance.select(listOf(prior, choice, base)))
        assertEquals(PaperMatch.PRIOR_SUBJECT, relevance.match(prior))
        assertEquals(PaperMatch.ARCHIVE, relevance.match(prior.copy(id = "unreviewed-id")))
        assertEquals(PaperMatch.ARCHIVE, relevance.match(base.copy(codes = "26ZZ211")))
        assertEquals(PaperMatch.ARCHIVE, relevance.match(base.copy(codes = "26ZZ21(O)")))
        assertEquals(PaperMatch.ARCHIVE, relevance.match(base.copy(subject = "Unrelated course")))
    }

    @Test fun noEnrollmentUsesRequiredSubjectsAndEnforcesCycle() {
        val physics = base.copy(codes = "26PYE22", subject = "Physics")
        val chemistry = base.copy(codes = "26CYE22", subject = "Chemistry")
        assertEquals(listOf(base, physics), engine().select(listOf(base, choice, chemistry, physics)))
        val alternate = engine(course("26CYE22", "Chemistry"))
        assertEquals(listOf(chemistry), alternate.select(listOf(physics, chemistry), PaperScope.BRANCH))
        assertEquals(listOf(choice, base), engine(course("26ZZ22", choice.subject)).select(listOf(base, choice)))
    }

    @Test fun partialEnrollmentKeepsCycleAndReviewedHistoryAcceptsShortTitles() {
        val partial = engine(course("26ZZ21", "Signals"))
        assertEquals(PaperMatch.PRIOR_SUBJECT, partial.match(prior))
        assertEquals(PaperMatch.ARCHIVE, partial.match(base.copy(codes = "26CYE22", subject = "Chemistry")))
        assertEquals(PaperMatch.CURRICULUM, partial.match(base.copy(codes = "26PYE22", subject = "Physics")))
        assertEquals(PaperMatch.ARCHIVE, partial.match(prior.copy(namedBranches = setOf("CV"))))
    }

    @Test fun conflictingTitlesStayOutOfPersonalHistory() {
        for (name in listOf("", "Signals", "Signals & Systems", "SS")) {
            assertEquals(PaperMatch.PRIOR_SUBJECT, engine(course("26ZZ21", name)).match(prior))
        }
        val conflict = engine(course("26ZZ21", "Structural Mechanics"))
        assertEquals(PaperMatch.CURRICULUM, conflict.match(prior))
        assertEquals(listOf(prior), conflict.select(listOf(prior), PaperScope.BRANCH))
    }

    @Test fun numberedSubjectsRequireTheCompletePartInPrefixesAndInitials() {
        for ((part, wrong) in listOf("II" to "I", "IV" to "V", "12" to "1")) {
            for (descriptor in listOf("", "Lab", "Laboratory", "Theory", "Practical", "Project")) {
                val suffix = if (descriptor.isEmpty()) "" else " $descriptor"
                val initial = descriptor.take(1)
                val title = "Communication Systems – $part$suffix"
                val rules = ArchiveCurriculum(sequenceOf(
                    "course|EIE|2|26ZZ21|required|$title",
                    "prior|reviewed-id|25ZZ21|26ZZ21",
                    "printed|printed-id|26ZZ21",
                ))
                val historical = prior.copy(subject = title)
                val direct = base.copy(subject = title, namedBranches = setOf("EIE"))
                val papers = listOf(historical, direct, direct.copy(id = "printed-id"))
                fun personal(name: String) = ArchiveRelevance(rules, context, "B.E.", input(course("26ZZ21", name)))
                for (name in listOf("Communication", "Communication Systems", "Communication Systems $wrong",
                    "CS", "CS$wrong", "Communication Systems $wrong$suffix",
                    "Communication Systems$suffix", "CS$wrong$initial", "CS$initial")) {
                    val relevance = personal(name)
                    assertTrue("$name must not imply $part", papers.all { relevance.match(it) == PaperMatch.CURRICULUM })
                    assertEquals(papers, relevance.select(papers, PaperScope.BRANCH))
                }
                for (name in listOf("Communication Systems-$part$suffix", "CS $part$initial")) {
                    assertEquals(PaperMatch.PRIOR_SUBJECT, personal(name).match(historical))
                }
            }
        }
    }

    @Test fun ordinaryDescriptorTitlesKeepUnnumberedPrefixes() {
        for (title in listOf("Signals Systems Lab", "Signals VLSI Theory", "Signals Level2 Project")) {
            val rules = ArchiveCurriculum(sequenceOf("course|EIE|2|26ZZ21|required|$title",
                "prior|reviewed-id|25ZZ21|26ZZ21"))
            val relevance = ArchiveRelevance(rules, context, "B.E.", input(course("26ZZ21", "Signals")))
            assertEquals(PaperMatch.PRIOR_SUBJECT, relevance.match(prior.copy(subject = title)))
        }
    }

    @Test fun reviewedScienceAndMathShortNamesRemainPersonal() {
        for ((title, alias) in listOf("Quantum Physics & Applications" to "Applied Physics",
            "Calculus & Linear Algebra" to "Differential Calculus")) {
            val rules = ArchiveCurriculum(sequenceOf("course|EIE|2|26ZZ21|required|$title",
                "prior|reviewed-id|25ZZ21|26ZZ21"))
            val relevance = ArchiveRelevance(rules, context, "B.E.", input(course("26ZZ21", alias)))
            assertEquals(PaperMatch.PRIOR_SUBJECT, relevance.match(prior.copy(subject = title)))
        }
    }

    @Test fun commonPapersNeedReviewedLinksAndCorrectTerm() {
        val rules = ArchiveCurriculum(sequenceOf(
            "course|EIE|2|26ZZ21|required|Signals and Systems",
            "prior|example-prior|25ZZ21|26ZZ21",
            "printed|example-shared|25ZZ11 25ZZ21",
            "shared|example-shared|26ZZ11 26ZZ21",
        ))
        val common = base.copy(id = "example-prior", codes = "25ZZ21")
        val shared = base.copy(id = "example-shared", codes = "25/ZZ11/ZZ21")
        val branch = ArchiveRelevance(rules, context, "B.E.", input())
        val personal = ArchiveRelevance(rules, context, "B.E.", input(course("26ZZ21")))
        for (paper in listOf(common, shared)) {
            assertEquals(PaperMatch.CURRICULUM, branch.match(paper))
            assertEquals(PaperMatch.PRIOR_SUBJECT, personal.match(paper))
            val conflicting = ArchiveRelevance(rules, context, "B.E.", input(course("26ZZ21", "Materials")))
            assertEquals(PaperMatch.CURRICULUM, conflicting.match(paper))
            assertEquals(PaperMatch.ARCHIVE, personal.match(paper.copy(subject = "Other course")))
            assertEquals(PaperMatch.ARCHIVE, personal.match(paper.copy(semesters = listOf(1))))
        }
    }

    @Test fun anotherSemesterOrBranchNeverInheritsCurrentCourses() {
        val enrolled = input(course("26ZZ21"))
        assertTrue(enrolled.forSelection(context.copy(semester = 1)).isEmpty())
        assertTrue(enrolled.forSelection(context.copy(branch = findResourceBranch("CV"))).isEmpty())
        val first = base.copy(semesters = listOf(1), codes = "26ZZ11", subject = "First Course")
        val both = base.copy(semesters = listOf(1, 2))
        val results = curriculum.results(listOf(first, both), context, "B.E.", enrolled)
        assertEquals(listOf(first), results.bySemester[1])
        assertEquals(listOf(both), results.bySemester[2])
    }

    @Test fun programmeSemesterAndPrintedBranchOverrideCodes() {
        val relevance = engine(course("26ZZ21"))
        val excluded = listOf(
            base.copy(programmes = setOf("M.Tech")), base.copy(semesters = emptyList()),
            prior.copy(namedBranches = setOf("CV")), base.copy(semesters = listOf(1)),
        )
        assertTrue(relevance.select(excluded).isEmpty())
        assertEquals(listOf(prior.copy(namedBranches = setOf("CV"))), relevance.select(excluded, PaperScope.ALL))
    }

    @Test fun mixedGroupNeedsFilenameOrReviewedHeader() {
        val mixed = base.copy(codes = "26ZZ21 / 26YY21")
        val exact = engine(course("26ZZ21"))
        assertEquals(PaperMatch.ARCHIVE, exact.match(mixed))
        assertEquals(PaperMatch.ARCHIVE, exact.match(base.copy(codes = "26ZZ21, ZZ21(O)")))
        assertEquals(PaperMatch.ARCHIVE, exact.match(base.copy(filename = "26ZZ21(O).pdf")))
        assertEquals(PaperMatch.ARCHIVE, exact.match(base.copy(filename = "26YY21 SEE.pdf")))
        assertEquals(PaperMatch.ENROLLED, exact.match(base.copy(filename = "JAN2026.pdf")))
        assertEquals(PaperMatch.ARCHIVE, exact.match(mixed.copy(filename = "26YY21 SEE.pdf")))
        assertEquals(PaperMatch.ENROLLED, exact.match(mixed.copy(filename = "26ZZ21 SEE.pdf")))
        val shared = mixed.copy(id = "shared-id", codes = "25/ZZ12/ZZ22")
        assertEquals(PaperMatch.ENROLLED, engine(course("25ZZ22")).match(shared))
        assertEquals(setOf("shared-id"), curriculum.matchingHeaders(setOf("25ZZ22")))
        assertEquals(PaperMatch.ARCHIVE, engine().match(shared))
    }

    @Test fun branchArchiveRemainsSeparateFromEnrollmentAndDoesNotExposeOtherCatalogues() {
        val archive = base.copy(codes = "OLD22", source = ArchiveRoute("fy", "1"))
        val unknown = archive.copy(semesters = emptyList())
        val result = curriculum.results(listOf(base, archive, unknown), context, "B.E.", input(course("OTHER21")))
        assertTrue(result.archiveFallback.isEmpty())
        assertEquals(listOf(base, archive), result.bySemester[2])
        assertEquals(3, result.papers.size)
        assertEquals(listOf(base), engine(course("OTHER21")).select(listOf(base, archive, unknown)))
    }

    @Test fun reviewedRoutingAndBranchNamesDoNotOverrideTitleConflicts() {
        assertEquals(setOf("reviewed-id"), curriculum.matchingHeaders(setOf("26ZZ21")))
        assertTrue(curriculum.matchingHeaders(setOf("26ZZ22")).isEmpty())
        val named = base.copy(namedBranches = setOf("EIE"))
        val conflict = engine(course("26ZZ21", "Other subject"))
        assertEquals(PaperMatch.CURRICULUM, conflict.match(named))
        assertTrue(engine(course("25ZZ22", "Other subject"))
            .select(listOf(named.copy(id = "shared-id"))).isEmpty())
        val blank = engine(course("26ZZ21", ""))
        val older = named.copy(subject = "Older subject")
        assertEquals(PaperMatch.CURRICULUM, blank.match(older))
        assertEquals(listOf(base, older), blank.select(listOf(older, base)))
    }

    @Test fun listingVariantsRequireTheExactCodeTermAndCurrentSubject() {
        for ((code, short, full) in listOf(
            Triple("CS32", "Digital Design and Computer", "Digital Design and Computer Organization"),
            Triple("CSAEC39", "Unix and Shell Programming", "Unix Shell Programming"),
            Triple("AL58", "Research Methodology and Intellectual",
                "Research Methodology and Intellectual Property Rights"),
        )) {
            val term = if (code == "AL58") 5 else 3
            val selection = context.copy(branch = findResourceBranch("CSE"), semester = term)
            val rules = ArchiveCurriculum(sequenceOf("course|CSE|$term|$code|enrolled|$full"))
            val paper = base.copy(semesters = listOf(term), codes = code, subject = short)
            val personal = ArchiveRelevance(rules, selection, "B.E.",
                ArchiveEnrollment(selection, mapOf(code to full.uppercase())))
            assertEquals(PaperMatch.ENROLLED, personal.match(paper))
            assertEquals(PaperMatch.ARCHIVE, personal.match(paper.copy(subject = "$short II")))
            assertEquals(PaperMatch.ARCHIVE, personal.match(paper.copy(semesters = listOf(term - 1))))
            assertEquals(PaperMatch.ARCHIVE, personal.match(paper.copy(codes = "OLD31")))
        }
    }
}
