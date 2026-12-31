package dev.msritian.backup

import android.content.Context
import androidx.room.withTransaction
import dev.msritian.credits.CreditsGpaStore
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import dev.msritian.data.AcademicDao
import dev.msritian.data.AcademicDatabase
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.EntrySource
import dev.msritian.data.PortalSyncStatus
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.TimetableEntry
import dev.msritian.data.findTimetableOverlap
import dev.msritian.data.validateCourse
import dev.msritian.ui.portalAccountId
import dev.msritian.ui.visibleProfilesForAccount
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDate
import java.util.Locale

internal object LocalBackupStorage {
    suspend fun sealAccountBackup(
        context: Context,
        database: AcademicDatabase,
        accountId: String,
        accountUsn: String,
        activeProfileId: String?,
        passphrase: CharArray,
        clock: Clock,
    ): Pair<ByteArray, BackupExportSummary> {
        val dao = database.academicDao()
        val prefs = PortalSyncEnvironment.preferences(context).data.first()
        val semesters = database.withTransaction {
            val allProfiles = dao.findAllProfiles()
            val visible = visibleProfilesForAccount(allProfiles, accountId)
                .filter { !it.demo && portalAccountId(it.id) == accountId }
                .sortedBy { it.semester }
            visible.map { profile ->
                val codes = dao.findCourseCodes(profile.id)
                val courses = codes.mapNotNull { code ->
                    dao.findCourse("${profile.id}:$code")
                }
                val timetable = dao.findTimetableForProfile(profile.id)
                val plans = dao.findPlansForProfile(profile.id)
                val syncStatus = dao.findPortalSyncStatus(profile.id)
                SemesterBackupData(
                    profile = profile,
                    courses = courses,
                    timetable = timetable,
                    plans = plans,
                    syncStatus = syncStatus,
                    changes = SmartTimetableStore.loadOverrides(prefs, profile.id),
                )
            }
        }
        val today = LocalDate.now(clock)
        return LocalBackupEngine.sealEncryptedBackup(
            accountId = accountId,
            accountUsn = accountUsn,
            activeProfileId = activeProfileId,
            semesters = semesters,
            credits = semesters.firstOrNull()?.let { readCredits(context, it.profile.id) },
            passphrase = passphrase,
            exportedAtMillis = clock.millis(),
            today = today,
        )
    }

    private suspend fun readCredits(context: Context, profileId: String) = try {
        CreditsGpaStore.backupState(context, profileId)
    } catch (_: java.io.IOException) {
        throw BackupException("GPA records unavailable. Retry after reloading GPA records.")
    }

