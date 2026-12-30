package dev.msritian.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import android.util.Base64
import dev.msritian.portal.*
import java.security.*
import java.security.spec.*
import javax.crypto.*
import javax.crypto.spec.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PortalImportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun fixture() = JSONObject("""{"readAt":${System.currentTimeMillis()},"name":"Fictional Systems","code":"LAB101","percent":89.5,
        "final":[34,40],"slots":[["2026-05-01",480,535,true],["2026-05-02",600,710,false]],
        "marks":[["Quiz","PUBLISHED",0,10],["Project","PENDING",null,null]]}""")

    @Test fun failedSyncWaitIsScopedAndDoesNotChangeSuccess() {
        val account = UUID.randomUUID().toString()
        val now = PortalSyncEnvironment.clock().millis()
        try {
            FailedSync.record(context, account)
            val recorded = context.getSharedPreferences("failed_sync", 0).getLong(account, 0)
            assertTrue(recorded >= now)
            assertEquals(300, FailedSync.waitSeconds(context, account, recorded))
            assertEquals(1, FailedSync.waitSeconds(context, account, recorded + 299999))
            assertEquals(0, FailedSync.waitSeconds(context, account, recorded + 300000))
            assertEquals(0, FailedSync.waitSeconds(context, "other", recorded))
            assertEquals("Exam History (NETWORK)", optionalWarning(JSONObject()
                .put("stage", "Exam History").put("code", "NETWORK")))
            assertNull(optionalWarning(JSONObject().put("stage", "private").put("code", "NETWORK")))
        } finally {
            context.getSharedPreferences("failed_sync", 0).edit().remove(account).apply()
        }
    }

    @Test fun encryptedHandoffAndTampering() {
        PortalTransfer.prepare(context)
        val pub = Base64.decode(context.filesDir.resolve("pilot-public.b64").readText(),Base64.NO_WRAP)
        val app = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pub))
        val temp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val shared = KeyAgreement.getInstance("ECDH").run { init(temp.private); doPhase(app,true); generateSecret() }
        val key = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(shared),"AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key) }
        val courses = org.json.JSONArray()
        repeat(10) { n ->
            val slots = org.json.JSONArray()
            repeat(100) { t ->
                slots.put(org.json.JSONArray().put("2026-06-01").put(t*10).put(t*10+10).put(true))
            }
            courses.put(fixture().put("code","LAB$n").put("slots",slots))
        }
        val input = fixture().put("expected",10).put("courses",courses).toString().toByteArray()
        val stream = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(stream).use { it.write(input) }
        val bytes = cipher.doFinal(stream.toByteArray())
        fun envelope() = "MSRITian1." + listOf(temp.public.encoded,cipher.iv,bytes).joinToString(".") {
            Base64.encodeToString(it,Base64.NO_WRAP)
        } + ".end"
        assertEquals(10,PortalTransfer.read(envelope()).courses.size)
        assertEquals("Incomplete transfer",(runCatching { PortalTransfer.read(envelope().dropLast(8)) }.exceptionOrNull() as ImportFailure).reason)
        assertEquals(0.0,PortalTransfer.read(envelope()).courses.first().assessments.first().marks!!,0.0)
        bytes[0] = bytes[0].inc()
        assertTrue(runCatching { PortalTransfer.read(envelope()) }.isFailure)
    }

    @Test fun repeatedUnitsPartialRecoveryAndVerifiedReplacement() = runBlocking {
        val name = "units-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, AcademicDatabase::class.java, name).build()
        var db = open()
        try {
            val account = "a".repeat(32)
            val source = fixture()
            val slots = JSONArray("""[["2026-03-02",665,775,false],["2026-03-02",665,775,true],
                ["2026-03-02",665,775,true],["2026-03-03",-1,-1,false]]""")
            source.put("slots", slots).put("counts", JSONArray("[2,2]")).put("percent", 50)
            suspend fun save(): CourseSnapshot {
                val now = System.currentTimeMillis()
                val preview = parsePreview(source.put("readAt", now), preserveFutureSlots = true)
                val batch = preview.batch(4, account)
                AcademicRepository(db).savePortalBatch(batch, now, allowFutureSlots = true)
                return db.academicDao().findCourse(batch.courses.single().course.id)!!
            }
            val original = save()
            assertEquals(4, original.slots.size)
            assertEquals(2, original.slots.single { !it.present && it.startMinute == 665 }.occurrence)
            slots.put(slots.remove(0))
            assertEquals(original, save())
            db.close()
            db = open()
            assertEquals(original, db.academicDao().findCourse(original.course.id))
            source.remove("counts")
            source.put("attendanceIssue", "ATT_STATUS").put("slots", JSONArray())
            source.getJSONArray("marks").getJSONArray(0).put(2, 8)
            val partial = save()
            assertEquals(original.slots, partial.slots)
            assertEquals(8.0, partial.assessments.single { it.key == "quiz" }.marks!!, 0.0)
            assertFalse(partial.course.hasCompatibleCounts())
            source.remove("attendanceIssue")
            slots.remove(3)
            source.put("slots", slots)
            assertEquals(4, save().slots.size)
            source.put("counts", JSONArray("[2,1]"))
            assertEquals(4, save().slots.size) // dashboard percentage still describes the previous snapshot
            source.put("percent", 66.67).put("marksStale", true)
                .put("marks", JSONArray()).put("final", JSONArray("[null,null]"))
            val corrected = save()
            assertEquals(3, corrected.slots.size)
            assertEquals(partial.assessments, corrected.assessments)
            assertNull(corrected.course.attendanceIssue)
            assertTrue(corrected.course.marksStale)
            source.put("counts", JSONArray("[2,2]"))
            assertTrue(runCatching { save() }.isFailure)
            assertEquals(corrected, db.academicDao().findCourse(original.course.id))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun isolatedSemesterAndCorrection() = runBlocking {
        val name = "pilot-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context,AcademicDatabase::class.java,name)
            .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
            .build()
        var db = open()
        try {
            val obj = fixture()
            val course = parsePreview(obj)
            val batch = course.batch(4)
            val repo = AcademicRepository(db)
            repo.savePortal(batch, course.readAt)
            val id = batch.courses.single().course.id
            val saved = db.academicDao().findCourse(id)!!
            repo.savePortal(batch,course.readAt)
            assertEquals(saved,db.academicDao().findCourse(id))
            obj.getJSONArray("marks").getJSONArray(0).put(2,7.5)
            val changed = parsePreview(obj.put("readAt",System.currentTimeMillis()))
            repo.savePortal(changed.batch(4),changed.readAt)
            obj.getJSONArray("marks").remove(0)
            assertTrue(runCatching { repo.savePortal(parsePreview(obj).batch(4),changed.readAt) }.isFailure)
            db.close()
            db = open()
            val reopened = db.academicDao().findCourse(id)!!
            assertEquals(7.5,reopened.assessments.single { it.key == "quiz" }.marks!!,0.0)
            assertEquals(2,reopened.slots.size)
            assertFalse(batch.profile.editable)
            AcademicRepository(db).removePortal(batch.profile.id)
            assertNull(db.academicDao().findCourse(id))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun wholeSemesterCommitsOrKeepsPreviousCourses() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context,AcademicDatabase::class.java).build()
        try {
            val repo = AcademicRepository(db)
            val one = fixture()
            val two = fixture().put("code","LAB102")
            val rows = org.json.JSONArray().put(one).put(two)
            val payload = JSONObject().put("expected",2).put("courses",rows).put("semester",4)
            fun preview() = parsePreview(payload.put("readAt",System.currentTimeMillis()))
            val first = preview()
            repo.savePortal(first.batch(4),first.readAt)
            val id = courseKey("portal-4","LAB101")
            val original = db.academicDao().findCourse(id)
            repo.savePortal(first.batch(4),first.readAt)
            assertEquals(original,db.academicDao().findCourse(id))
            one.put("percent",91.5)
            two.getJSONArray("slots").remove(1)
            val partial = preview()
            assertTrue(runCatching { repo.savePortal(partial.batch(4),partial.readAt) }.isFailure)
            assertEquals(original,db.academicDao().findCourse(id))
            rows.put(1,one)
            assertTrue(runCatching { preview() }.isFailure)
            rows.remove(1)
            assertTrue(runCatching { preview() }.isFailure)
        } finally { db.close() }
    }

    @Test fun portalImportBatchesCourseReadsAndKeepsCommitSnapshots() = runBlocking {
        val snapshotReads = AtomicInteger()
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java)
            .setQueryCallback(Dispatchers.Unconfined) { sql, _ ->
                if (sql.startsWith("SELECT * FROM courses WHERE id ", ignoreCase = true)) {
                    snapshotReads.incrementAndGet()
                }
            }
            .build()
        try {
            val payload = JSONObject().put("expected", 10).put("semester", 4).put("courses", JSONArray().apply {
                repeat(10) { index -> put(fixture().put("code", "LAB${index + 101}")) }
            })
            fun preview() = parsePreview(payload.put("readAt", System.currentTimeMillis()))
            val commits = mutableListOf<AcademicRepository.PortalImportCommitEvent>()
            val repo = AcademicRepository(db, importCommitHook = AcademicRepository.PortalImportCommitHook { commits.add(it) })
            val first = preview()
            repo.savePortalBatch(first.batch(4), first.readAt)
            // Room scans the parent SELECT once for relation keys and again to build snapshots.
            assertEquals("First import uses two snapshot batches", 4, snapshotReads.getAndSet(0))
            assertTrue(commits.single().beforeCourses.isEmpty())
            assertEquals(10, commits.single().committedCourses.size)
            assertEquals(0.0, commits.single().committedCourses.first().assessments.single { it.key == "quiz" }.marks!!, 0.0)

            repo.savePortalBatch(first.batch(4), first.readAt)
            assertEquals("Replay uses one snapshot batch", 2, snapshotReads.getAndSet(0))
            val original = commits[1].beforeCourses
            assertEquals(commits[0].committedCourses, original)
            assertEquals(original, commits[1].committedCourses)

            payload.getJSONArray("courses").getJSONObject(0).getJSONArray("marks").getJSONArray(0).put(2, 7.5)
            val corrected = preview()
            repo.savePortalBatch(corrected.batch(4), corrected.readAt)
            assertEquals("Correction uses two snapshot batches", 4, snapshotReads.getAndSet(0))
            assertEquals(original, commits[2].beforeCourses)
            assertEquals(original.drop(1), commits[2].committedCourses.drop(1))
            assertEquals(7.5, commits[2].committedCourses.first().assessments.single { it.key == "quiz" }.marks!!, 0.0)
            assertEquals(commits[2].committedCourses, repo.courses("portal-4").first())
        } finally {
            db.close()
        }
    }

    @Test fun futureEntriesRequireReviewAndNeverBecomeAbsences() {
        val obj = fixture()
        val day = java.time.LocalDate.now().plusDays(2).toString()
        val slots = obj.getJSONArray("slots")
        slots.getJSONArray(1).put(0,day)
        val review = parsePreview(obj)
        assertEquals(listOf(day),review.excludedDates["LAB101"])
        val saved = review.batch(4).courses.single()
        assertEquals(1,saved.course.present)
        assertEquals(0,saved.course.absent)
        assertEquals(1,saved.course.conducted)
        assertEquals(89.5,saved.course.reportedPercent!!,0.0)
        assertEquals(1,saved.slots.size)
        slots.getJSONArray(0).put(0,day)
        val allFuture = parsePreview(obj).batch(4).courses.single()
        assertTrue(allFuture.slots.isEmpty())
        assertNull(allFuture.course.absent)
        slots.getJSONArray(0).put(2,0)
        assertTrue(runCatching { parsePreview(obj) }.isFailure)
    }

    @Test fun integratedPortalPreservesFutureSlotsHandlesCorrectionReplayAndRollover() = runBlocking {
        val today = LocalDate.of(2026, 12, 14)
        val clockDay1 = Clock.fixed(today.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        val clockDay3 = Clock.fixed(today.plusDays(2).atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        val name = "future-import-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, AcademicDatabase::class.java, name)
            .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
            .build()
        var db = open()
        try {
            val accountId = "0123456789abcdef0123456789abcdef"
            val readAt1 = clockDay1.millis()
            val payload = JSONObject().apply {
                put("expected", 2)
                put("semester", 4)
                put("readAt", readAt1)
                put("courses", JSONArray().apply {
                    put(JSONObject().apply {
                        put("code", "CS401")
                        put("name", "Synthetic Systems")
                        put("percent", 75.0)
                        put("final", JSONArray().put(35).put(50))
                        put("slots", JSONArray().apply {
                            put(JSONArray().put("2026-12-10").put(540).put(600).put(true))
                            put(JSONArray().put("2026-12-12").put(540).put(600).put(false))
                            put(JSONArray().put("2026-12-16").put(540).put(600).put(true))
                            put(JSONArray().put("2026-12-18").put(540).put(600).put(true))
                        })
                        put("marks", JSONArray().apply {
                            put(JSONArray().put("Quiz 1").put("PUBLISHED").put(0).put(10))
                            put(JSONArray().put("Project").put("PENDING").put(JSONObject.NULL).put(JSONObject.NULL))
                        })
                    })
                    put(JSONObject().apply {
                        put("code", "CSL402")
                        put("name", "Synthetic Future Lab")
                        put("percent", 100.0)
                        put("final", JSONArray().put(JSONObject.NULL).put(JSONObject.NULL))
                        put("slots", JSONArray().apply {
                            put(JSONArray().put("2026-12-19").put(600).put(720).put(true))
                        })
                        put("marks", JSONArray().apply {
                            put(JSONArray().put("Lab 1").put("PUBLISHED").put(18).put(20))
                        })
                    })
                })
            }

            val preview = parsePreview(
                obj = payload,
                now = readAt1,
                preserveFutureSlots = true,
                today = today,
            )
            assertTrue(preview.excludedDates.isEmpty())
            val repo = AcademicRepository(db, clockDay1)
            val savedBatch = repo.resolveAndSavePortalSemester(
                accountId = accountId,
                detectedSemester = preview.suggestedSemester,
                readAt = preview.readAt,
                incomingCodes = setOf("CS401", "CSL402"),
                allowFutureSlots = true,
            ) { sem -> preview.batch(sem, accountId, "Mira Example") }
            val profileId = savedBatch.profile.id
            assertEquals("portal-$accountId-4", profileId)

            val firstCourses = repo.courses(profileId).first()
            val cs401 = firstCourses.single { it.course.code == "CS401" }
            assertEquals(3, cs401.course.present)
            assertEquals(1, cs401.course.absent)
            assertEquals(4, cs401.course.conducted)
            assertEquals(75.0, cs401.course.reportedPercent!!, 0.0)
            assertEquals(4, cs401.slots.size)
            assertTrue(cs401.slots.any { it.date == "2026-12-16" && it.present })
            assertEquals(0.0, cs401.assessments.single { it.key == "quiz 1" }.marks!!, 0.0)
            assertNull(cs401.assessments.single { it.key == "project" }.marks)

            // Replay identical payload: DB row unchanged including savedAt
            val beforeReplay = db.academicDao().findCourse(cs401.course.id)!!
            repo.savePortalBatch(savedBatch, preview.readAt, requireCompleteRoster = true, allowFutureSlots = true)
            assertEquals(beforeReplay, db.academicDao().findCourse(cs401.course.id))

            // Correction: portal flips future 2026-12-18 from Present to Absent & percent to 50.0
            val coursesJson = payload.getJSONArray("courses")
            val cs401Json = coursesJson.getJSONObject(0)
            cs401Json.put("percent", 50.0)
            cs401Json.getJSONArray("slots").getJSONArray(3).put(3, false)
            val readAt2 = clockDay1.millis() + 5_000L
            payload.put("readAt", readAt2)
            val correctedPreview = parsePreview(payload, now = readAt2, preserveFutureSlots = true, today = today)
            val correctedBatch = correctedPreview.batch(4, accountId, "Mira Example")
            repo.savePortalBatch(correctedBatch, correctedPreview.readAt, requireCompleteRoster = true, allowFutureSlots = true)

            val afterCorrection = repo.courses(profileId).first().single { it.course.code == "CS401" }
            assertEquals(2, afterCorrection.course.present)
            assertEquals(2, afterCorrection.course.absent)
            assertEquals(4, afterCorrection.course.conducted)
            assertEquals(50.0, afterCorrection.course.reportedPercent!!, 0.0)
            assertFalse(afterCorrection.slots.single { it.date == "2026-12-18" }.present)

            // Offline reopen with rolled-forward local date moves 2026-12-16 into elapsed without DB writes
            db.close()
            db = open()
            val reopenedCourses = AcademicRepository(db, clockDay3).courses(profileId).first()
            val partitionDay1 = reopenedCourses.single { it.course.code == "CS401" }.partitionAttendance(today)
            val partitionDay3 = reopenedCourses.single { it.course.code == "CS401" }.partitionAttendance(LocalDate.now(clockDay3))
            assertEquals(2, partitionDay1.throughTodayCourse.conducted)
            assertEquals(2, partitionDay1.advanceCount)
            assertEquals(3, partitionDay3.throughTodayCourse.conducted)
            assertEquals(1, partitionDay3.advanceCount)
            assertEquals(50.0, partitionDay3.throughTodayCourse.reportedPercent!!, 0.0)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun semesterResolutionMatchesExactRosterOrFailsClosedAndKeepsManualStrict() = runBlocking {
        val today = LocalDate.of(2026, 12, 14)
        val clock = Clock.fixed(today.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        try {
            val repo = AcademicRepository(db, clock)
            val accountId = "fedcba9876543210fedcba9876543210"
            val otherAccountId = "00000000000000000000000000000001"

            fun mkBatch(acc: String, sem: Int, codes: List<String>, future: Boolean = false): AcademicBatch {
                val profileId = "portal-$acc-$sem"
                val profile = Profile(profileId, "Student", sem)
                val courses = codes.map { code ->
                    val cid = courseKey(profileId, code)
                    val slots = buildList {
                        add(AttendanceSlot(cid, today.minusDays(1).toString(), 540, 600, true))
                        if (future) add(AttendanceSlot(cid, today.plusDays(2).toString(), 540, 600, true))
                    }
                    CourseSnapshot(
                        course = Course(cid, profileId, code, "Course $code", CourseType.THEORY, slots.size, 0, slots.size, 100.0),
                        slots = slots,
                    )
                }
                return AcademicBatch(profile, courses)
            }

            // Missing semester with no saved same-account profile fails closed
            assertTrue(
                runCatching {
                    repo.resolveAndSavePortalSemester(accountId, 0, clock.millis(), setOf("CS501", "CS502"), true) { sem ->
                        mkBatch(accountId, sem, listOf("CS501", "CS502"))
                    }
                }.exceptionOrNull() is UnresolvedSemesterException,
            )

            val roster = listOf("CS502", "CS501")
            // Save foreign account sem 5 + same account sem 5 with matching roster
            repo.savePortalBatch(mkBatch(otherAccountId, 5, listOf("CS501", "CS502")), clock.millis(), true, true)
            assertTrue(repo.cacheRosterMatches(accountId, roster).isEmpty())
            repo.savePortalBatch(mkBatch(accountId, 5, listOf("CS501", "CS502")), clock.millis(), true, false)
            assertEquals("portal-$accountId-5", repo.cacheRosterMatches(accountId, roster).single().id)
            for (bad in listOf(roster.drop(1), roster + "CS503", roster + "CS501", emptyList())) {
                assertTrue(repo.cacheRosterMatches(accountId, bad).isEmpty())
            }

            // Ambiguous incoming roster (missing or extra course) fails closed and keeps snapshot intact
            assertTrue(
                runCatching {
                    repo.resolveAndSavePortalSemester(accountId, 0, clock.millis(), setOf("CS501"), true) { sem ->
                        mkBatch(accountId, sem, listOf("CS501"))
                    }
                }.exceptionOrNull() is UnresolvedSemesterException,
            )

            // Unambiguous exact saved roster match resolves to sem 5 and persists future slot
            val resolved = repo.resolveAndSavePortalSemester(accountId, 0, clock.millis(), setOf("CS501", "CS502"), true) { sem ->
                mkBatch(accountId, sem, listOf("CS501", "CS502"), future = true)
            }
            assertEquals(5, resolved.profile.semester)
            assertEquals(setOf(today.minusDays(1).toString(), today.plusDays(2).toString()),
                repo.courses("portal-$accountId-5").first().first().slots.map { it.date }.toSet())

            // Second saved semester with identical codes makes detection=0 ambiguous -> fail closed
            repo.savePortalBatch(mkBatch(accountId, 6, listOf("CS501", "CS502")), clock.millis(), true, false)
            assertEquals(2, repo.cacheRosterMatches(accountId, roster).size)
            assertTrue(
                runCatching {
                    repo.resolveAndSavePortalSemester(accountId, 0, clock.millis(), setOf("CS501", "CS502"), true) { sem ->
                        mkBatch(accountId, sem, listOf("CS501", "CS502"))
                    }
                }.exceptionOrNull() is UnresolvedSemesterException,
            )

            // Stale readAt rejected on portal path
            assertTrue(
                runCatching {
                    repo.resolveAndSavePortalSemester(accountId, 5, clock.millis() - 3_700_000L, setOf("CS501", "CS502"), true) { sem ->
                        mkBatch(accountId, sem, listOf("CS501", "CS502"))
                    }
                }.isFailure,
            )

            // Manual / demo / non-future save paths still reject future dates
            val manualFuture = AcademicBatch(
                profile = Profile("manual-1", "Manual", 1),
                courses = listOf(
                    CourseSnapshot(
                        course = Course(courseKey("manual-1", "M1"), "manual-1", "M1", "Manual", CourseType.THEORY, 1, 0, 1, 100.0),
                        slots = listOf(AttendanceSlot(courseKey("manual-1", "M1"), today.plusDays(1).toString(), 540, 600, true)),
                    ),
                ),
            )
            assertTrue(runCatching { repo.applyBatch(manualFuture) }.isFailure)
            assertTrue(runCatching { repo.savePortalBatch(mkBatch(accountId, 5, listOf("CS501", "CS502"), future = true), clock.millis(), true, allowFutureSlots = false) }.isFailure)
        } finally {
            db.close()
        }
    }

    @Test
    fun parsePreviewAndPortalScheduleImportSupportReplayCorrectionsPartialConflictsAndIsolation() = runBlocking {
        val dbName = "portal-schedule-${UUID.randomUUID()}.db"
        val today = LocalDate.now()
        val fixedNow = today.atTime(10, 0).toInstant(ZoneOffset.UTC)
        val clock = Clock.fixed(fixedNow, ZoneOffset.UTC)
        val accountA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val accountB = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        fun openDb() = Room.databaseBuilder(context, AcademicDatabase::class.java, dbName)
            .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
            .build()

        fun buildPayloadJson(
            readAtMillis: Long,
            dashSem: Int = 0,
            ttStatus: String = "AVAILABLE",
            ttSem: Int = 3,
            ttBranch: String? = "CS",
            ttSection: String? = "B",
            room: String = "ESB 204",
            weekRanges: JSONArray = JSONArray().put(JSONArray().put("2026-09-07").put("2026-09-12")),
            includeExtraWeek2: Boolean = false,
            evStatus: String = "AVAILABLE",
            evSem: Int? = 3,
            eventTitle2: String? = "Sample holiday",
            semConflict: Boolean = false,
        ): JSONObject {
            val slotDate = today.minusDays(1).toString()
            val c1 = JSONObject()
                .put("code", "24CS31")
                .put("name", "Sample Core")
                .put("percent", 100.0)
                .put("slots", JSONArray().put(JSONArray().put(slotDate).put(540).put(600).put(true)))
                .put("marks", JSONArray().put(JSONArray().put("CIE 1").put("PUBLISHED").put(20).put(25)))
                .put("final", JSONArray().put(20).put(25))
            val c2 = JSONObject()
                .put("code", "24CSL36")
                .put("name", "Sample Lab")
                .put("percent", 100.0)
                .put("slots", JSONArray().put(JSONArray().put(slotDate).put(660).put(770).put(true)))
                .put("marks", JSONArray().put(JSONArray().put("Lab").put("PUBLISHED").put(18).put(20)))
                .put("final", JSONArray().put(18).put(20))

            val ttEntries = JSONArray()
                .put(
                    JSONObject()
                        .put("courseCode", "24CS31")
                        .put("date", "2026-09-07")
                        .put("dayOfWeek", 1)
                        .put("startMinute", 540)
                        .put("endMinute", 650)
                        .put("room", room),
                )
                .put(
                    JSONObject()
                        .put("courseCode", "24CSL36")
                        .put("date", "2026-09-07")
                        .put("dayOfWeek", 1)
                        .put("startMinute", 675)
                        .put("endMinute", 785)
                        .put("batch", "BATCH 1")
                        .put("room", "LAB 101"),
                )
                .put(
                    // Alternate non-enrolled scheme code must be ignored gracefully
                    JSONObject()
                        .put("courseCode", "21CS99")
                        .put("date", "2026-09-07")
                        .put("dayOfWeek", 1)
                        .put("startMinute", 540)
                        .put("endMinute", 650)
                        .put("room", "ESB 999"),
                )
            if (includeExtraWeek2) {
                ttEntries.put(
                    JSONObject()
                        .put("courseCode", "24CS31")
                        .put("date", "2026-09-14")
                        .put("dayOfWeek", 1)
                        .put("startMinute", 540)
                        .put("endMinute", 650)
                        .put("room", "LHC 201"),
                )
            }

            val ttObj = JSONObject()
                .put("status", ttStatus)
                .put("semester", if (ttSem > 0) ttSem else JSONObject.NULL)
                .put("branch", ttBranch ?: JSONObject.NULL)
                .put("section", ttSection ?: JSONObject.NULL)
                .put("scopeStart", "2026-09-07")
                .put("scopeEnd", if (includeExtraWeek2) "2026-09-19" else "2026-09-12")
                .put("weekRanges", weekRanges)
                .put("entries", ttEntries)
                .put("conflict", false)

            val evArr = JSONArray()
                .put(
                    JSONObject()
                        .put("sourceKey", "reminder|2026-09-07|orientation")
                        .put("kind", "REMINDER")
                        .put("title", "Orientation")
                        .put("date", "2026-09-07"),
                )
            if (eventTitle2 != null) {
                evArr.put(
                    JSONObject()
                        .put("sourceKey", "holiday|2026-09-21|sample holiday")
                        .put("kind", "HOLIDAY")
                        .put("title", eventTitle2)
                        .put("date", "2026-09-21"),
                )
            }

            val evObj = JSONObject()
                .put("status", evStatus)
                .put("semester", evSem ?: JSONObject.NULL)
                .put("startDate", "2026-09-01")
                .put("endDate", "2026-12-31")
                .put("events", evArr)
                .put("conflict", false)

            return JSONObject()
                .put("readAt", readAtMillis)
                .put("semester", dashSem)
                .put("semesterConflict", semConflict)
                .put("expected", 2)
                .put("courses", JSONArray().put(c1).put(c2))
                .put("timetable", ttObj)
                .put("events", evObj)
        }

        try {
            // Cross-page conflict in parsePreview sets semesterConflict = true
            val conflictPreview = parsePreview(
                buildPayloadJson(fixedNow.toEpochMilli(), dashSem = 4, ttSem = 3, evSem = 3),
                now = fixedNow.toEpochMilli(),
                preserveFutureSlots = true,
                today = today,
            )
            assertTrue(conflictPreview.semesterConflict)
            assertEquals(0, conflictPreview.suggestedSemester)

            val db1 = openDb()
            try {
                val repo = AcademicRepository(db1, clock)
                val profileIdA = "portal-$accountA-3"
                val preview1 = parsePreview(
                    buildPayloadJson(
                        readAtMillis = fixedNow.toEpochMilli(),
                        weekRanges = JSONArray()
                            .put(JSONArray().put("2026-09-07").put("2026-09-12"))
                            .put(JSONArray().put("2026-09-14").put("2026-09-19")),
                        includeExtraWeek2 = true,
                    ),
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                assertEquals(3, preview1.suggestedSemester)
                assertEquals("CS", preview1.branch)
                assertEquals("B", preview1.section)

                val saved1 = repo.resolveAndSavePortalSemester(
                    accountId = accountA,
                    detectedSemester = preview1.suggestedSemester,
                    readAt = preview1.readAt,
                    incomingCodes = preview1.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = preview1.timetable,
                    eventsImport = preview1.events,
                ) { sem -> preview1.batch(sem, accountA, "Mira Example") }
                assertEquals("CS", saved1.profile.branch)
                assertEquals("B", saved1.profile.section)
                assertEquals(3, repo.timetable(profileIdA).first().size) // 24CS31 W1, 24CSL36 W1, 24CS31 W2 (21CS99 ignored)
                assertEquals(2, repo.plans(profileIdA).first().size)

                // Replay with identical payload preserves exact rows; add manual class + manual plan; check portal event
                repo.resolveAndSavePortalSemester(
                    accountId = accountA,
                    detectedSemester = preview1.suggestedSemester,
                    readAt = preview1.readAt,
                    incomingCodes = preview1.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = preview1.timetable,
                    eventsImport = preview1.events,
                ) { sem -> preview1.batch(sem, accountA, "Mira Example") }

                val manualClass = TimetableEntry("manual-1", profileIdA, courseKey(profileIdA, "24CS31"), 3, 600, 655, "MAN 101")
                repo.saveTimetableEntry(profileIdA, manualClass)
                val manualPlan = PlanItem(profileIdA, "manual-p1", PlanKind.STUDY, "Manual Revision", "2026-09-10")
                repo.savePlan(profileIdA, manualPlan)
                val orientPlan = repo.plans(profileIdA).first().single { it.title == "Orientation" }
                repo.setPlanCompleted(profileIdA, orientPlan.id, true)

                // Partial failure covering only Week 1 with room correction preserves Week 2 portal class + manual + completion state
                val previewPartial = parsePreview(
                    buildPayloadJson(
                        readAtMillis = fixedNow.toEpochMilli(),
                        ttStatus = "PARTIAL",
                        room = "ESB 210",
                        weekRanges = JSONArray().put(JSONArray().put("2026-09-07").put("2026-09-12")),
                        includeExtraWeek2 = false,
                        evStatus = "UNAVAILABLE",
                        evSem = null,
                        eventTitle2 = null,
                    ),
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                repo.resolveAndSavePortalSemester(
                    accountId = accountA,
                    detectedSemester = previewPartial.suggestedSemester,
                    readAt = previewPartial.readAt,
                    incomingCodes = previewPartial.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = previewPartial.timetable,
                    eventsImport = previewPartial.events,
                ) { sem -> previewPartial.batch(sem, accountA, null) }

                val ttAfterPartial = repo.timetable(profileIdA).first()
                assertEquals(4, ttAfterPartial.size) // manual-1 + W1 corrected 24CS31 + W1 24CSL36 + preserved W2 24CS31
                assertEquals("ESB 210", ttAfterPartial.single { it.date == "2026-09-07" && it.batch == null }.room)
                assertTrue(ttAfterPartial.any { it.date == "2026-09-14" && it.room == "LHC 201" })
                assertTrue(ttAfterPartial.any { it.id == "manual-1" && it.source == EntrySource.MANUAL })

                val plansAfterUnavailable = repo.plans(profileIdA).first()
                assertEquals(3, plansAfterUnavailable.size) // Orientation (completed), Sample holiday, manual-p1
                assertTrue(plansAfterUnavailable.single { it.id == orientPlan.id }.completed)

                // Unknown metadata (branch/section/name omitted) preserves saved name, branch, section
                val previewUnknownMeta = parsePreview(
                    buildPayloadJson(
                        readAtMillis = fixedNow.toEpochMilli(),
                        dashSem = 3,
                        ttStatus = "UNAVAILABLE",
                        ttSem = 0,
                        ttBranch = null,
                        ttSection = null,
                        evStatus = "UNAVAILABLE",
                        evSem = null,
                    ),
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                val preserved = repo.resolveAndSavePortalSemester(
                    accountId = accountA,
                    detectedSemester = previewUnknownMeta.suggestedSemester,
                    readAt = previewUnknownMeta.readAt,
                    incomingCodes = previewUnknownMeta.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = previewUnknownMeta.timetable,
                    eventsImport = previewUnknownMeta.events,
                ) { sem -> previewUnknownMeta.batch(sem, accountA, null) }
                assertEquals("Mira Example", preserved.profile.name)
                assertEquals("CS", preserved.profile.branch)
                assertEquals("B", preserved.profile.section)

                // Conflicting branch/section against saved profile fails closed without changing DB
                val previewConflictBranch = parsePreview(
                    buildPayloadJson(
                        readAtMillis = fixedNow.toEpochMilli(),
                        ttBranch = "EC",
                        ttSection = "B",
                        evSem = 3,
                    ),
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                assertTrue(
                    runCatching {
                        repo.resolveAndSavePortalSemester(
                            accountId = accountA,
                            detectedSemester = previewConflictBranch.suggestedSemester,
                            readAt = previewConflictBranch.readAt,
                            incomingCodes = previewConflictBranch.courses.map { it.course.code }.toSet(),
                            allowFutureSlots = true,
                            timetableImport = previewConflictBranch.timetable,
                            eventsImport = previewConflictBranch.events,
                        ) { sem -> previewConflictBranch.batch(sem, accountA, "Mira Example") }
                    }.exceptionOrNull() is SemesterConflictException,
                )
                assertEquals("CS", repo.profiles.first().single { it.id == profileIdA }.branch)

                // Foreign account B cannot see account A data
                assertTrue(repo.timetable("portal-$accountB-3").first().isEmpty())
                assertTrue(repo.plans("portal-$accountB-3").first().isEmpty())
            } finally {
                db1.close()
            }

            // Reopen DB offline and verify branch, section, portal entries, manual entries & sync status persist
            val db2 = openDb()
            try {
                val repo2 = AcademicRepository(db2, clock)
                val profileIdA = "portal-$accountA-3"
                val reopenedProfile = repo2.profiles.first().single { it.id == profileIdA }
                assertEquals("CS", reopenedProfile.branch)
                assertEquals("B", reopenedProfile.section)
                assertEquals(4, repo2.timetable(profileIdA).first().size)
                assertEquals(3, repo2.plans(profileIdA).first().size)
                val status = repo2.portalSyncStatus(profileIdA).first()
                assertNotNull(status)
                assertEquals(PortalSectionStatus.UNAVAILABLE, status!!.timetableStatus)
                assertEquals("2026-09-07", status.timetableScopeStart)
                assertEquals("2026-09-14", status.timetableScopeEnd)
                assertEquals("2026-09-01", status.eventsStartDate)
                assertEquals("2026-12-31", status.eventsEndDate)

                // Partial COE import with newly valid event preserves prior portal events & completion state
                val orientId = repo2.plans(profileIdA).first().single { it.title == "Orientation" }.id
                val partialCoeJson = buildPayloadJson(
                    readAtMillis = fixedNow.toEpochMilli(),
                    ttStatus = "UNAVAILABLE",
                    ttSem = 0,
                    ttBranch = null,
                    ttSection = null,
                    evStatus = "PARTIAL",
                    evSem = 3,
                    eventTitle2 = null,
                ).apply {
                    getJSONObject("events").put(
                        "events",
                        JSONArray().put(
                            JSONObject()
                                .put("sourceKey", "exam|2026-09-15|minor-exam i")
                                .put("kind", "EXAM")
                                .put("title", "Minor-Exam I")
                                .put("date", "2026-09-15"),
                        ),
                    )
                }
                val partialCoePreview = parsePreview(
                    partialCoeJson,
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                repo2.resolveAndSavePortalSemester(
                    accountId = accountA,
                    detectedSemester = partialCoePreview.suggestedSemester,
                    readAt = partialCoePreview.readAt,
                    incomingCodes = partialCoePreview.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = partialCoePreview.timetable,
                    eventsImport = partialCoePreview.events,
                ) { sem -> partialCoePreview.batch(sem, accountA, null) }

                val plansAfterPartialCoe = repo2.plans(profileIdA).first()
                assertTrue(plansAfterPartialCoe.any { it.id == orientId && it.completed })
                assertTrue(plansAfterPartialCoe.any { it.title == "Minor-Exam I" && it.kind == PlanKind.EXAM })
                assertEquals(PortalSectionStatus.PARTIAL, repo2.portalSyncStatus(profileIdA).first()?.eventsStatus)

                // Account B sync for same semester 3 remains strictly isolated from Account A
                val previewB = parsePreview(
                    buildPayloadJson(
                        readAtMillis = fixedNow.toEpochMilli(),
                        ttBranch = "IS",
                        ttSection = "A",
                        evSem = 3,
                    ),
                    now = fixedNow.toEpochMilli(),
                    preserveFutureSlots = true,
                    today = today,
                )
                repo2.resolveAndSavePortalSemester(
                    accountId = accountB,
                    detectedSemester = previewB.suggestedSemester,
                    readAt = previewB.readAt,
                    incomingCodes = previewB.courses.map { it.course.code }.toSet(),
                    allowFutureSlots = true,
                    timetableImport = previewB.timetable,
                    eventsImport = previewB.events,
                ) { sem -> previewB.batch(sem, accountB, "Other Student") }
                val profileIdB = "portal-$accountB-3"
                assertEquals("IS", repo2.profiles.first().single { it.id == profileIdB }.branch)
                assertEquals("A", repo2.profiles.first().single { it.id == profileIdB }.section)
                assertEquals("CS", repo2.profiles.first().single { it.id == profileIdA }.branch)
                assertEquals(4, repo2.plans(profileIdA).first().size)
                assertEquals(2, repo2.plans(profileIdB).first().size)
            } finally {
                db2.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
