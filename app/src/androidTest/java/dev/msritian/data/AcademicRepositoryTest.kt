package dev.msritian.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcademicRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val start = Instant.parse("2026-06-12T00:00:00Z")
    private fun clock(seconds: Long) = Clock.fixed(start.plusSeconds(seconds), ZoneOffset.UTC)

    @Test
    fun demoReplayKeepsItsTimestampAndCorrectionsUseTheExistingKeys() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build().withDatabase { db ->
            val demo = demoBatch()
            val first = AcademicRepository(db, clock(0))
            val later = AcademicRepository(db, clock(60))
            first.applyBatch(demo)
            val initial = first.courses(DEMO_PROFILE).first()
            later.applyBatch(demo)
            assertEquals(initial, later.courses(DEMO_PROFILE).first())

            val course = demo.courses.first()
            val slot = course.slots.last().copy(present = true)
            val published = course.assessments.last().copy(publication = Publication.PUBLISHED, marks = 24.0)
            later.applyBatch(demo.copy(courses = listOf(course.copy(slots = listOf(slot), assessments = listOf(published)))))
            val changed = later.courses(DEMO_PROFILE).first().first { it.course.id == course.course.id }
            assertEquals(2, changed.slots.size)
            assertTrue(changed.slots.all { it.present })
            assertEquals(setOf(55, 110), changed.slots.map { it.endMinute - it.startMinute }.toSet())
            assertEquals(3, changed.assessments.size)
            assertEquals(published, changed.assessments.single { it.key == published.key })
            assertEquals(clock(60).millis(), changed.course.savedAt)

            val invalidSlot = slot.copy(date = "2027-01-01")
            assertTrue(runCatching { later.applyBatch(demo.copy(courses = listOf(course.copy(slots = listOf(invalidSlot))))) }
                .exceptionOrNull() is IllegalArgumentException)
            val duplicates = course.copy(slots = listOf(slot, slot))
            assertTrue(runCatching { later.applyBatch(demo.copy(courses = listOf(duplicates))) }
                .exceptionOrNull() is IllegalArgumentException)
            assertEquals(changed, later.courses(DEMO_PROFILE).first().first { it.course.id == course.course.id })
        }
    }

    @Test
    fun reopeningRetainsSeparateProfilesAndDistinguishesZeroFromMissing() = runBlocking {
        val name = "phase1-test-${UUID.randomUUID()}.db"
        val personal = Profile("personal", "Fictional", 3)
        val course = Course(courseKey(personal.id, "CS301"), personal.id, "CS301", "Your Course", CourseType.THEORY)
        try {
            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                val repository = AcademicRepository(db, clock(0))
                repository.applyBatch(demoBatch())
                repository.applyBatch(AcademicBatch(personal))
                repository.saveCourse(personal.id, course, creating = true)
                val duplicateError = runCatching {
                    repository.saveCourse(personal.id, course.copy(name = "Duplicate"), creating = true)
                }.exceptionOrNull()
                assertTrue(duplicateError is IllegalArgumentException)
                repository.saveAssessment(course.id, Assessment(course.id, "one", "Quiz", "Quiz", Publication.PUBLISHED, 0.0, 10.0))
                repository.saveAssessment(course.id, Assessment(course.id, "two", "Test", "Test", Publication.PENDING, maximum = 20.0))
            }
            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                val repository = AcademicRepository(db, clock(60))
                val local = repository.courses(personal.id).first().single()
                assertEquals("Your Course", local.course.name)
                assertNull(local.course.calculatedPercent)
                assertNull(local.course.finalCie)
                assertEquals(0.0, local.assessments.single { it.key == "one" }.marks!!, 0.0)
                assertNull(local.assessments.single { it.key == "two" }.marks)
                val demo = repository.courses(DEMO_PROFILE).first()
                assertEquals(3, demo.size)
                assertEquals(100.0 * 33 / 37, demo.first { it.course.code == "CS301" }.course.calculatedPercent!!, 0.0001)
                assertNull(demo.first { it.course.code == "CSL302" }.course.calculatedPercent)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersion1DatabaseAndPreservesAcademicAndTimetableRecords() = runBlocking {
        val name = "migration-v1-v2-${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        val accountId = "0123456789abcdef0123456789abcdef"
        val profileId = "portal-$accountId-4"
        val courseId = courseKey(profileId, "CS301")

        try {
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
                raw.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `semester` INTEGER NOT NULL, `section` TEXT, `demo` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `courses` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `code` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `present` INTEGER, `absent` INTEGER, `conducted` INTEGER, `reportedPercent` REAL, `threshold` REAL NOT NULL, `equalWeight` INTEGER NOT NULL, `finalCie` REAL, `maxCie` REAL, `sourceDate` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_courses_profileId_code` ON `courses` (`profileId`, `code`)")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `assessments` (`courseId` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT NOT NULL, `category` TEXT NOT NULL, `publication` TEXT NOT NULL, `marks` REAL, `maximum` REAL, `average` REAL, PRIMARY KEY(`courseId`, `key`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `attendance_slots` (`courseId` TEXT NOT NULL, `date` TEXT NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `present` INTEGER NOT NULL, PRIMARY KEY(`courseId`, `date`, `startMinute`, `endMinute`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                raw.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '616ea6be21e146a5caf0c646b60fa87f')")

                raw.execSQL("INSERT INTO profiles VALUES ('$profileId', 'Mira Example', 4, NULL, 0)")
                raw.execSQL("INSERT INTO courses VALUES ('$courseId', '$profileId', 'CS301', 'Fictional Systems', 'THEORY', 33, 4, 37, 89.19, 85.0, 1, 47.0, 50.0, '2026-06-10', 1000)")
                raw.execSQL("INSERT INTO assessments VALUES ('$courseId', 't1', 'T1', 'Test', 'PUBLISHED', 25.0, 30.0, 22.0)")
                raw.execSQL("INSERT INTO attendance_slots VALUES ('$courseId', '2026-06-08', 540, 595, 1)")
                raw.version = 1
            }

            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                val repo = AcademicRepository(db, clock(60))
                val migratedCourses = repo.courses(profileId).first()
                assertEquals(1, migratedCourses.size)
                assertEquals("Fictional Systems", migratedCourses.single().course.name)
                assertEquals(25.0, migratedCourses.single().assessments.single().marks!!, 0.0)
                assertEquals(1, migratedCourses.single().slots.size)

                val entry = TimetableEntry(
                    id = "tt-migrated-1",
                    profileId = profileId,
                    courseId = courseId,
                    dayOfWeek = 1,
                    startMinute = 540,
                    endMinute = 595,
                    room = "DES 201",
                )
                repo.saveTimetableEntry(profileId, entry)
            }

            // Upgrade an authentic v2 database with an existing weekly class and no v3/v4 schema.
            val v2Name = "migration-v2-v4-${UUID.randomUUID()}.db"
            val v2File = context.getDatabasePath(v2Name)
            try {
                SQLiteDatabase.openOrCreateDatabase(v2File, null).use { raw ->
                    raw.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `semester` INTEGER NOT NULL, `section` TEXT, `demo` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    raw.execSQL("CREATE TABLE IF NOT EXISTS `courses` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `code` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `present` INTEGER, `absent` INTEGER, `conducted` INTEGER, `reportedPercent` REAL, `threshold` REAL NOT NULL, `equalWeight` INTEGER NOT NULL, `finalCie` REAL, `maxCie` REAL, `sourceDate` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_courses_profileId_code` ON `courses` (`profileId`, `code`)")
                    raw.execSQL("CREATE TABLE IF NOT EXISTS `assessments` (`courseId` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT NOT NULL, `category` TEXT NOT NULL, `publication` TEXT NOT NULL, `marks` REAL, `maximum` REAL, `average` REAL, PRIMARY KEY(`courseId`, `key`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    raw.execSQL("CREATE TABLE IF NOT EXISTS `attendance_slots` (`courseId` TEXT NOT NULL, `date` TEXT NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `present` INTEGER NOT NULL, PRIMARY KEY(`courseId`, `date`, `startMinute`, `endMinute`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    raw.execSQL("CREATE TABLE IF NOT EXISTS `timetable_entries` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `courseId` TEXT NOT NULL, `dayOfWeek` INTEGER NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `room` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    raw.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_profileId_dayOfWeek_startMinute` ON `timetable_entries` (`profileId`, `dayOfWeek`, `startMinute`)")
                    raw.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_courseId` ON `timetable_entries` (`courseId`)")
                    raw.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                    raw.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '106f77cf8c8a287f64f13a6c0f73e9e9')")

                    raw.execSQL("INSERT INTO profiles VALUES ('$profileId', 'Mira Example', 4, NULL, 0)")
                    raw.execSQL("INSERT INTO courses VALUES ('$courseId', '$profileId', 'CS301', 'Fictional Systems', 'THEORY', 33, 4, 37, 89.19, 85.0, 1, 47.0, 50.0, '2026-06-10', 1000)")
                    raw.execSQL("INSERT INTO timetable_entries VALUES ('tt-migrated-1', '$profileId', '$courseId', 1, 540, 595, 'DES 201', 1000)")
                    raw.version = 2
                }

                Room.databaseBuilder(context, AcademicDatabase::class.java, v2Name)
                    .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                    .build().withDatabase { db ->
                    val repo = AcademicRepository(db, clock(120))
                    assertTrue(repo.plans(profileId).first().isEmpty())
                    assertEquals(47.0, repo.courses(profileId).first().single().course.finalCie!!, 0.0)
                    val reopened = repo.timetable(profileId).first()
                    assertEquals(1, reopened.size)
                    assertEquals("DES 201", reopened.single().room)
                    assertEquals(courseId, reopened.single().courseId)
                }
            } finally {
                context.deleteDatabase(v2Name)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun timetableCrudOverlapValidationIsolationReplayCorrectionAndOfflineReopen() = runBlocking {
        val name = "timetable-repo-${UUID.randomUUID()}.db"
        val accountA = "0123456789abcdef0123456789abcdef"
        val accountB = "fedcba9876543210fedcba9876543210"
        val profileA4 = "portal-$accountA-4"
        val profileA5 = "portal-$accountA-5"
        val profileB4 = "portal-$accountB-4"

        fun makeBatch(profileId: String, nameLabel: String, semester: Int, percent: Double, finalCie: Double): AcademicBatch {
            val profile = Profile(profileId, nameLabel, semester)
            val cs = Course(
                id = courseKey(profileId, "CS301"),
                profileId = profileId,
                code = "CS301",
                name = "Fictional Systems",
                type = CourseType.OTHER,
                present = 27,
                absent = 3,
                conducted = 30,
                reportedPercent = percent,
                equalWeight = false,
                finalCie = finalCie,
                maxCie = 40.0,
            )
            val lab = Course(
                id = courseKey(profileId, "CSL302"),
                profileId = profileId,
                code = "CSL302",
                name = "Fictional Systems Lab",
                type = CourseType.OTHER,
                present = 8,
                absent = 2,
                conducted = 10,
                reportedPercent = 82.5,
                equalWeight = false,
                finalCie = 41.0,
                maxCie = 50.0,
            )
            val todayStr = LocalDate.now(clock(0)).toString()
            return AcademicBatch(
                profile = profile,
                courses = listOf(
                    CourseSnapshot(
                        course = cs,
                        assessments = listOf(Assessment(cs.id, "t1", "T1", "CIE", Publication.PUBLISHED, finalCie, 40.0)),
                        slots = listOf(AttendanceSlot(cs.id, todayStr, 540, 595, true)),
                    ),
                    CourseSnapshot(
                        course = lab,
                        assessments = listOf(Assessment(lab.id, "p1", "Practical", "CIE", Publication.PUBLISHED, 41.0, 50.0)),
                        slots = listOf(AttendanceSlot(lab.id, todayStr, 600, 710, true)),
                    ),
                ),
            )
        }

        try {
            val readAt = clock(0).millis()
            val batchA4 = makeBatch(profileA4, "Mira Example", 4, 90.0, 28.5)
            val batchA5 = makeBatch(profileA5, "Mira Example", 5, 92.0, 32.0)
            val batchB4 = makeBatch(profileB4, "Other Student", 4, 88.0, 30.0)

            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                val repo = AcademicRepository(db, clock(0))
                repo.savePortalBatch(batchA4, readAt)
                repo.savePortalBatch(batchA5, readAt)
                repo.savePortalBatch(batchB4, readAt)
                repo.applyBatch(demoBatch())

                val csA4 = courseKey(profileA4, "CS301")
                val labA4 = courseKey(profileA4, "CSL302")
                val csA5 = courseKey(profileA5, "CS301")
                val csB4 = courseKey(profileB4, "CS301")

                // Reject invalid entries: bad time, bad weekday, long room, demo profile, foreign course
                assertTrue(
                    runCatching {
                        repo.saveTimetableEntry(profileA4, TimetableEntry("bad1", profileA4, csA4, 1, 600, 540))
                    }.exceptionOrNull() is IllegalArgumentException,
                )
                assertTrue(
                    runCatching {
                        repo.saveTimetableEntry(profileA4, TimetableEntry("bad2", profileA4, csA4, 0, 540, 595))
                    }.exceptionOrNull() is IllegalArgumentException,
                )
                assertTrue(
                    runCatching {
                        repo.saveTimetableEntry(profileA4, TimetableEntry("bad3", profileA4, csA4, 1, 540, 595, room = "A".repeat(41)))
                    }.exceptionOrNull() is IllegalArgumentException,
                )
                assertTrue(
                    runCatching {
                        repo.saveTimetableEntry(DEMO_PROFILE, TimetableEntry("bad4", DEMO_PROFILE, courseKey(DEMO_PROFILE, "CS301"), 1, 540, 595))
                    }.exceptionOrNull() is IllegalArgumentException,
                )
                assertTrue(
                    runCatching {
                        repo.saveTimetableEntry(profileA4, TimetableEntry("bad5", profileA4, csB4, 1, 540, 595))
                    }.exceptionOrNull() is IllegalArgumentException,
                )

                // Save valid entry + back-to-back entry
                val e1 = repo.saveTimetableEntry(
                    profileA4,
                    TimetableEntry("e1", profileA4, csA4, 1, 540, 595, "  DES   302 "),
                )
                assertEquals("DES 302", e1.room)

                // Overlapping entry rejected
                val overlapErr = runCatching {
                    repo.saveTimetableEntry(profileA4, TimetableEntry("eOverlap", profileA4, labA4, 1, 570, 630))
                }.exceptionOrNull()
                assertTrue(overlapErr is IllegalArgumentException && overlapErr.message.orEmpty().contains("CS301"))

                // Back-to-back allowed
                repo.saveTimetableEntry(profileA4, TimetableEntry("e2", profileA4, labA4, 1, 595, 705, null))

                // Same weekday/time in different semester (A5) and different account (B4) allowed & isolated
                repo.saveTimetableEntry(profileA5, TimetableEntry("eA5", profileA5, csA5, 1, 540, 595, "LHC 101"))
                repo.saveTimetableEntry(profileB4, TimetableEntry("eB4", profileB4, csB4, 1, 540, 595, "LHC 202"))

                assertEquals(listOf("e1", "e2"), repo.timetable(profileA4).first().map { it.id })
                assertEquals(listOf("eA5"), repo.timetable(profileA5).first().map { it.id })
                assertEquals(listOf("eB4"), repo.timetable(profileB4).first().map { it.id })

                // Cross-profile delete prevented
                assertTrue(runCatching { repo.deleteTimetableEntry(profileB4, "e1") }.exceptionOrNull() is IllegalArgumentException)

                val plan = PlanItem(profileA4, "p1", PlanKind.EXAM, "Quiz", "2026-06-11", 540, csA4)
                repo.savePlan(profileA4, plan)
                repo.savePlan(profileA4, plan)
                assertEquals(listOf(plan), repo.plans(profileA4).first())
                assertTrue(repo.plans(profileA5).first().isEmpty())
                assertTrue(repo.plans(profileB4).first().isEmpty())
                assertTrue(runCatching { repo.savePlan(profileB4, plan) }.isFailure)
                assertTrue(runCatching { repo.savePlan(profileA4, plan.copy(courseId = csB4)) }.isFailure)
                assertTrue(runCatching { repo.savePlan(profileA4, plan.copy(date = "2026-02-30")) }.isFailure)
                assertTrue(runCatching { repo.savePlan(profileA4, plan.copy(minute = 1440)) }.isFailure)
                assertTrue(runCatching { repo.deletePlan(profileB4, plan.id) }.isFailure)
                repo.savePlan(profileA4, plan.copy(title = "Revised quiz", completed = true))

                // Replay & correction preserve timetable entries
                val laterRepo = AcademicRepository(db, clock(60))
                laterRepo.savePortalBatch(batchA4, clock(60).millis())
                assertEquals(listOf("e1", "e2"), laterRepo.timetable(profileA4).first().map { it.id })

                val corrected = makeBatch(profileA4, "MSRIT", 4, 93.33, 35.0)
                laterRepo.savePortalBatch(corrected, clock(60).millis())
                assertEquals(93.33, laterRepo.courses(profileA4).first().first { it.course.code == "CS301" }.course.reportedPercent!!, 0.0)
                assertEquals("Mira Example", db.academicDao().findProfile(profileA4)?.name)
                assertEquals(listOf("e1", "e2"), laterRepo.timetable(profileA4).first().map { it.id })

                // Edit & delete
                laterRepo.saveTimetableEntry(profileA4, TimetableEntry("e1", profileA4, csA4, 3, 660, 715, "   "))
                laterRepo.deleteTimetableEntry(profileA4, "e2")
            }

            // Reopen file-backed database offline and verify persistence + isolation
            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                val repo = AcademicRepository(db, clock(120))
                val saved = repo.plans(profileA4).first().single()
                assertEquals("Revised quiz", saved.title)
                assertTrue(saved.completed)
                assertEquals(540, saved.minute)
                repo.deletePlan(profileA4, saved.id)
                assertTrue(repo.plans(profileA4).first().isEmpty())
                val a4Entries = repo.timetable(profileA4).first()
                assertEquals(1, a4Entries.size)
                assertEquals("e1", a4Entries.single().id)
                assertEquals(3, a4Entries.single().dayOfWeek)
                assertEquals(660, a4Entries.single().startMinute)
                assertEquals(715, a4Entries.single().endMinute)
                assertNull(a4Entries.single().room)
                assertEquals("LHC 101", repo.timetable(profileA5).first().single().room)
                assertEquals("LHC 202", repo.timetable(profileB4).first().single().room)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratesVersion3DatabaseToVersion4AndProtectsPortalFromManualMutation() = runBlocking {
        val name = "migration-v3-v4-${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        val accountId = "0123456789abcdef0123456789abcdef"
        val profileId = "portal-$accountId-3"
        val courseId = courseKey(profileId, "24CS31")

        try {
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
                raw.execSQL("CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `semester` INTEGER NOT NULL, `section` TEXT, `demo` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `courses` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `code` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `present` INTEGER, `absent` INTEGER, `conducted` INTEGER, `reportedPercent` REAL, `threshold` REAL NOT NULL, `equalWeight` INTEGER NOT NULL, `finalCie` REAL, `maxCie` REAL, `sourceDate` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_courses_profileId_code` ON `courses` (`profileId`, `code`)")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `assessments` (`courseId` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT NOT NULL, `category` TEXT NOT NULL, `publication` TEXT NOT NULL, `marks` REAL, `maximum` REAL, `average` REAL, PRIMARY KEY(`courseId`, `key`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `attendance_slots` (`courseId` TEXT NOT NULL, `date` TEXT NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `present` INTEGER NOT NULL, PRIMARY KEY(`courseId`, `date`, `startMinute`, `endMinute`), FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `timetable_entries` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `courseId` TEXT NOT NULL, `dayOfWeek` INTEGER NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `room` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_profileId_dayOfWeek_startMinute` ON `timetable_entries` (`profileId`, `dayOfWeek`, `startMinute`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_timetable_entries_courseId` ON `timetable_entries` (`courseId`)")
                raw.execSQL("CREATE TABLE IF NOT EXISTS `planner_items` (`profileId` TEXT NOT NULL, `id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `date` TEXT NOT NULL, `minute` INTEGER, `courseId` TEXT, `completed` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON DELETE CASCADE)")
                raw.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                raw.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'f299284308132fae991ca722890501c9')")

                raw.execSQL("INSERT INTO profiles VALUES ('$profileId', 'Mira Example', 3, NULL, 0)")
                raw.execSQL("INSERT INTO courses VALUES ('$courseId', '$profileId', '24CS31', 'Sample Systems', 'THEORY', 10, 0, 10, 100.0, 85.0, 1, 40.0, 50.0, '2026-06-10', 1000)")
                raw.execSQL("INSERT INTO timetable_entries VALUES ('manual-tt-1', '$profileId', '$courseId', 1, 540, 595, 'DES 101', 1000)")
                raw.execSQL("INSERT INTO planner_items VALUES ('$profileId', 'manual-plan-1', 'DEADLINE', 'Manual Lab Report', '2026-06-15', 600, '$courseId', 0)")
                raw.version = 3
            }

            Room.databaseBuilder(context, AcademicDatabase::class.java, name)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build().withDatabase { db ->
                    val repo = AcademicRepository(db, clock(60))
                    val migratedProfile = repo.profiles.first().single { it.id == profileId }
                    assertNull(migratedProfile.branch)
                    assertNull(migratedProfile.section)
                    val migratedTt = repo.timetable(profileId).first().single()
                    assertEquals(EntrySource.MANUAL, migratedTt.source)
                    assertNull(migratedTt.date)
                    assertNull(migratedTt.batch)
                    val migratedPlan = repo.plans(profileId).first().single()
                    assertEquals(EntrySource.MANUAL, migratedPlan.source)
                    assertNull(migratedPlan.endMinute)
                    assertNull(migratedPlan.location)
                    assertNull(repo.portalSyncStatus(profileId).first())

                    // Save portal schedule alongside migrated manual entries
                    val batch = AcademicBatch(
                        profile = Profile(profileId, "Mira Example", 3, section = "B", demo = false, branch = "CS"),
                        courses = listOf(
                            CourseSnapshot(
                                course = Course(courseId, profileId, "24CS31", "Sample Systems", CourseType.THEORY, 10, 0, 10, 100.0, finalCie = 40.0, maxCie = 50.0),
                            ),
                        ),
                    )
                    repo.resolveAndSavePortalSemester(
                        accountId = accountId,
                        detectedSemester = 0,
                        readAt = clock(60).millis(),
                        incomingCodes = setOf("24CS31"),
                        timetableImport = PortalTimetableImport(
                            status = PortalSectionStatus.AVAILABLE,
                            semester = 3,
                            branch = "CS",
                            section = "B",
                            scopeStart = "2026-06-08",
                            scopeEnd = "2026-06-13",
                            weekRanges = listOf("2026-06-08" to "2026-06-13"),
                            entries = listOf(
                                PortalTimetableSlotImport("24CS31", "2026-06-08", 1, 660, 715, "ESB 204", "BATCH 1"),
                            ),
                        ),
                        eventsImport = PortalEventsImport(
                            status = PortalSectionStatus.AVAILABLE,
                            semester = 3,
                            startDate = "2026-06-01",
                            endDate = "2026-09-30",
                            events = listOf(
                                PortalEventImport("evt-1", PlanKind.HOLIDAY, "Sample Holiday", "2026-06-16"),
                            ),
                        ),
                    ) { batch }

                    val ttEntries = repo.timetable(profileId).first()
                    assertEquals(2, ttEntries.size)
                    val portalTt = ttEntries.single { it.source == EntrySource.PORTAL }
                    assertTrue(runCatching { repo.saveTimetableEntry(profileId, portalTt.copy(room = "Hack")) }.isFailure)
                    assertTrue(runCatching { repo.deleteTimetableEntry(profileId, portalTt.id) }.isFailure)

                    val plans = repo.plans(profileId).first()
                    assertEquals(2, plans.size)
                    val portalPlan = plans.single { it.source == EntrySource.PORTAL }
                    assertTrue(runCatching { repo.savePlan(profileId, portalPlan.copy(title = "Edited")) }.isFailure)
                    assertTrue(runCatching { repo.deletePlan(profileId, portalPlan.id) }.isFailure)
                    val manual = plans.single { it.source == EntrySource.MANUAL }
                    val second = manual.copy(id = "second-manual")
                    repo.savePlan(profileId, second)
                    for (invalid in listOf(portalPlan.id, "missing")) {
                        assertTrue(runCatching { repo.deletePlans(profileId, setOf(manual.id, invalid)) }.isFailure)
                        assertEquals(3, repo.plans(profileId).first().size)
                    }
                    repo.deletePlans(profileId, setOf(manual.id, second.id))
                    assertEquals(portalPlan, repo.plans(profileId).first().single())
                    repo.setPlanCompleted(profileId, portalPlan.id, true)
                    assertTrue(repo.plans(profileId).first().single { it.id == portalPlan.id }.completed)
                }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

private inline fun AcademicDatabase.withDatabase(test: (AcademicDatabase) -> Unit) {
    try {
        test(this)
    } finally {
        close()
    }
}
