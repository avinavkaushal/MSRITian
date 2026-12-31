package dev.msritian.credits

import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.courseKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase11CreditsGpaTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val accountA = "0123456789abcdef0123456789abcdef"
    private val accountB = "fedcba9876543210fedcba9876543210"
    private val profileA3 = "portal-$accountA-3"
    private val profileA4 = "portal-$accountA-4"
    private val profileB4 = "portal-$accountB-4"

    @Test
    fun failedReadCannotEraseAnotherAccount() {
        val file = File(tempFolder.root, "protected.json")
        CreditsGpaFileStore.forDirectoryFile(file).saveTarget(profileB4, "CS101", 0.0, "A")
        val original = file.readBytes()
        var unavailable = true
        val store = CreditsGpaFileStore(
            readBytes = { if (unavailable) throw java.io.IOException() else file.takeIf { it.exists() }?.readBytes() },
            writeBytes = { file.writeBytes(it) },
            deleteStorage = { error("Unexpected deletion") },
        )
        val attempt = runCatching { store.saveTarget(profileA3, "CS101", 25.0, null) }
        assertTrue(original.contentEquals(file.readBytes()))
        assertTrue(attempt.exceptionOrNull() is java.io.IOException)
        unavailable = false
        check(file.delete())
        assertEquals(CreditsStatus.UNAVAILABLE, store.reload())
        assertTrue(runCatching { store.saveTarget(profileA4, "CS101", 0.0, null) }.isFailure)
        assertFalse(file.exists())
        file.writeBytes(original)
        store.reload()
        store.saveTarget(profileA3, "CS101", 25.0, null)
        assertEquals("A", store.getAccountState("acct-$accountB").semesterInputs[profileB4]?.get("CS101")?.manualGrade)
    }

    @Test
    fun missingEmptyLegacyAndHistoryRecovery() {
        val file = File(tempFolder.root, "legacy.json")
        val store = CreditsGpaFileStore.forDirectoryFile(file)
        assertEquals(CreditsStatus.MISSING, store.reload())
        store.resetSemesterScenario(profileA3)
        assertEquals(CreditsStatus.EMPTY, store.reload())
        store.saveCourseScenario(profileA3, "CS101", 3.0, 0.0)
        store.saveExamHistory(profileA3, dev.msritian.portal.ExamHistory(null,
            listOf(dev.msritian.portal.ExamPeriod("Odd Feb 2024", 0.0, null)), 123L))
        val original = store.getAccountState("acct-$accountA")
        file.writeText(file.readText().replace(",\"seeTarget\":null", "")
            .replace(",\"earnedCredits\":null", "").replace(",\"hasOutOfScaleInputs\":false", ""))
        assertEquals(CreditsStatus.READY, store.reload())
        assertEquals(original, store.getAccountState("acct-$accountA"))
        store.saveTarget(profileA3, "CS101", 0.0, "A")
        store.savePublishedSemester(PublishedSemesterAcademicMeta(profileA4, 4, sgpa = 0.0))
        val before = store.getAccountState("acct-$accountA")
        val correction = requireNotNull(before.examHistory).copy(overall = 0.0, readAt = 124L)
        store.saveExamHistory(profileA4, correction)
        val reopened = CreditsGpaFileStore.forDirectoryFile(file)
        assertEquals(before.copy(examHistory = correction), reopened.getAccountState("acct-$accountA"))
    }

    @Test
    fun invalidSnapshotsBlockEveryRewriteAndExport() {
        val file = File(tempFolder.root, "bad.json")
        val store = CreditsGpaFileStore.forDirectoryFile(file)
        val saved = store.saveTarget(profileB4, "CS101", 0.0, "A")
        val valid = file.readText()
        val invalid = listOf("", "  ", valid.dropLast(1), "{}", """{"version":1}""",
            """{"version":1,"accounts":null}""", """{"version":1,"version":1,"accounts":{}}""",
            valid.replace("\"accounts\":{", "\"accounts\":{\"other\":null,"),
            valid.replace("\"semesterInputs\":{", "\"semesterInputs\":{\"$profileB4\":false,"),
            valid.replace("\"semesterInputs\":{", "\"semesterInputs\":{\"portal-$accountB-3\":false,"),
            valid.replace(profileB4, profileA3), valid.replace("\"CS101\":{", "\"CS101\":{\"extra\":0,"),
            valid.replace("\"seeTarget\":0.0", "\"seeTarget\":-1.0"),
            valid.replace("\"priorSemesters\":[]", "\"priorSemesters\":[{}]"),
            valid.replace("\"scaleMax\"", "\"examHistory\":{},\"scaleMax\""),
            valid.replace("\"version\":1", "\"version\":2"))
        for (raw in invalid) {
            assertNotEquals(valid, raw)
            file.writeText(raw)
            val expected = if (raw == invalid.last()) CreditsStatus.UNSUPPORTED else CreditsStatus.CORRUPT
            assertEquals(expected, store.reload())
            val actions = listOf<() -> Any>(
                { store.export(saved.accountKey) }, { store.mergeBackup(profileB4, saved) },
                { store.saveTarget(profileA3, "CS102", 20.0, null) },
                { store.resetSemesterScenario(profileB4) },
            )
            for (action in actions) {
                assertEquals(expected, (runCatching(action).exceptionOrNull() as CreditsFailure).status)
                assertTrue(file.readBytes().contentEquals(raw.toByteArray()))
            }
        }
        file.writeBytes(byteArrayOf(0xC3.toByte()))
        assertEquals(CreditsStatus.CORRUPT, store.reload())
        file.writeText(valid)
        assertEquals(saved, store.export(saved.accountKey))
    }

    @Test
    fun reloadAndWriteFailuresKeepLastSnapshotAndBlockBackup() = runBlocking {
        var bytes: ByteArray? = null
        var readFails = false
        var writeFails = false
        val store = CreditsGpaFileStore(
            { if (readFails) throw java.io.IOException() else bytes },
            { if (writeFails) throw java.io.IOException() else bytes = it },
            { error("Unexpected deletion") },
        )
        val saved = store.saveCourseScenario(profileA4, "CS101", 3.0, 8.0)
        val original = requireNotNull(bytes).copyOf()
        readFails = true
        repeat(5) {
            assertEquals(CreditsStatus.UNAVAILABLE, store.reload())
            assertEquals(saved, store.observe(saved.accountKey).first().account)
            assertTrue(runCatching { store.export(saved.accountKey) }.exceptionOrNull() is CreditsFailure)
            assertTrue(runCatching { store.mergeBackup(profileA4, saved) }.exceptionOrNull() is CreditsFailure)
        }
        readFails = false
        bytes = null
        assertEquals(CreditsStatus.UNAVAILABLE, store.reload())
        bytes = original.copyOf()
        writeFails = true
        val history = dev.msritian.portal.ExamHistory(0.0, emptyList(), 200L)
        assertFalse(dev.msritian.portal.saveHistoryAfterCommit { store.saveExamHistory(profileA4, history) })
        assertEquals(CreditsView(saved, CreditsStatus.WRITE_FAILED), store.observe(saved.accountKey).first())
        assertTrue(original.contentEquals(bytes))
        writeFails = false
        assertTrue(dev.msritian.portal.saveHistoryAfterCommit { store.saveExamHistory(profileA4, history) })
        assertEquals(saved.copy(examHistory = history), store.export(saved.accountKey))
        assertTrue(runCatching {
            dev.msritian.portal.saveHistoryAfterCommit { throw kotlinx.coroutines.CancellationException() }
        }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
    }

    @Test
    fun independentPickerEditsOnlyChangeTheirOwnField() {
        val store = CreditsGpaFileStore.forDirectoryFile(File(tempFolder.root, "picker.json"))
        store.saveCourseScenario(profileA4, "CS101", 3.0, 8.0)
        store.saveTarget(profileA4, "CS101", 0.0, null, TargetEdit.SEE)
        store.saveTarget(profileA4, "CS101", null, "A", TargetEdit.TOGGLE_GRADE)
        store.saveTarget(profileA4, "CS101", null, "B", TargetEdit.TOGGLE_GRADE)
        store.saveTarget(profileA4, "CS101", null, "A", TargetEdit.TOGGLE_GRADE)
        val state = store.saveCourseScenario(profileA4, "CS101", null, null, preserveGrade = true)
        assertEquals(CourseScenarioInput("CS101", null, 8.0, 0.0, "A"), state.semesterInputs[profileA4]?.get("CS101"))
        store.saveTarget(profileA4, "CS101", null, null)
        val gradeOnly = store.saveCourseScenario(profileA4, "CS101", null, null, preserveGrade = true)
        assertEquals(8.0, gradeOnly.semesterInputs[profileA4]?.get("CS101")?.gradePoint)
    }

    @Test
    fun simultaneousEditsAndReloadsMergeLatestFields() {
        val file = File(tempFolder.root, "parallel.json")
        val store = CreditsGpaFileStore.forDirectoryFile(file)
        val stale = CreditsGpaFileStore.forDirectoryFile(file)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        try {
            (1..20).flatMap { n ->
                val profile = listOf(profileA3, profileA4, profileB4)[n % 3]
                listOf(pool.submit { store.saveCourseScenario(profile, "C$n", 3.0, 8.0) },
                    pool.submit { stale.saveTarget(profile, "C$n", 0.0, "A") },
                    pool.submit { store.reload() })
            }.forEach { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        stale.saveCourseScenario(profileA4, "C1", 4.0, null, preserveGrade = true)
        val reopened = CreditsGpaFileStore.forDirectoryFile(file)
        for (n in 1..20) {
            val profile = listOf(profileA3, profileA4, profileB4)[n % 3]
            val account = reopened.getAccountState(resolveCreditAccountKey(profile))
            assertEquals(CourseScenarioInput("C$n", if (n == 1) 4.0 else 3.0, 8.0, 0.0, "A"),
                account.semesterInputs[profile]?.get("C$n"))
        }
    }

    private fun courseSnapshot(
        profileId: String,
        code: String,
        present: Int? = 18,
        conducted: Int? = 20,
        reportedPercent: Double? = 90.0,
        finalCie: Double? = 45.0,
        maxCie: Double? = 50.0,
    ): CourseSnapshot {
        val id = courseKey(profileId, code)
        return CourseSnapshot(
            course = Course(
                id = id,
                profileId = profileId,
                code = code,
                name = "Synthetic $code",
                type = CourseType.THEORY,
                present = present,
                absent = if (present != null && conducted != null) conducted - present else null,
                conducted = conducted,
                reportedPercent = reportedPercent,
                equalWeight = true,
                finalCie = finalCie,
                maxCie = maxCie,
            ),
        )
    }

    @Test
    fun targetsSurviveCreditEditsAndReopening() {
        val file = File(tempFolder.root, "targets.json")
        val store = CreditsGpaFileStore.forDirectoryFile(file)
        store.saveTarget(profileA4, "CS101", 0.0, "A")
        store.saveCourseScenario(profileA4, "CS101", 3.0, null)
        store.saveTarget(profileA4, "CS102", 39.5, null)
        val reopened = CreditsGpaFileStore.forDirectoryFile(file)
        val inputs = reopened.getAccountState(resolveCreditAccountKey(profileA4)).semesterInputs
        assertEquals(CourseScenarioInput("CS101", 3.0, null, 0.0, "A"), inputs[profileA4]?.get("CS101"))
        assertEquals(39.5, inputs[profileA4]?.get("CS102")?.seeTarget)
        assertNull(inputs[profileA3])
        assertNull(reopened.getAccountState(resolveCreditAccountKey(profileB4)).semesterInputs[profileA4])
    }

    @Test
    fun examHistoryReopensByAccountAndAcceptsCorrections() {
        val file = File(tempFolder.root, "exam-history.json")
        val store = CreditsGpaFileStore.forDirectoryFile(file)
        val history = dev.msritian.portal.ExamHistory(7.5, listOf(
            dev.msritian.portal.ExamPeriod("Odd Feb 2024", 0.0, null, 18.0),
        ), 100L)
        store.saveExamHistory(profileA4, history)
        val correction = history.copy(overall = 7.8, readAt = 200L)
        store.saveExamHistory(profileA4, correction)
        store.saveExamHistory(profileA4, correction)
        store.saveExamHistory(profileA4, history)
        val reopened = CreditsGpaFileStore.forDirectoryFile(file)
        assertEquals(correction, reopened.getAccountState(resolveCreditAccountKey(profileA3)).examHistory)
        assertNull(reopened.getAccountState(resolveCreditAccountKey(profileB4)).examHistory)
    }

    @Test
    fun accountAndSemesterKeysIsolateAccountsLegacyAndManualProfiles() {
        assertEquals("acct-$accountA", resolveCreditAccountKey(profileA3))
        assertEquals("acct-$accountA", resolveCreditAccountKey(profileA4))
        assertEquals("acct-$accountB", resolveCreditAccountKey(profileB4))
        assertNotEquals(resolveCreditAccountKey(profileA4), resolveCreditAccountKey(profileB4))

        assertEquals("isolated-portal-4", resolveCreditAccountKey("portal-4"))
        assertEquals("isolated-portal-5", resolveCreditAccountKey("portal-5"))
        assertEquals("isolated-demo", resolveCreditAccountKey("demo"))
        assertEquals("isolated-manual-1", resolveCreditAccountKey("manual-1"))

        assertEquals(3, extractSemesterFromProfileId(profileA3))
        assertEquals(12, extractSemesterFromProfileId("portal-$accountA-12"))
        assertEquals(4, extractSemesterFromProfileId("portal-4"))
        assertNull(extractSemesterFromProfileId("demo"))
        assertNull(extractSemesterFromProfileId("portal-$accountA-0"))
        assertNull(extractSemesterFromProfileId("portal-$accountA-13"))
    }

    @Test
    fun neverInfersEligibilityOrNumericGradePointsFromAttendanceCieOrLetterGrade() {
        val highAttendanceCourse = courseSnapshot(
            profileId = profileA4,
            code = "CS401",
            present = 39,
            conducted = 40,
            reportedPercent = 97.5,
            finalCie = 50.0,
            maxCie = 50.0,
        )
        val noMeta = resolveCourseAcademicInfo(
            course = highAttendanceCourse.course,
            publishedMeta = null,
            studentScenario = null,
        )
        assertEquals(PublishedExamEligibility.UNKNOWN, noMeta.examEligibility)
        assertNull(noMeta.effectiveCredits)
        assertNull(noMeta.effectiveGradePoint)
        assertEquals(ValueProvenance.UNAVAILABLE, noMeta.creditsProvenance)
        assertEquals(ValueProvenance.UNAVAILABLE, noMeta.gradePointProvenance)
        assertFalse(noMeta.isIncludedInEstimatedSgpa)

        // Letter grade without explicit numeric gradePoints must NOT invent a numeric point value.
        val letterOnly = resolveCourseAcademicInfo(
            course = highAttendanceCourse.course,
            publishedMeta = PublishedCourseAcademicMeta(
                courseCode = "CS401",
                credits = 4.0,
                examEligibility = PublishedExamEligibility.UNKNOWN,
                gradeLabel = "O",
                gradePoints = null,
            ),
            studentScenario = null,
        )
        assertEquals(4.0, letterOnly.effectiveCredits!!, 0.0)
        assertNull(letterOnly.effectiveGradePoint)
        assertFalse(letterOnly.isIncludedInEstimatedSgpa)

        // Authoritative explicit eligibility is preserved even when attendance appears low or high.
        val lowAttCourse = courseSnapshot(profileA4, "CS402", present = 5, conducted = 20, reportedPercent = 25.0)
        val lowAttEligible = resolveCourseAcademicInfo(
            course = lowAttCourse.course,
            publishedMeta = PublishedCourseAcademicMeta(
                courseCode = "CS402",
                examEligibility = PublishedExamEligibility.ELIGIBLE,
                eligibilityDetail = "Approved exemption",
            ),
            studentScenario = null,
        )
        val highAttIneligible = resolveCourseAcademicInfo(
            course = highAttendanceCourse.course,
            publishedMeta = PublishedCourseAcademicMeta(
                courseCode = "CS401",
                examEligibility = PublishedExamEligibility.INELIGIBLE,
                eligibilityDetail = "Portal hold",
            ),
            studentScenario = null,
        )
        assertEquals(PublishedExamEligibility.ELIGIBLE, lowAttEligible.examEligibility)
        assertEquals(PublishedExamEligibility.INELIGIBLE, highAttIneligible.examEligibility)

        val breakdown = computeEligibilityBreakdown(listOf(noMeta, lowAttEligible, highAttIneligible))
        assertEquals(3, breakdown.totalCourses)
        assertEquals(1, breakdown.eligibleCount)
        assertEquals(1, breakdown.ineligibleCount)
        assertEquals(1, breakdown.unknownCount)
        assertTrue(breakdown.hasAnyPublishedEligibility)
    }

    @Test
    fun preservesPublishedZeroDistinctFromMissingAndHandlesZeroCreditCourses() {
        val c1 = courseSnapshot(profileA4, "CS401")
        val c2 = courseSnapshot(profileA4, "CS402")
        val c3 = courseSnapshot(profileA4, "MC403")
        val c4 = courseSnapshot(profileA4, "HS404")

        val state = AccountCreditsState(
            accountKey = resolveCreditAccountKey(profileA4),
            publishedCourses = mapOf(
                profileA4 to mapOf(
                    "CS401" to PublishedCourseAcademicMeta(
                        courseCode = "CS401",
                        credits = 4.0,
                        examEligibility = PublishedExamEligibility.ELIGIBLE,
                        gradeLabel = "F",
                        gradePoints = 0.0,
                    ),
                    "CS402" to PublishedCourseAcademicMeta(
                        courseCode = "CS402",
                        credits = 4.0,
                        examEligibility = PublishedExamEligibility.ELIGIBLE,
                        gradePoints = null, // missing grade point
                    ),
                    "MC403" to PublishedCourseAcademicMeta(
                        courseCode = "MC403",
                        credits = 0.0, // mandatory 0-credit course
                        examEligibility = PublishedExamEligibility.ELIGIBLE,
                        gradePoints = 0.0,
                    ),
                    // HS404 missing credits and grade points
                ),
            ),
            publishedSemesters = mapOf(
                profileA4 to PublishedSemesterAcademicMeta(
                    profileId = profileA4,
                    semester = 4,
                    sgpa = 0.0,
                    cgpa = 0.0,
                    earnedCredits = 0.0,
                    registeredCredits = 8.0,
                    scaleMax = 10.0,
                ),
            ),
        )

        val resolved = resolveSemesterCourses(listOf(c1, c2, c3, c4), state, profileA4)
        val sgpa = evaluateSgpa(resolved, state.publishedSemesters[profileA4], state.scaleMax)

        assertEquals(0.0, sgpa.publishedSgpa!!, 0.0)
        assertEquals(0.0, sgpa.publishedCgpa!!, 0.0)
        assertEquals(0.0, sgpa.publishedCredits!!, 0.0) // earnedCredits=0.0 preserved over registeredCredits=8.0
        assertEquals(0.0, sgpa.estimatedSgpa!!, 0.0)
        assertEquals(8.0, sgpa.totalAssignedCredits, 1e-6)
        assertEquals(4.0, sgpa.gpaCreditDenominator, 1e-6)
        assertEquals(0.0, sgpa.weightedGradePointSum, 1e-6)
        assertEquals(1, sgpa.includedCourseCount)
        assertEquals(1, sgpa.zeroCreditCourseCount)
        assertEquals(1, sgpa.missingCreditsCourseCount)
        assertEquals(1, sgpa.missingGradePointCourseCount)
        assertEquals("0.00", formatGpaValue(sgpa.publishedSgpa))
        assertEquals("0", formatCreditValue(0.0))
        assertEquals("—", formatGpaValue(null))
        assertEquals("—", formatGpaValue(Double.NaN))
    }

    @Test
    fun partialPublishedCourseCreditsDoNotFabricateSemesterPublishedCredits() {
        val c1 = courseSnapshot(profileA4, "CS401")
        val c2 = courseSnapshot(profileA4, "CS402")
        val state = AccountCreditsState(
            accountKey = resolveCreditAccountKey(profileA4),
            publishedCourses = mapOf(
                profileA4 to mapOf(
                    "CS401" to PublishedCourseAcademicMeta(courseCode = "CS401", credits = 4.0, gradePoints = 9.0),
                    // CS402 has no published credits
                ),
            ),
        )
        val sgpa = evaluateSgpa(resolveSemesterCourses(listOf(c1, c2), state, profileA4), null, 10.0)
        assertNull(sgpa.publishedCredits)
        assertEquals(9.0, sgpa.estimatedSgpa!!, 1e-6)

        // When all courses have published credits, student scenario credit edits do not alter publishedCredits sum.
        val completePublished = state.copy(
            publishedCourses = mapOf(
                profileA4 to mapOf(
                    "CS401" to PublishedCourseAcademicMeta(courseCode = "CS401", credits = 4.0, gradePoints = 9.0),
                    "CS402" to PublishedCourseAcademicMeta(courseCode = "CS402", credits = 3.0, gradePoints = 8.0),
                ),
            ),
            semesterInputs = mapOf(
                profileA4 to mapOf(
                    "CS402" to CourseScenarioInput("CS402", credits = 5.0, gradePoint = 10.0),
                ),
            ),
        )
        val withOverride = evaluateSgpa(resolveSemesterCourses(listOf(c1, c2), completePublished, profileA4), null, 10.0)
        assertEquals(7.0, withOverride.publishedCredits!!, 1e-6)
        assertEquals(9.0, withOverride.totalAssignedCredits, 1e-6)
        assertEquals((4.0 * 9.0 + 5.0 * 10.0) / 9.0, withOverride.estimatedSgpa!!, 1e-6)
        assertTrue(withOverride.hasStudentEnteredInputs)
        assertFalse(withOverride.hasPublishedCourseValuesOnly)
    }

    @Test
    fun cgpaPrefersAuthoritativePublishedSemesterWhenUnmodifiedAndUpdatesWithScenariosOrScaleChanges() {
        val c1 = courseSnapshot(profileA4, "CS401")
        val c2 = courseSnapshot(profileA4, "CS402")
        val baseState = AccountCreditsState(
            accountKey = resolveCreditAccountKey(profileA4),
            scaleMax = 10.0,
            publishedCourses = mapOf(
                profileA4 to mapOf(
                    "CS401" to PublishedCourseAcademicMeta(courseCode = "CS401", credits = 4.0, gradePoints = 9.0),
                    "CS402" to PublishedCourseAcademicMeta(courseCode = "CS402", credits = 4.0, gradePoints = 8.0),
                ),
            ),
            publishedSemesters = mapOf(
                profileA4 to PublishedSemesterAcademicMeta(
                    profileId = profileA4,
                    semester = 4,
                    sgpa = 8.40,
                    cgpa = 8.60,
                    earnedCredits = 20.0,
                    scaleMax = 10.0,
                ),
            ),
            semesterSummaries = mapOf(
                profileA3 to AccountSemesterScenarioSummary(
                    profileId = profileA3,
                    semester = 3,
                    publishedSgpa = 8.80,
                    publishedCredits = 20.0,
                    estimatedSgpa = 9.00,
                    estimatedGpaCredits = 4.0,
                    hasStudentEnteredInputs = false,
                ),
            ),
            priorSemesters = listOf(
                PriorSemesterScenarioEntry("p1", "Semester 1", 1, 20.0, 8.20),
            ),
        )

        val resolved = resolveSemesterCourses(listOf(c1, c2), baseState, profileA4)
        val sgpa = evaluateSgpa(resolved, baseState.publishedSemesters[profileA4], baseState.scaleMax)
        val cgpa = evaluateCgpa(profileA4, 4, sgpa, baseState)

        assertEquals(8.60, cgpa.publishedCgpa!!, 0.0)
        // Authoritative published SGPA+credits (20*8.40 + 20*8.80 + 20*8.20) / 60 = 8.4666...
        assertEquals((20.0 * 8.40 + 20.0 * 8.80 + 20.0 * 8.20) / 60.0, cgpa.estimatedCgpa!!, 1e-6)
        assertEquals(60.0, cgpa.totalCreditsIncluded, 1e-6)
        val activeTerm = cgpa.termContributions.first { it.isCurrentSemester }
        assertTrue(activeTerm.isPublished)
        assertFalse(activeTerm.isStudentEntered)

        // Switching to a student scenario on CS402 switches the active term to student-entered scenario.
        val scenarioState = baseState.copy(
            semesterInputs = mapOf(
                profileA4 to mapOf(
                    "CS402" to CourseScenarioInput("CS402", credits = null, gradePoint = 10.0),
                ),
            ),
        )
        val scenSgpa = evaluateSgpa(
            resolveSemesterCourses(listOf(c1, c2), scenarioState, profileA4),
            scenarioState.publishedSemesters[profileA4],
            scenarioState.scaleMax,
        )
        val scenCgpa = evaluateCgpa(profileA4, 4, scenSgpa, scenarioState)
        assertEquals(9.50, scenSgpa.estimatedSgpa!!, 1e-6)
        assertEquals(8.40, scenSgpa.publishedSgpa!!, 0.0) // Published SGPA untouched
        assertEquals((8.0 * 9.50 + 20.0 * 8.80 + 20.0 * 8.20) / 48.0, scenCgpa.estimatedCgpa!!, 1e-6)
        val scenActiveTerm = scenCgpa.termContributions.first { it.isCurrentSemester }
        assertFalse(scenActiveTerm.isPublished)
        assertTrue(scenActiveTerm.isStudentEntered)

        // Changing scaleMax to 4.0 flags out-of-scale terms without erasing stored inputs.
        val lowScaleState = scenarioState.copy(scaleMax = 4.0)
        val lowScaleSgpa = evaluateSgpa(
            resolveSemesterCourses(listOf(c1, c2), lowScaleState, profileA4),
            lowScaleState.publishedSemesters[profileA4],
            lowScaleState.scaleMax,
        )
        val lowScaleCgpa = evaluateCgpa(profileA4, 4, lowScaleSgpa, lowScaleState)
        assertEquals(2, lowScaleSgpa.outOfScaleCount)
        assertNull(lowScaleSgpa.estimatedSgpa)
        assertNull(lowScaleCgpa.estimatedCgpa)
        assertTrue(lowScaleCgpa.termContributions.first { it.isCurrentSemester }.exceedsScale)
        assertNull(lowScaleCgpa.termContributions.first { it.isCurrentSemester }.sgpa)
        assertEquals(3, lowScaleCgpa.outOfScaleTermCount)
    }

    @Test
    fun inputParsingAndValidationRejectInvalidBoundsAndNormalizeNegativeZero() {
        assertEquals(NumericInputResult.Empty, parseCreditsInput("   "))
        assertEquals(NumericInputResult.Valid(0.0), parseCreditsInput("-0.0"))
        assertEquals(0.0, (parseCreditsInput("-0.0") as NumericInputResult.Valid).value, 0.0)
        assertFalse(java.lang.Double.doubleToRawLongBits((parseCreditsInput("-0.0") as NumericInputResult.Valid).value) < 0L)
        assertEquals(NumericInputResult.Valid(3.5), parseCreditsInput("3,5"))
        assertTrue(parseCreditsInput("-1") is NumericInputResult.Invalid)
        assertTrue(parseCreditsInput("40.5") is NumericInputResult.Invalid)
        assertTrue(parseCreditsInput("NaN") is NumericInputResult.Invalid)

        assertEquals(NumericInputResult.Valid(0.0), parseGradePointInput("0", 10.0))
        assertTrue(parseGradePointInput("4.5", 4.0) is NumericInputResult.Invalid)
        assertTrue(parseScaleMaxInput("") is NumericInputResult.Invalid)
        assertTrue(parseScaleMaxInput("0.5") is NumericInputResult.Invalid)
        assertEquals(NumericInputResult.Valid(4.0), parseScaleMaxInput("4"))

        val badPrior = validatePriorSemesterInput("  ", "13", "0", "11", 10.0)
        assertFalse(badPrior.isValid)
        assertNotNull(badPrior.labelError)
        assertNotNull(badPrior.semesterError)
        assertNotNull(badPrior.creditsError)
        assertNotNull(badPrior.sgpaError)

        val zeroPrior = validatePriorSemesterInput("Term 1", "", "20", "-0.0", 10.0)
        assertTrue(zeroPrior.isValid)
        assertNull(zeroPrior.semesterNumber)
        assertEquals(20.0, zeroPrior.credits!!, 0.0)
        assertEquals(0.0, zeroPrior.sgpa!!, 0.0)
        assertNull(sanitizeOptionalTextLabel("Bad\u200BLabel", 50))
        assertNull(sanitizeOptionalTextLabel("Bad\u0007Label", 50))
    }

    @Test
    fun fileStoreIsolatesAccountsAndSemestersReopensOfflineAndHandlesCorruptJson() = runBlocking {
        val storageFile = File(tempFolder.root, "credits-v1.json")
        var now = 1_000L
        val store = CreditsGpaFileStore.forDirectoryFile(storageFile) { ++now }

        // Save Semester 3 published records + course scenario for Account A.
        store.savePublishedCourses(
            profileId = profileA3,
            entries = listOf(
                PublishedCourseAcademicMeta("cs301", credits = 4.0, examEligibility = PublishedExamEligibility.ELIGIBLE, gradePoints = 9.0),
                PublishedCourseAcademicMeta("cs302", credits = 3.0, examEligibility = PublishedExamEligibility.ELIGIBLE, gradePoints = 8.0),
            ),
            knownCourseCodes = setOf("CS301", "CS302"),
        )
        store.savePublishedSemester(
            PublishedSemesterAcademicMeta(profileA3, semester = 3, sgpa = 8.57, earnedCredits = 7.0, scaleMax = 10.0),
            knownCourseCodes = setOf("CS301", "CS302"),
        )

        // Save Semester 4 course scenario and prior semester for Account A.
        store.saveCourseScenario(
            profileId = profileA4,
            courseCode = "cs401",
            credits = 4.0,
            gradePoint = 0.0,
            knownCourseCodes = setOf("CS401", "CS402"),
        )
        store.savePriorSemester(
            profileId = profileA4,
            entry = PriorSemesterScenarioEntry("prior-1", "Semester 1", 1, 20.0, 9.0),
        )

        // Save completely separate data for Account B and Legacy profile.
        store.setScaleMax(profileB4, 4.0)
        store.saveCourseScenario(profileB4, "CS401", credits = 3.0, gradePoint = 3.5, knownCourseCodes = setOf("CS401"))
        store.saveCourseScenario("portal-4", "CS401", credits = 5.0, gradePoint = 7.0, knownCourseCodes = setOf("CS401"))

        // Verify Account A Flow and state isolation.
        val stateA = store.observe(resolveCreditAccountKey(profileA4)).first().account
        assertEquals(10.0, stateA.scaleMax, 0.0)
        assertEquals(1, stateA.priorSemesters.size)
        assertNull(stateA.semesterInputs[profileA3])
        assertEquals(0.0, stateA.semesterInputs[profileA4]?.get("CS401")?.gradePoint!!, 0.0)
        assertNotNull(stateA.semesterSummaries[profileA3])
        assertNotNull(stateA.semesterSummaries[profileA4])

        val stateB = store.getAccountState(resolveCreditAccountKey(profileB4))
        assertEquals(4.0, stateB.scaleMax, 0.0)
        assertTrue(stateB.priorSemesters.isEmpty())
        assertEquals(3.5, stateB.semesterInputs[profileB4]?.get("CS401")?.gradePoint!!, 0.0)
        assertNull(stateB.semesterSummaries[profileA3])

        val legacyState = store.getAccountState(resolveCreditAccountKey("portal-4"))
        assertEquals(5.0, legacyState.semesterInputs["portal-4"]?.get("CS401")?.credits!!, 0.0)
        assertEquals(setOf("portal-4"), legacyState.semesterSummaries.keys)
        assertTrue(store.getAccountState(resolveCreditAccountKey("portal-5")).semesterSummaries.isEmpty())
        store.saveCourseScenario("demo", "CS301", credits = 4.0, gradePoint = 9.0, knownCourseCodes = setOf("CS301"))
        val demoState = store.getAccountState(resolveCreditAccountKey("demo"))
        assertTrue(demoState.semesterSummaries.isEmpty())
        assertEquals(4.0, demoState.semesterInputs["demo"]?.get("CS301")?.credits!!, 0.0)

        // Duplicate replay of published courses preserves student scenario and updates corrections cleanly.
        store.savePublishedCourses(
            profileId = profileA4,
            entries = listOf(
                PublishedCourseAcademicMeta("CS401", credits = 4.0, examEligibility = PublishedExamEligibility.ELIGIBLE),
                PublishedCourseAcademicMeta("CS402", credits = 3.0, examEligibility = PublishedExamEligibility.INELIGIBLE),
            ),
            knownCourseCodes = setOf("CS401", "CS402"),
        )
        // Update published correction on CS402.
        store.savePublishedCourses(
            profileId = profileA4,
            entries = listOf(
                PublishedCourseAcademicMeta("CS401", credits = 4.0, examEligibility = PublishedExamEligibility.ELIGIBLE),
                PublishedCourseAcademicMeta("CS402", credits = 3.0, examEligibility = PublishedExamEligibility.ELIGIBLE, gradePoints = 10.0),
            ),
            knownCourseCodes = setOf("CS401", "CS402"),
        )

        // Switching scale to 4.0 and back to 10.0 preserves out-of-scale inputs across persistence.
        store.setScaleMax(profileA4, 4.0)
        assertTrue(store.getAccountState(resolveCreditAccountKey(profileA4)).semesterSummaries[profileA4]!!.hasOutOfScaleInputs)
        store.setScaleMax(profileA4, 10.0)
        assertFalse(store.getAccountState(resolveCreditAccountKey(profileA4)).semesterSummaries[profileA4]!!.hasOutOfScaleInputs)

        // Offline reopening from disk with a brand-new store instance.
        val reopened = CreditsGpaFileStore.forDirectoryFile(storageFile) { ++now }
        val reopenedA = reopened.getAccountState(resolveCreditAccountKey(profileA4))
        assertEquals(0.0, reopenedA.semesterInputs[profileA4]?.get("CS401")?.gradePoint!!, 0.0)
        assertEquals(PublishedExamEligibility.ELIGIBLE, reopenedA.publishedCourses[profileA4]?.get("CS402")?.examEligibility)
        assertEquals(10.0, reopenedA.publishedCourses[profileA4]?.get("CS402")?.gradePoints!!, 0.0)
        assertEquals(7.0, reopenedA.semesterSummaries[profileA4]?.publishedCredits!!, 0.0)
        assertEquals(1, reopenedA.priorSemesters.size)

        // Resetting Semester 4 scenario clears only Semester 4 inputs while keeping Sem 3, published records, and prior terms.
        reopened.resetSemesterScenario(profileA4, setOf("CS401", "CS402"))
        val afterReset = reopened.getAccountState(resolveCreditAccountKey(profileA4))
        assertNull(afterReset.semesterInputs[profileA4])
        assertEquals(1, afterReset.priorSemesters.size)
        assertEquals(7.0, afterReset.semesterSummaries[profileA4]?.publishedCredits!!, 0.0)

        // A failed load must never look like a new account.
        val corruptFile = File(tempFolder.root, "corrupt.json")
        corruptFile.writeText("{not-valid-json")
        val corruptStore = CreditsGpaFileStore.forDirectoryFile(corruptFile)
        assertEquals(CreditsStatus.CORRUPT, corruptStore.reload())
        assertTrue(runCatching { corruptStore.getAccountState("acct-$accountA") }.exceptionOrNull() is CreditsFailure)

        // Unsupported schema version or malformed negative summary fields handled safely.
        val encoded = CreditsGpaJsonCodec.encode(mapOf(resolveCreditAccountKey(profileA4) to afterReset))
        val decoded = CreditsGpaJsonCodec.decode(encoded)
        assertEquals(afterReset, decoded[resolveCreditAccountKey(profileA4)])

        val tamperedJson = """
            {
              "version": 1,
              "accounts": {
                "acct-$accountA": {
                  "scaleMax": 10.0,
                  "semesterInputs": {},
                  "publishedCourses": {},
                  "publishedSemesters": {},
                  "semesterSummaries": {
                    "$profileA3": {
                      "semester": 3,
                      "publishedSgpa": -2.0,
                      "publishedCredits": 20.0,
                      "estimatedSgpa": 999.0,
                      "estimatedGpaCredits": 20.0,
                      "estimatedTotalCredits": 20.0,
                      "estimatedWeightedPoints": -5.0,
                      "hasStudentEnteredInputs": false,
                      "hasOutOfScaleInputs": false,
                      "updatedAt": -10
                    }
                  },
                  "priorSemesters": []
                }
              }
            }
        """.trimIndent()
        assertTrue(runCatching { CreditsGpaJsonCodec.decode(tamperedJson) }.isFailure)
    }
}