    suspend fun restoreAccountBackupNonDestructive(
        context: Context,
        database: AcademicDatabase,
        accountId: String,
        accountUsn: String,
        passphrase: CharArray,
        clock: Clock,
        input: InputStream,
    ): BackupRestoreSummary {
        val rawBytes = readBoundedBytes(input, LocalBackupEngine.MAX_BACKUP_FILE_BYTES)
        val today = LocalDate.now(clock)
        val decoded = LocalBackupEngine.unsealAndValidateBackup(
            bytes = rawBytes,
            accountId = accountId,
            accountUsn = accountUsn,
            passphrase = passphrase,
            today = today,
        )

        val dao = database.academicDao()
        if (decoded.credits != null) readCredits(context, decoded.semesters.first().profile.id)
        val changes = mutableListOf<SmartTimetableOverride>()
        val summary = database.withTransaction {
            var coursesAdded = 0
            var coursesUpdated = 0
            var coursesPreserved = 0
            var timetableAdded = 0
            var plansAdded = 0

            for (sem in decoded.semesters) {
                val incomingProfile = sem.profile
                val profileId = incomingProfile.id
                val existingProfile = dao.findProfile(profileId)
                val mergedProfile = mergeProfileNonDestructive(existingProfile, incomingProfile)
                if (existingProfile != mergedProfile) {
                    dao.upsertProfile(mergedProfile)
                }

                for (incomingCourse in sem.courses) {
                    val outcome = mergeCourseNonDestructive(dao, profileId, incomingCourse, today)
                    when (outcome) {
                        CourseMergeOutcome.ADDED -> coursesAdded++
                        CourseMergeOutcome.UPDATED -> coursesUpdated++
                        CourseMergeOutcome.PRESERVED -> coursesPreserved++
                    }
                }

                val existingTimetable = dao.findTimetableForProfile(profileId).toMutableList()
                val sources = mutableMapOf<String, String>()
                val toInsertTimetable = mutableListOf<TimetableEntry>()

                for (entry in sem.timetable) {
                    val candidateId = resolveSafeTimetableId(dao, profileId, entry.id)
                    val candidate = if (candidateId == entry.id) entry else entry.copy(id = candidateId)
                    val equivalent = existingTimetable.firstOrNull {
                        it.source == candidate.source && it.courseId == candidate.courseId &&
                            it.dayOfWeek == candidate.dayOfWeek && it.date == candidate.date &&
                            it.startMinute == candidate.startMinute && it.endMinute == candidate.endMinute &&
                            it.batch == candidate.batch
                    }
                    if (equivalent != null) {
                        sources[entry.id] = equivalent.id
                        continue
                    }
                    if (existingTimetable.any { it.id == candidate.id }) continue
                    if (candidate.source == EntrySource.MANUAL &&
                        findTimetableOverlap(candidate, existingTimetable) != null) continue
                    sources[entry.id] = candidate.id
                    existingTimetable += candidate
                    toInsertTimetable += candidate
                }
                for (change in sem.changes) {
                    val source = change.sourceEntryId
                    if (source == null) changes += change
                    else sources[source]?.let { changes += change.withSource(it) }
                }
                if (toInsertTimetable.isNotEmpty()) {
                    dao.upsertTimetableEntries(toInsertTimetable)
                    timetableAdded += toInsertTimetable.size
                }

                val existingPlans = dao.findPlansForProfile(profileId).associateBy { it.id }
                val missingPlans = sem.plans.filter { !existingPlans.containsKey(it.id) }
                if (missingPlans.isNotEmpty()) {
                    dao.upsertPlans(missingPlans)
                    plansAdded += missingPlans.size
                }

                sem.syncStatus?.let { incomingStatus ->
                    val existingStatus = dao.findPortalSyncStatus(profileId)
                    val mergedStatus = mergeSyncStatusNonDestructive(existingStatus, incomingStatus)
                    if (existingStatus != mergedStatus) {
                        dao.upsertPortalSyncStatus(mergedStatus)
                    }
                }
            }

            val selectedProfileId = decoded.activeSemester?.let { activeSem ->
                decoded.semesters.firstOrNull { it.profile.semester == activeSem }?.profile?.id
            } ?: decoded.semesters.maxByOrNull { it.profile.semester }?.profile?.id

            BackupRestoreSummary(
                semestersRestored = decoded.semesters.size,
                coursesAdded = coursesAdded,
                coursesUpdated = coursesUpdated,
                coursesPreserved = coursesPreserved,
                timetableAdded = timetableAdded,
                plansAdded = plansAdded,
                selectedProfileId = selectedProfileId,
            )
        }
        // Each store commits atomically. Replaying the same validated file fills missing rows.
        try {
            SmartTimetableStore.mergeBackup(context, changes)
            decoded.credits?.let { CreditsGpaStore.mergeBackup(context, decoded.semesters.first().profile.id, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw BackupException("Semester records saved. Restore the same file again to finish timetable and GPA changes.")
        }
        return summary
    }

    private enum class CourseMergeOutcome { ADDED, UPDATED, PRESERVED }

    private fun mergeProfileNonDestructive(existing: Profile?, incoming: Profile): Profile {
        if (existing == null) return incoming
        val mergedName = if (existing.name.equals("MSRIT", ignoreCase = true) &&
            !incoming.name.equals("MSRIT", ignoreCase = true)
        ) {
            incoming.name
        } else {
            existing.name
        }
        return existing.copy(
            name = mergedName,
            branch = existing.branch ?: incoming.branch,
            section = existing.section ?: incoming.section,
        )
    }

    private suspend fun mergeCourseNonDestructive(
        dao: AcademicDao,
        profileId: String,
        incoming: CourseSnapshot,
        today: LocalDate,
    ): CourseMergeOutcome {
        val existing = dao.findCourse(incoming.course.id)
        if (existing == null) {
            dao.upsertCourse(incoming.course)
            if (incoming.assessments.isNotEmpty()) dao.upsertAssessments(incoming.assessments)
            if (incoming.slots.isNotEmpty()) dao.upsertSlots(incoming.slots)
            return CourseMergeOutcome.ADDED
        }

        val preferBackup = incoming.course.savedAt > existing.course.savedAt
        val existingAssessmentsByKey = existing.assessments.associateBy { it.key }
        val mergedAssessments = LinkedHashMap<String, Assessment>(existing.assessments.size + incoming.assessments.size)
        for (a in existing.assessments) mergedAssessments[a.key] = a
        val changedAssessments = mutableListOf<Assessment>()

        for (inc in incoming.assessments) {
            val old = existingAssessmentsByKey[inc.key]
            if (old == null) {
                mergedAssessments[inc.key] = inc
                changedAssessments += inc
            } else if (preferBackup && old != inc) {
                // Never overwrite an already published mark with an unpublished/null entry.
                val keepOldPublished = old.publication == Publication.PUBLISHED &&
                    inc.publication != Publication.PUBLISHED
                if (!keepOldPublished) {
                    mergedAssessments[inc.key] = inc
                    changedAssessments += inc
                }
            }
        }

        val existingSlotsByKey = existing.slots.associateBy { it.identity() }
        val mergedSlots = LinkedHashMap<dev.msritian.data.SlotIdentity, AttendanceSlot>(existing.slots.size + incoming.slots.size)
        for (s in existing.slots) mergedSlots[s.identity()] = s
        val changedSlots = mutableListOf<AttendanceSlot>()

        for (inc in incoming.slots) {
            val key = inc.identity()
            val old = existingSlotsByKey[key]
            if (old == null) {
                mergedSlots[key] = inc
                changedSlots += inc
            } else if (preferBackup && old != inc) {
                mergedSlots[key] = inc
                changedSlots += inc
            }
        }

        val mergedCourse = if (preferBackup) {
            val mergedMaxCie = when {
                incoming.course.finalCie != null -> incoming.course.maxCie
                existing.course.finalCie != null -> existing.course.maxCie ?: incoming.course.maxCie
                else -> incoming.course.maxCie ?: existing.course.maxCie
            }
            incoming.course.copy(
                finalCie = incoming.course.finalCie ?: existing.course.finalCie,
                maxCie = mergedMaxCie,
                sourceDate = incoming.course.sourceDate ?: existing.course.sourceDate,
            )
        } else {
            existing.course
        }

        val mergedSnapshot = CourseSnapshot(
            course = mergedCourse,
            assessments = mergedAssessments.values.toList(),
            slots = mergedSlots.values.toList(),
        )
        // Re-validate merged snapshot; if counts conflict with backup, fall back to preserving existing.
        val valid = runCatching {
            validateCourse(profileId, mergedSnapshot, today, allowFutureSlots = true)
        }.isSuccess
        if (!valid) {
            return CourseMergeOutcome.PRESERVED
        }

        val courseChanged = mergedCourse != existing.course
        if (!courseChanged && changedAssessments.isEmpty() && changedSlots.isEmpty()) {
            return CourseMergeOutcome.PRESERVED
        }

        if (courseChanged) dao.upsertCourse(mergedCourse)
        if (changedAssessments.isNotEmpty()) dao.upsertAssessments(changedAssessments)
        if (changedSlots.isNotEmpty()) dao.upsertSlots(changedSlots)
        return CourseMergeOutcome.UPDATED
    }

    private suspend fun resolveSafeTimetableId(
        dao: AcademicDao,
        targetProfileId: String,
        candidateId: String,
    ): String {
        val existing = dao.findTimetableEntry(candidateId)
        if (existing == null || existing.profileId == targetProfileId) {
            return candidateId
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$targetProfileId|$candidateId".toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
        return "bk-tt-$digest"
    }

    private fun mergeSyncStatusNonDestructive(
        existing: PortalSyncStatus?,
        incoming: PortalSyncStatus,
    ): PortalSyncStatus {
        if (existing == null) return incoming
        val useIncomingTt = (incoming.timetableSyncedAt ?: -1L) > (existing.timetableSyncedAt ?: -1L)
        val useIncomingEv = (incoming.eventsSyncedAt ?: -1L) > (existing.eventsSyncedAt ?: -1L)
        return existing.copy(
            timetableStatus = if (useIncomingTt) incoming.timetableStatus else existing.timetableStatus,
            timetableSyncedAt = if (useIncomingTt) incoming.timetableSyncedAt else existing.timetableSyncedAt,
            timetableScopeStart = if (useIncomingTt) incoming.timetableScopeStart else existing.timetableScopeStart,
            timetableScopeEnd = if (useIncomingTt) incoming.timetableScopeEnd else existing.timetableScopeEnd,
            eventsStatus = if (useIncomingEv) incoming.eventsStatus else existing.eventsStatus,
            eventsSyncedAt = if (useIncomingEv) incoming.eventsSyncedAt else existing.eventsSyncedAt,
            eventsStartDate = if (useIncomingEv) incoming.eventsStartDate else existing.eventsStartDate,
            eventsEndDate = if (useIncomingEv) incoming.eventsEndDate else existing.eventsEndDate,
        )
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw BackupException("Selected file exceeds the maximum backup size.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
