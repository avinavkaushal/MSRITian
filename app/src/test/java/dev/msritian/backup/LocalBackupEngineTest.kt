package dev.msritian.backup

import dev.msritian.credits.AccountCreditsState
import dev.msritian.credits.CourseScenarioInput
import dev.msritian.credits.resolveCreditAccountKey
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.entryOverrideId
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalSyncStatus
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.TimetableEntry
import dev.msritian.data.courseKey
import dev.msritian.data.portalPlanItemId
import dev.msritian.data.portalTimetableEntryId
import dev.msritian.ui.portalAccountId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class LocalBackupEngineTest {
    private val syntheticUsnA = "1MS24ZZ001"
    private val syntheticUsnB = "1MS24ZZ002"
    private val accountA = portalAccountIdFromUsn(syntheticUsnA)
    private val accountB = portalAccountIdFromUsn(syntheticUsnB)
    private val today = LocalDate.of(2026, 9, 10)

    private fun portalAccountIdFromUsn(usn: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(usn.toByteArray(StandardCharsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    }

    private fun sampleSemester(semester: Int = 4): SemesterBackupData {
        val profileId = "portal-$accountA-$semester"
        val profile = Profile(profileId, "Synthetic Student", semester, "A", demo = false, branch = "CS")
        val c1Id = courseKey(profileId, "CS401")
        val course = Course(
            id = c1Id,
            profileId = profileId,
            code = "CS401",
            name = "Operating Systems",
            type = CourseType.THEORY,
            present = 18,
            absent = 2,
            conducted = 20,
            reportedPercent = 90.0,
            threshold = 85.0,
            equalWeight = true,
            finalCie = 0.0,
            maxCie = 40.0,
            sourceDate = "2026-09-10",
            savedAt = 123_456L,
        )
        val snapshot = CourseSnapshot(
            course = course,
            assessments = listOf(
                Assessment(c1Id, "cie1", "CIE 1", "CIE", Publication.PUBLISHED, 0.0, 20.0, 14.0),
                Assessment(c1Id, "cie2", "CIE 2", "CIE", Publication.PENDING, null, 20.0, null),
            ),
            slots = listOf(
                AttendanceSlot(c1Id, "2026-09-07", 540, 595, present = true),
                AttendanceSlot(c1Id, "2026-09-07", 540, 595, present = false, occurrence = 1, inferredTime = true),
                AttendanceSlot(c1Id, "2026-09-08", -1, -1, present = false),
            ),
        )
        val timetable = listOf(
            TimetableEntry(
                id = "manual-tt-1",
                profileId = profileId,
                courseId = c1Id,
                dayOfWeek = 1,
                startMinute = 540,
                endMinute = 595,
                room = "AB-101",
                savedAt = 100L,
                source = EntrySource.MANUAL,
            ),
            TimetableEntry(
                id = portalTimetableEntryId(profileId, "CS401", 2, 600, 655, "2026-09-08", "B1"),
                profileId = profileId,
                courseId = c1Id,
                dayOfWeek = 2,
                startMinute = 600,
                endMinute = 655,
                room = "CS-L2",
                savedAt = 200L,
                source = EntrySource.PORTAL,
                date = "2026-09-08",
                batch = "B1",
            ),
        )
        val plans = listOf(
            PlanItem(
                profileId = profileId,
                id = "manual-plan-1",
                kind = PlanKind.REMINDER,
                title = "Revise scheduling",
                date = "2026-09-12",
                minute = 18 * 60,
                courseId = c1Id,
                completed = false,
                source = EntrySource.MANUAL,
            ),
            PlanItem(
                profileId = profileId,
                id = portalPlanItemId("synthetic-$profileId-holiday-2026-09-16"),
                kind = PlanKind.HOLIDAY,
                title = "State Holiday",
                date = "2026-09-16",
                completed = false,
                source = EntrySource.PORTAL,
            ),
        )
        val syncStatus = PortalSyncStatus(
            profileId = profileId,
            timetableStatus = PortalSectionStatus.AVAILABLE,
            timetableSyncedAt = 123_456L,
            eventsStatus = PortalSectionStatus.PARTIAL,
            eventsSyncedAt = 123_456L,
            timetableScopeStart = "2026-09-07",
            timetableScopeEnd = "2026-09-13",
        )
        return SemesterBackupData(
            profile = profile,
            courses = listOf(snapshot),
            timetable = timetable,
            plans = plans,
            syncStatus = syncStatus,
        )
    }

    @Test
    fun passphraseValidationEnforcesPolicy() {
        assertTrue(runCatching {
            LocalBackupEngine.validateNewPassphrase("short".toCharArray(), "short".toCharArray())
        }.exceptionOrNull() is BackupException)
        assertTrue(runCatching {
            LocalBackupEngine.validateNewPassphrase("        ".toCharArray(), "        ".toCharArray())
        }.exceptionOrNull() is BackupException)
        assertTrue(runCatching {
            LocalBackupEngine.validateNewPassphrase("correct-horse-1".toCharArray(), "correct-horse-2".toCharArray())
        }.exceptionOrNull() is BackupException)
        LocalBackupEngine.validateNewPassphrase("correct-horse-99".toCharArray(), "correct-horse-99".toCharArray())
    }

    @Test
    fun encryptedBackupRoundTripPreservesMultiSemesterDataAndExcludesCredentials() {
        val sem3 = sampleSemester(3)
        val sem4 = sampleSemester(4)
        val pass = "synthetic-vault-passphrase-2026".toCharArray()

        val (bytes, exportSummary) = LocalBackupEngine.sealEncryptedBackup(
            accountId = accountA,
            accountUsn = syntheticUsnA,
            activeProfileId = sem4.profile.id,
            semesters = listOf(sem3, sem4),
            passphrase = pass,
            exportedAtMillis = 999_000L,
            today = today,
            iterations = LocalBackupEngine.MIN_KDF_ITERATIONS,
        )
        assertEquals(2, exportSummary.semesterCount)
        assertEquals(2, exportSummary.courseCount)
        assertEquals(4, exportSummary.timetableCount)
        assertEquals(4, exportSummary.planCount)

        // Envelope contains no USN or passphrase in plaintext.
        val envelopeText = bytes.decodeToString()
        assertFalse(envelopeText.contains(syntheticUsnA))
        assertFalse(envelopeText.contains("synthetic-vault-passphrase-2026"))
        assertFalse(envelopeText.contains("Cookie", ignoreCase = true))

        // Inspect compressed JSON payload using header AAD to confirm USN, DOB, and session headers are excluded.
        val env = BackupJsonCodec.parse(envelopeText).asObj()
        val salt = Base64.getDecoder().decode(env.req("salt").asStr())
        val iv = Base64.getDecoder().decode(env.req("iv").asStr())
        val iterations = env.req("iterations").asInt()
        val version = env.req("version").asInt()
        val ciphertext = Base64.getDecoder().decode(env.req("payload").asStr())
        val aad = "${LocalBackupEngine.BACKUP_FORMAT}:v$version:${LocalBackupEngine.KDF_ALGORITHM}:$iterations:${env.req("salt").asStr()}:${LocalBackupEngine.CIPHER_ALGORITHM}:${env.req("iv").asStr()}"
            .toByteArray(StandardCharsets.UTF_8)
        val key = SecretKeyFactory.getInstance(LocalBackupEngine.KDF_ALGORITHM)
            .generateSecret(PBEKeySpec(pass, salt, iterations, 256))
            .encoded
        val cipher = Cipher.getInstance(LocalBackupEngine.CIPHER_ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        val compressed = cipher.doFinal(ciphertext)
        val innerJson = GZIPInputStream(ByteArrayInputStream(compressed)).readBytes().decodeToString()
        assertFalse(innerJson.contains(syntheticUsnA))
        assertFalse(innerJson.contains("dob", ignoreCase = true))
        assertFalse(innerJson.contains("jsessionid", ignoreCase = true))
        assertTrue(innerJson.contains("usnVerifier"))

        val decoded = LocalBackupEngine.unsealAndValidateBackup(
            bytes = bytes,
            accountId = accountA,
            accountUsn = syntheticUsnA,
            passphrase = pass,
            today = today,
        )
        assertEquals(999_000L, decoded.exportedAtMillis)
        assertEquals(4, decoded.activeSemester)
        assertEquals(2, decoded.semesters.size)
        val restored4 = decoded.semesters.first { it.profile.semester == 4 }
        assertEquals(sampleSemester().courses.single().slots, restored4.courses.single().slots)
        assertEquals(0.0, restored4.courses.single().course.finalCie!!, 0.001)
        assertEquals("2026-09-10", restored4.courses.single().course.sourceDate)
        assertEquals(PortalSectionStatus.AVAILABLE, restored4.syncStatus?.timetableStatus)
        assertNull(restored4.courses.single().assessments[1].marks)
    }

    @Test
    fun movedLabAndManualTargetsFollowDestinationKeysAndRejectOrphans() {
        val sem = sampleSemester()
        val lab = sem.timetable.single { it.source == EntrySource.PORTAL }
        val change = SmartTimetableOverride(
            "original", sem.profile.id, SmartOverrideKind.RESCHEDULED, lab.id, lab.courseId,
            "2026-09-08", "2026-09-09", 780, 890, "Lab 2", lab.batch, 100L,
        )
        val scenario = CourseScenarioInput("CS401", credits = 3.5, seeTarget = 42.0, manualGrade = "A")
        val credits = AccountCreditsState(
            accountKey = resolveCreditAccountKey(sem.profile.id),
            semesterInputs = mapOf(sem.profile.id to mapOf("CS401" to scenario)),
        )
        val pass = "synthetic-backup".toCharArray()
        val bytes = LocalBackupEngine.sealEncryptedBackup(
            accountA, syntheticUsnA, sem.profile.id, listOf(sem.copy(changes = listOf(change))),
            pass, 500L, today, LocalBackupEngine.MIN_KDF_ITERATIONS, credits,
        ).first
        val decoded = LocalBackupEngine.unsealAndValidateBackup(bytes, accountB, syntheticUsnA, pass, today)
        val destination = decoded.semesters.single()
        val profile = "portal-$accountB-4"
        val source = destination.timetable.single { it.source == EntrySource.PORTAL }.id
        val moved = destination.changes.single()
        assertEquals(source, moved.sourceEntryId)
        assertEquals(entryOverrideId(profile, source, change.sourceDate), moved.id)
        assertEquals("B1", moved.batch)
        assertEquals(scenario, decoded.credits?.semesterInputs?.get(profile)?.get("CS401"))
        assertTrue(runCatching { encodeChanges(sem.copy(changes = listOf(change.copy(sourceEntryId = "missing")))) }.isFailure)
        assertTrue(runCatching { encodeCredits(credits, listOf(destination)) }.isFailure)
    }

    @Test
    fun rejectsWrongPassphraseTamperedCiphertextTamperedAadAndForeignAccountUsn() {
        val sem4 = sampleSemester(4)
        val pass = "synthetic-vault-passphrase-2026".toCharArray()
        val (bytes, _) = LocalBackupEngine.sealEncryptedBackup(
            accountId = accountA,
            accountUsn = syntheticUsnA,
            activeProfileId = sem4.profile.id,
            semesters = listOf(sem4),
            passphrase = pass,
            exportedAtMillis = 500_000L,
            today = today,
            iterations = LocalBackupEngine.MIN_KDF_ITERATIONS,
        )

        // Wrong passphrase -> BackupException
        assertTrue(
            runCatching {
                LocalBackupEngine.unsealAndValidateBackup(
                    bytes = bytes,
                    accountId = accountA,
                    accountUsn = syntheticUsnA,
                    passphrase = "wrong-passphrase-value".toCharArray(),
                    today = today,
                )
            }.exceptionOrNull() is BackupException,
        )

        // Different account/USN even with matching passphrase -> rejected
        val usnMismatch = runCatching {
            LocalBackupEngine.unsealAndValidateBackup(
                bytes = bytes,
                accountId = accountB,
                accountUsn = syntheticUsnB,
                passphrase = pass,
                today = today,
            )
        }.exceptionOrNull()
        assertTrue(usnMismatch is BackupException)
        assertTrue(usnMismatch!!.message!!.contains("different USN"))

        // Tamper payload ciphertext -> AEAD tag check rejects
        val env = BackupJsonCodec.parse(bytes.decodeToString()).asObj()
        val payloadBytes = Base64.getDecoder().decode(env.req("payload").asStr())
        payloadBytes[0] = (payloadBytes[0].toInt() xor 0xFF).toByte()
        val tamperedPayload = BackupJsonCodec.obj(
            *env.entries.map { (k, v) ->
                k to if (k == "payload") BackupJsonCodec.str(Base64.getEncoder().encodeToString(payloadBytes)) else v
            }.toTypedArray(),
        )
        assertTrue(
            runCatching {
                LocalBackupEngine.unsealAndValidateBackup(
                    bytes = BackupJsonCodec.encode(tamperedPayload).toByteArray(StandardCharsets.UTF_8),
                    accountId = accountA,
                    accountUsn = syntheticUsnA,
                    passphrase = pass,
                    today = today,
                )
            }.exceptionOrNull() is BackupException,
        )

        // Tamper envelope metadata bound into AAD (iterations) -> AEAD check rejects
        val tamperedAad = BackupJsonCodec.obj(
            *env.entries.map { (k, v) ->
                k to if (k == "iterations") BackupJsonCodec.num(LocalBackupEngine.MIN_KDF_ITERATIONS + 1) else v
            }.toTypedArray(),
        )
        assertTrue(
            runCatching {
                LocalBackupEngine.unsealAndValidateBackup(
                    bytes = BackupJsonCodec.encode(tamperedAad).toByteArray(StandardCharsets.UTF_8),
                    accountId = accountA,
                    accountUsn = syntheticUsnA,
                    passphrase = pass,
                    today = today,
                )
            }.exceptionOrNull() is BackupException,
        )

        // Refuses sealing foreign or demo profiles
        val demoSem = sem4.copy(profile = Profile(DEMO_PROFILE, "Demo", 6, demo = true))
        assertTrue(
            runCatching {
                LocalBackupEngine.sealEncryptedBackup(
                    accountId = accountA,
                    accountUsn = syntheticUsnA,
                    activeProfileId = null,
                    semesters = listOf(demoSem),
                    passphrase = pass,
                    exportedAtMillis = 1L,
                    today = today,
                )
            }.exceptionOrNull() is BackupException,
        )
        assertEquals(accountA, portalAccountId(sem4.profile.id))
    }
}
