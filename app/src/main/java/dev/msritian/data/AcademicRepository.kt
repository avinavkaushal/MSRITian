package dev.msritian.data

import androidx.room.withTransaction
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

const val BROWSER_DEMO = "firefox-demo"
const val DEMO_PROFILE = "demo"

class UnresolvedSemesterException(
    message: String = "Could not confirm which semester this dashboard belongs to.",
) : IllegalStateException(message)

class SemesterConflictException(
    message: String = "Conflicting semester or section details detected across portal pages.",
) : IllegalStateException(message)

// Bound the IN clause even for semesters accumulated by older partial imports.
private const val COURSE_SNAPSHOT_BATCH_SIZE = 900
private val ACCOUNT_ID_REGEX = Regex("^[a-f0-9]{32}$")
private val SCOPED_PORTAL_PROFILE_REGEX = Regex("^portal-([a-f0-9]{32})-([1-9]|1[0-2])$")
private val SLOT_DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")

data class AcademicBatch(val profile: Profile, val courses: List<CourseSnapshot> = emptyList())

data class PortalTimetableSlotImport(
    val courseCode: String,
    val date: String,
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
    val room: String? = null,
    val batch: String? = null,
)

data class PortalTimetableImport(
    val status: PortalSectionStatus = PortalSectionStatus.UNAVAILABLE,
    val semester: Int? = null,
    val branch: String? = null,
    val section: String? = null,
    val scopeStart: String? = null,
    val scopeEnd: String? = null,
    val weekRanges: List<Pair<String, String>> = emptyList(),
    val entries: List<PortalTimetableSlotImport> = emptyList(),
    val conflictMessage: String? = null,
)

data class PortalEventImport(
    val sourceKey: String,
    val kind: PlanKind,
    val title: String,
    val date: String,
    val minute: Int? = null,
    val endMinute: Int? = null,
    val location: String? = null,
)

data class PortalEventsImport(
    val status: PortalSectionStatus = PortalSectionStatus.UNAVAILABLE,
    val semester: Int? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val events: List<PortalEventImport> = emptyList(),
    val conflictMessage: String? = null,
)

fun courseKey(profileId: String, code: String) = "$profileId:${code.trim().uppercase(Locale.ROOT)}"

class AcademicRepository(
    internal val database: AcademicDatabase,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val importCommitHook: PortalImportCommitHook? = null,
) {
    data class PortalImportCommitEvent(
        val profileId: String,
        val semester: Int,
        val isFirstImport: Boolean,
        val hadAnyPortalProfilesBefore: Boolean,
        val beforeProfile: Profile?,
        val beforeCourses: List<CourseSnapshot>,
        val committedBatch: AcademicBatch,
        val committedCourses: List<CourseSnapshot>,
        val readAt: Long,
        val committedAt: Long,
        val clock: Clock,
        val database: AcademicDatabase,
        val databasePath: String?,
        val databaseName: String?,
    )

    fun interface PortalImportCommitHook {
        suspend fun onPortalImportCommitted(event: PortalImportCommitEvent)
    }

    private val defaultImportCommitHook = dev.msritian.history.AcademicChangeImportBridge()

    private val dao = database.academicDao()
    val profiles = dao.observeProfiles()
    fun courses(profileId: String) = dao.observeCourses(profileId)
    fun timetable(profileId: String) = dao.observeTimetable(profileId)
    fun plans(profileId: String) = dao.observePlans(profileId)
    fun portalSyncStatus(profileId: String) = dao.observePortalSyncStatus(profileId)

    suspend fun savePlan(profileId: String, item: PlanItem) = database.withTransaction {
        require(item.profileId == profileId && dao.findProfile(profileId)?.demo == false)
        require(item.source == EntrySource.MANUAL) { "Portal calendar events cannot be edited manually." }
        val existing = dao.findPlan(profileId, item.id)
        require(existing == null || existing.source == EntrySource.MANUAL) {
            "Portal calendar events cannot be edited manually."
        }
        val normalizedLocation = normalizePlanLocation(item.location)
        validatePlanFields(item.title, item.date, item.minute, item.endMinute, normalizedLocation)
        require(item.courseId == null || dao.findCourse(item.courseId)?.course?.profileId == profileId)
        dao.savePlan(item.copy(title = item.title.trim(), location = normalizedLocation))
    }

    suspend fun setPlanCompleted(profileId: String, id: String, completed: Boolean) = database.withTransaction {
        require(dao.findProfile(profileId)?.demo == false)
        val existing = requireNotNull(dao.findPlan(profileId, id)) { "Planner item not found." }
        if (existing.completed != completed) {
            dao.savePlan(existing.copy(completed = completed))
        }
    }

    suspend fun deletePlans(profileId: String, ids: Set<String>) = database.withTransaction {
        deleteManualPlans(profileId, ids, dao.findPlansForProfile(profileId)) { batch ->
            batch.chunked(900).forEach { dao.deletePlansByIds(profileId, it) }
        }
    }

    suspend fun deletePlan(profileId: String, id: String) = database.withTransaction {
        val existing = dao.findPlan(profileId, id)
        require(existing != null && existing.source == EntrySource.MANUAL) {
            "Portal calendar events cannot be deleted manually."
        }
        require(dao.deletePlan(profileId, id) == 1)
    }

    suspend fun saveTimetableEntry(profileId: String, entry: TimetableEntry): TimetableEntry =
        database.withTransaction {
            val profile = requireNotNull(dao.findProfile(profileId)) { "Sync a semester before adding classes." }
            require(!profile.demo) { "Demo profiles cannot save a timetable." }
            require(entry.source == EntrySource.MANUAL && entry.date == null) {
                "Portal timetable entries cannot be edited manually."
            }
            require(entry.profileId == profileId && entry.id.isNotBlank()) { "Invalid timetable entry." }
            val existingById = dao.findTimetableEntry(entry.id)
            require(existingById == null || (existingById.profileId == profileId && existingById.source == EntrySource.MANUAL)) {
                "Portal timetable entries cannot be edited manually."
            }
            val course = requireNotNull(dao.findCourse(entry.courseId)?.course) {
                "Select a synced course from this semester."
            }
            require(course.profileId == profileId) { "Select a course from the active semester." }
            val normalizedRoom = normalizeTimetableRoom(entry.room)
            val normalizedBatch = normalizeTimetableBatch(entry.batch)
            validateTimetableFields(
                dayOfWeek = entry.dayOfWeek,
                startMinute = entry.startMinute,
                endMinute = entry.endMinute,
                normalizedRoom = normalizedRoom,
                source = EntrySource.MANUAL,
                normalizedDate = null,
                normalizedBatch = normalizedBatch,
            )
            val normalized = entry.copy(room = normalizedRoom, batch = normalizedBatch, savedAt = clock.millis())
            val existing = dao.findTimetableForProfile(profileId)
            val overlap = findTimetableOverlap(normalized, existing)
            if (overlap != null) {
                val conflictCourse = dao.findCourse(overlap.courseId)?.course?.code ?: "another class"
                throw IllegalArgumentException(
                    "Overlaps with $conflictCourse (${formatTimeMinute(overlap.startMinute)}–${formatTimeMinute(overlap.endMinute)}) on ${dayOfWeekShortName(overlap.dayOfWeek)}.",
                )
            }
            dao.upsertTimetableEntry(normalized)
            normalized
        }

    suspend fun deleteTimetableEntry(profileId: String, entryId: String) {
        database.withTransaction {
            val existing = dao.findTimetableEntry(entryId)
            require(existing != null && existing.profileId == profileId && existing.source == EntrySource.MANUAL) {
                "Manual timetable entry not found."
            }
            val removed = dao.deleteTimetableEntry(entryId, profileId)
            require(removed > 0) { "Timetable entry not found." }
        }
    }

    suspend fun saveCourse(profileId: String, course: Course, creating: Boolean) {
        database.withTransaction {
            val profile = requireNotNull(dao.findProfile(profileId)) { "Select an existing profile." }
            require(profile.editable) { "Select a personal profile to edit courses." }
            require(!creating || dao.findCourse(course.id) == null) {
                "A course with this code already exists. Open it to edit."
            }
            applyBatch(AcademicBatch(profile, listOf(CourseSnapshot(course))))
        }
    }

    suspend fun saveAssessment(courseId: String, assessment: Assessment) {
        database.withTransaction {
            val course = requireNotNull(dao.findCourse(courseId)) { "Select an existing course." }.course
            val profile = requireNotNull(dao.findProfile(course.profileId))
            require(profile.editable) { "Select a personal profile to edit assessments." }
            applyBatch(AcademicBatch(profile, listOf(CourseSnapshot(course, listOf(assessment)))))
        }
    }

    suspend fun removePortal(id: String) {
        require(id.startsWith("portal-"))
        dao.removeProfile(id)
    }

    suspend fun savePortalBatch(
        batch: AcademicBatch,
        readAt: Long,
        requireCompleteRoster: Boolean = true,
        allowFutureSlots: Boolean = false,
    ) {
        val commitEvent = database.withTransaction {
            savePortalLocked(
                batch = batch,
                readAt = readAt,
                requireCompleteRoster = requireCompleteRoster,
                allowFutureSlots = allowFutureSlots,
            )
        }
        notifyPortalImportCommitted(commitEvent)
    }

    // Use the same scoped roster comparison for cache lookup and the final import.
    private suspend fun matchingPortalProfiles(accountId: String, normalizedIncoming: Set<String>): List<Profile> {
        val sameAccountProfiles = dao.findAllProfiles().filter { profile ->
            !profile.demo &&
                profile.isPortal &&
                SCOPED_PORTAL_PROFILE_REGEX.matchEntire(profile.id)?.groupValues?.get(1) == accountId
        }
        return sameAccountProfiles.filter { profile ->
            val savedCodes = dao.findCourseCodes(profile.id)
                .map { it.trim().uppercase(Locale.ROOT) }
                .toSet()
            savedCodes.isNotEmpty() && savedCodes == normalizedIncoming
        }
    }

    internal suspend fun cacheRosterMatches(accountId: String, codes: List<String>): List<Profile> {
        val normalized = codes.map { it.trim().uppercase(Locale.ROOT) }.toSet()
        if (!accountId.matches(ACCOUNT_ID_REGEX) || codes.size !in 1..24 ||
            normalized.size != codes.size || "" in normalized
        ) return emptyList()
        return database.withTransaction { matchingPortalProfiles(accountId, normalized) }
    }

    /**
     * Atomically resolves the target semester for a verified, complete integrated portal import
     * and persists all validated records (including future-dated slots when [allowFutureSlots]
     * is true) inside one transaction.
     *
     * When [detectedSemester] is not in `1..12`, reuses an existing same-account semester ONLY if
     * exactly one saved profile for [accountId] has an identical saved course-code roster;
     * otherwise throws [UnresolvedSemesterException] without modifying Room.
     */
    suspend fun resolveAndSavePortalSemester(
        accountId: String,
        detectedSemester: Int,
        readAt: Long,
        incomingCodes: Set<String>,
        allowFutureSlots: Boolean = true,
        timetableImport: PortalTimetableImport? = null,
        eventsImport: PortalEventsImport? = null,
        semesterConflictMessage: String? = null,
        buildBatch: (semester: Int) -> AcademicBatch,
    ): AcademicBatch {
        val (effective, commitEvent) = database.withTransaction {
            if (semesterConflictMessage != null) {
                throw SemesterConflictException(semesterConflictMessage)
            }
            timetableImport?.conflictMessage?.let { throw SemesterConflictException(it) }
            eventsImport?.conflictMessage?.let { throw SemesterConflictException(it) }

            require(accountId.matches(ACCOUNT_ID_REGEX)) { "Invalid portal account." }
            val normalizedIncoming = incomingCodes
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .toSet()
            require(normalizedIncoming.size in 1..24) { "Invalid course roster." }

            val dashExplicit = detectedSemester.takeIf { it in 1..12 }
            val ttExplicit = timetableImport?.semester?.takeIf { it in 1..12 }
            val evExplicit = eventsImport?.semester?.takeIf { it in 1..12 }
            val explicitSemesters = listOfNotNull(dashExplicit, ttExplicit, evExplicit).distinct()
            if (explicitSemesters.size > 1) {
                throw SemesterConflictException(
                    "Conflicting semester labels detected across portal pages (${explicitSemesters.joinToString()}).",
                )
            }

            val exactRosterMatches = matchingPortalProfiles(accountId, normalizedIncoming)

            val semester = explicitSemesters.singleOrNull()?.also { resolved ->
                if (dashExplicit == null && ttExplicit == null && evExplicit != null &&
                    exactRosterMatches.any { it.semester != resolved }
                ) {
                    throw SemesterConflictException(
                        "Calendar of Events reports Semester $resolved, which conflicts with the saved roster for this account.",
                    )
                }
            } ?: run {
                if (exactRosterMatches.size != 1) {
                    throw UnresolvedSemesterException()
                }
                exactRosterMatches.single().semester
            }

            val batch = buildBatch(semester)
            require(batch.profile.id == "portal-$accountId-$semester") {
                "Portal profile mismatch."
            }
            require(batch.courses.map { it.course.code.trim().uppercase(Locale.ROOT) }.toSet() == normalizedIncoming) {
                "Portal roster mismatch."
            }

            val ttBranch = normalizeProfileBranch(timetableImport?.branch)
            val ttSection = normalizeProfileSection(timetableImport?.section)
            val incomingBranch = normalizeProfileBranch(batch.profile.branch)
            val incomingSection = normalizeProfileSection(batch.profile.section)
            if (incomingBranch != null && ttBranch != null && !incomingBranch.equals(ttBranch, ignoreCase = true)) {
                throw SemesterConflictException(
                    "Branch $ttBranch on timetable conflicts with $incomingBranch on dashboard.",
                )
            }
            if (incomingSection != null && ttSection != null && !incomingSection.equals(ttSection, ignoreCase = true)) {
                throw SemesterConflictException(
                    "Section $ttSection on timetable conflicts with $incomingSection on dashboard.",
                )
            }
            val mergedBranch = ttBranch ?: incomingBranch
            val mergedSection = ttSection ?: incomingSection

            val previous = dao.findProfile(batch.profile.id)
            if (previous?.branch != null && mergedBranch != null && !previous.branch.equals(mergedBranch, ignoreCase = true)) {
                throw SemesterConflictException(
                    "Branch $mergedBranch conflicts with saved branch ${previous.branch} for Semester $semester.",
                )
            }
            if (previous?.section != null && mergedSection != null && !previous.section.equals(mergedSection, ignoreCase = true)) {
                throw SemesterConflictException(
                    "Section $mergedSection conflicts with saved section ${previous.section} for Semester $semester.",
                )
            }

            val effectiveBranch = mergedBranch ?: previous?.branch
            val effectiveSection = mergedSection ?: previous?.section
            validateProfileMetadata(effectiveBranch, effectiveSection)
            val effectiveName = if (batch.profile.name == "MSRIT" && previous != null) {
                previous.name
            } else {
                batch.profile.name
            }
            val effective = batch.copy(
                profile = batch.profile.copy(
                    name = effectiveName,
                    branch = effectiveBranch,
                    section = effectiveSection,
                ),
            )
            validateBatch(effective, allowFutureSlots)
            val commitEvent = savePortalLocked(
                batch = effective,
                readAt = readAt,
                requireCompleteRoster = true,
                allowFutureSlots = allowFutureSlots,
            )
            if (timetableImport != null || eventsImport != null) {
                savePortalScheduleLocked(
                    batch = effective,
                    readAt = readAt,
                    timetableImport = timetableImport,
                    eventsImport = eventsImport,
                )
            }
            commitEvent.committedBatch to commitEvent
        }
        notifyPortalImportCommitted(commitEvent)
        return effective
    }

    private suspend fun savePortalScheduleLocked(
        batch: AcademicBatch,
        readAt: Long,
        timetableImport: PortalTimetableImport?,
        eventsImport: PortalEventsImport?,
    ) {
        val profileId = batch.profile.id
        var status = dao.findPortalSyncStatus(profileId) ?: PortalSyncStatus(profileId = profileId)

        if (timetableImport != null) {
            status = when (timetableImport.status) {
                PortalSectionStatus.UNAVAILABLE -> {
                    status.copy(timetableStatus = PortalSectionStatus.UNAVAILABLE)
                }
                PortalSectionStatus.AVAILABLE, PortalSectionStatus.PARTIAL -> {
                    val weekRanges = resolveWeekRanges(timetableImport)
                    val coursesByCode = batch.courses.associate {
                        it.course.code.trim().uppercase(Locale.ROOT) to it.course.id
                    }
                    val existingEntries = dao.findTimetableForProfile(profileId)
                    val existingById = existingEntries.associateBy { it.id }

                    val incomingById = LinkedHashMap<String, TimetableEntry>()
                    for (slot in timetableImport.entries) {
                        val courseId = coursesByCode[slot.courseCode.trim().uppercase(Locale.ROOT)] ?: continue
                        val slotDate = requireNotNull(parseSlotDateOrNull(slot.date)) {
                            "Invalid timetable date ${slot.date}"
                        }
                        if (weekRanges.isNotEmpty() && weekRanges.none { (s, e) -> !slotDate.isBefore(s) && !slotDate.isAfter(e) }) {
                            continue
                        }
                        val normRoom = normalizeTimetableRoom(slot.room)
                        val normBatch = normalizeTimetableBatch(slot.batch)
                        validateTimetableFields(
                            dayOfWeek = slot.dayOfWeek,
                            startMinute = slot.startMinute,
                            endMinute = slot.endMinute,
                            normalizedRoom = normRoom,
                            source = EntrySource.PORTAL,
                            normalizedDate = slot.date,
                            normalizedBatch = normBatch,
                        )
                        val id = portalTimetableEntryId(
                            profileId = profileId,
                            courseCode = slot.courseCode,
                            dayOfWeek = slot.dayOfWeek,
                            startMinute = slot.startMinute,
                            endMinute = slot.endMinute,
                            date = slot.date,
                            batch = normBatch,
                        )
                        val candidate = TimetableEntry(
                            id = id,
                            profileId = profileId,
                            courseId = courseId,
                            dayOfWeek = slot.dayOfWeek,
                            startMinute = slot.startMinute,
                            endMinute = slot.endMinute,
                            room = normRoom,
                            savedAt = readAt,
                            source = EntrySource.PORTAL,
                            date = slot.date,
                            batch = normBatch,
                        )
                        val duplicate = incomingById[id]
                        if (duplicate != null) {
                            if (duplicate.room != null && candidate.room != null && duplicate.room != candidate.room) {
                                throw SemesterConflictException(
                                    "Conflicting room entries for ${slot.courseCode} on ${slot.date}.",
                                )
                            }
                            if (duplicate.room == null && candidate.room != null) {
                                incomingById[id] = candidate
                            }
                        } else {
                            incomingById[id] = candidate
                        }
                    }

                    val stalePortalIds = if (weekRanges.isEmpty() || timetableImport.status == PortalSectionStatus.PARTIAL) {
                        emptyList()
                    } else {
                        existingEntries
                            .filter { existing ->
                                existing.source == EntrySource.PORTAL &&
                                    existing.id !in incomingById &&
                                    existing.date?.let(::parseSlotDateOrNull)?.let { d ->
                                        weekRanges.any { (s, e) -> !d.isBefore(s) && !d.isAfter(e) }
                                    } == true
                            }
                            .map { it.id }
                    }
                    if (stalePortalIds.isNotEmpty()) {
                        dao.deleteTimetableEntriesByIds(profileId, stalePortalIds)
                    }
                    val toUpsert = incomingById.values.filter { entry ->
                        existingById[entry.id]?.copy(savedAt = 0) != entry.copy(savedAt = 0)
                    }
                    if (toUpsert.isNotEmpty()) {
                        dao.upsertTimetableEntries(toUpsert)
                    }

                    val survivingPortalDates = existingEntries
                        .asSequence()
                        .filter { it.source == EntrySource.PORTAL && it.id !in stalePortalIds && it.id !in incomingById }
                        .mapNotNull { it.date?.let(::parseSlotDateOrNull) }
                        .toList()
                    val coveredDates = survivingPortalDates +
                        incomingById.values.mapNotNull { it.date?.let(::parseSlotDateOrNull) } +
                        weekRanges.flatMap { listOf(it.first, it.second) }
                    val hasWeekCoverage = timetableImport.status == PortalSectionStatus.AVAILABLE ||
                        weekRanges.isNotEmpty() ||
                        incomingById.isNotEmpty()
                    val mergedStart = coveredDates.minOrNull()?.toString() ?: timetableImport.scopeStart ?: status.timetableScopeStart
                    val mergedEnd = coveredDates.maxOrNull()?.toString() ?: timetableImport.scopeEnd ?: status.timetableScopeEnd
                    status.copy(
                        timetableStatus = timetableImport.status,
                        timetableSyncedAt = if (hasWeekCoverage) readAt else status.timetableSyncedAt,
                        timetableScopeStart = mergedStart,
                        timetableScopeEnd = mergedEnd,
                    )
                }
            }
        }

        if (eventsImport != null) {
            status = when (eventsImport.status) {
                PortalSectionStatus.UNAVAILABLE -> {
                    status.copy(eventsStatus = PortalSectionStatus.UNAVAILABLE)
                }
                PortalSectionStatus.PARTIAL -> {
                    if (eventsImport.events.isEmpty()) {
                        status.copy(eventsStatus = PortalSectionStatus.PARTIAL)
                    } else {
                        val existingPlans = dao.findPlansForProfile(profileId)
                        val incomingPlans = buildValidatedPortalPlans(profileId, eventsImport.events, existingPlans)
                        val existingById = existingPlans.associateBy { it.id }
                        val toUpsert = incomingPlans.values.filter { existingById[it.id] != it }
                        if (toUpsert.isNotEmpty()) {
                            dao.upsertPlans(toUpsert)
                        }
                        status.copy(
                            eventsStatus = PortalSectionStatus.PARTIAL,
                            eventsSyncedAt = readAt,
                            eventsStartDate = eventsImport.startDate ?: status.eventsStartDate,
                            eventsEndDate = eventsImport.endDate ?: status.eventsEndDate,
                        )
                    }
                }
                PortalSectionStatus.AVAILABLE -> {
                    val existingPlans = dao.findPlansForProfile(profileId)
                    val incomingPlans = buildValidatedPortalPlans(profileId, eventsImport.events, existingPlans)
                    val staleIds = existingPlans
                        .filter { it.source == EntrySource.PORTAL && it.id !in incomingPlans }
                        .map { it.id }
                    if (staleIds.isNotEmpty()) {
                        dao.deletePlansByIds(profileId, staleIds)
                    }
                    val existingById = existingPlans.associateBy { it.id }
                    val toUpsert = incomingPlans.values.filter { existingById[it.id] != it }
                    if (toUpsert.isNotEmpty()) {
                        dao.upsertPlans(toUpsert)
                    }
                    status.copy(
                        eventsStatus = PortalSectionStatus.AVAILABLE,
                        eventsSyncedAt = readAt,
                        eventsStartDate = eventsImport.startDate,
                        eventsEndDate = eventsImport.endDate,
                    )
                }
            }
        }

        dao.upsertPortalSyncStatus(status)
    }

    private fun buildValidatedPortalPlans(
        profileId: String,
        events: List<PortalEventImport>,
        existingPlans: List<PlanItem>,
    ): LinkedHashMap<String, PlanItem> {
        val existingCompleted = existingPlans
            .filter { it.source == EntrySource.PORTAL }
            .associate { it.id to it.completed }
        val incomingPlans = LinkedHashMap<String, PlanItem>()
        for (ev in events) {
            val normalizedLocation = normalizePlanLocation(ev.location)
            validatePlanFields(
                title = ev.title,
                date = ev.date,
                minute = ev.minute,
                endMinute = ev.endMinute,
                normalizedLocation = normalizedLocation,
            )
            val planId = portalPlanItemId("$profileId|${ev.sourceKey}")
            incomingPlans[planId] = PlanItem(
                profileId = profileId,
                id = planId,
                kind = ev.kind,
                title = ev.title.trim(),
                date = ev.date,
                minute = ev.minute,
                courseId = null,
                completed = existingCompleted[planId] ?: false,
                source = EntrySource.PORTAL,
                endMinute = ev.endMinute,
                location = normalizedLocation,
            )
        }
        return incomingPlans
    }

    private fun resolveWeekRanges(timetableImport: PortalTimetableImport): List<Pair<LocalDate, LocalDate>> {
        if (timetableImport.weekRanges.isNotEmpty()) {
            return timetableImport.weekRanges.map { (startStr, endStr) ->
                val start = requireNotNull(parseSlotDateOrNull(startStr)) { "Invalid week start $startStr" }
                val end = requireNotNull(parseSlotDateOrNull(endStr)) { "Invalid week end $endStr" }
                require(!end.isBefore(start)) { "Invalid week range $startStr..$endStr" }
                start to end
            }
        }
        val scopeStart = timetableImport.scopeStart?.let(::parseSlotDateOrNull)
        val scopeEnd = timetableImport.scopeEnd?.let(::parseSlotDateOrNull)
        if (scopeStart != null && scopeEnd != null && !scopeEnd.isBefore(scopeStart)) {
            return listOf(scopeStart to scopeEnd)
        }
        return timetableImport.entries
            .mapNotNull { slot -> parseSlotDateOrNull(slot.date)?.let(::weekStartFor) }
            .distinct()
            .map { start -> start to start.plusDays(6) }
    }

    suspend fun savePortal(batch: AcademicBatch, readAt: Long) {
        val commitEvent = database.withTransaction {
            savePortalLocked(batch, readAt, allowFutureSlots = false)
        }
        notifyPortalImportCommitted(commitEvent)
    }

    private suspend fun savePortalLocked(
        batch: AcademicBatch,
        readAt: Long,
        allowFutureSlots: Boolean,
        requireCompleteRoster: Boolean = false,
    ): PortalImportCommitEvent {
        require(batch.profile.isPortal && !batch.profile.demo)
        if (allowFutureSlots) {
            require(SCOPED_PORTAL_PROFILE_REGEX.matches(batch.profile.id)) {
                "Future attendance slots require a verified portal account profile."
            }
        }
        val existingCodes = dao.findCourseCodes(batch.profile.id)
        if (requireCompleteRoster) {
            val incomingCodes = batch.courses.map { it.course.code }.toSet()
            val missingCodes = existingCodes.filterNot { it in incomingCodes }.sorted()
            require(missingCodes.isEmpty()) {
                "Previously saved course(s) missing from semester read (${missingCodes.joinToString()}). No courses changed."
            }
        }
        require(readAt in (clock.millis() - 900_000)..(clock.millis() + 10_000)) { "Preview expired. Read again before saving." }
        require(batch.courses.size in 1..24)
        val trackedCourseIds = (existingCodes.map { courseKey(batch.profile.id, it) } +
            batch.courses.map { it.course.id }).distinct()
        val beforeById = readCourseSnapshots(trackedCourseIds)
        val scoped = allowFutureSlots && requireCompleteRoster
        val reconciled = batch.copy(courses = batch.courses.map { row ->
            val before = beforeById[row.course.id]
            if (before == null) row else {
                val result = reconcilePortalCourse(before, row, scoped)
                if (before.course.copy(savedAt = 0) != result.course ||
                    before.slots.toSet() != result.slots.toSet() ||
                    before.assessments.toSet() != result.assessments.toSet()
                ) require(readAt >= before.course.savedAt) { "A newer course is already saved." }
                result
            }
        })
        // A later dashboard may omit its name, branch, or section label. Preserve previously
        // verified values only for this exact account and semester.
        val previous = dao.findProfile(batch.profile.id)
        val effective = if (previous == null) {
            reconciled
        } else {
            reconciled.copy(
                profile = batch.profile.copy(
                    name = if (batch.profile.name == "MSRIT") previous.name else batch.profile.name,
                    branch = batch.profile.branch ?: previous.branch,
                    section = batch.profile.section ?: previous.section,
                ),
            )
        }
        validateBatch(effective, allowFutureSlots)
        val beforeCourses = trackedCourseIds.mapNotNull(beforeById::get)
        val hadAnyPortalProfilesBefore = dao.findAllProfiles().any { !it.demo && it.isPortal }
        if (previous != effective.profile) dao.upsertProfile(effective.profile)
        val changedCourseIds = buildSet {
            for (snapshot in effective.courses) {
                val id = snapshot.course.id
                if (upsertCourseLocked(snapshot, beforeById[id], replaceAttendance = true)) add(id)
            }
        }
        val changedCourses = readCourseSnapshots(changedCourseIds.toList())
        val committedCourses = trackedCourseIds.mapNotNull { id ->
            if (id in changedCourseIds) changedCourses[id] else beforeById[id]
        }
        val dbPath = runCatching { database.openHelper.writableDatabase.path }.getOrNull()
        val dbName = runCatching { database.openHelper.databaseName }.getOrNull()
        return PortalImportCommitEvent(
            profileId = effective.profile.id,
            semester = effective.profile.semester,
            isFirstImport = beforeCourses.isEmpty(),
            hadAnyPortalProfilesBefore = hadAnyPortalProfilesBefore,
            beforeProfile = previous,
            beforeCourses = beforeCourses,
            committedBatch = effective,
            committedCourses = committedCourses,
            readAt = readAt,
            committedAt = clock.millis(),
            clock = clock,
            database = database,
            databasePath = dbPath,
            databaseName = dbName,
        )
    }

    private suspend fun notifyPortalImportCommitted(event: PortalImportCommitEvent) {
        val hook = importCommitHook ?: defaultImportCommitHook
        try {
            hook.onPortalImportCommitted(event)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Post-commit history/notification hooks must never abort a committed portal save.
        }
    }

    suspend fun applyBatch(batch: AcademicBatch) {
        validateBatch(batch, allowFutureSlots = false)
        database.withTransaction {
            upsertBatchLocked(batch)
        }
    }

    private fun validateBatch(batch: AcademicBatch, allowFutureSlots: Boolean) {
        val profile = batch.profile
        require(profile.name.isNotBlank() && profile.name.length <= 60) { "Enter a name up to 60 characters." }
        require(profile.semester in 1..12) { "Enter a semester from 1 to 12." }
        validateProfileMetadata(profile.branch, profile.section)
        require(profile.demo == (profile.id in setOf(DEMO_PROFILE, BROWSER_DEMO)))
        require(batch.courses.distinctBy { it.course.id }.size == batch.courses.size) {
            "The same course appears more than once."
        }
        batch.courses.forEach { validateCourse(profile.id, it, LocalDate.now(clock), allowFutureSlots) }
    }

    private suspend fun readCourseSnapshots(ids: List<String>): Map<String, CourseSnapshot> =
        ids.chunked(COURSE_SNAPSHOT_BATCH_SIZE)
            .flatMap { dao.findCourseSnapshots(it) }
            .associateBy { it.course.id }

    private suspend fun upsertBatchLocked(batch: AcademicBatch) {
        val profile = batch.profile
        if (dao.findProfile(profile.id) != profile) dao.upsertProfile(profile)
        for (snapshot in batch.courses) {
            upsertCourseLocked(snapshot, dao.findCourse(snapshot.course.id))
        }
    }

    private suspend fun upsertCourseLocked(snapshot: CourseSnapshot, previous: CourseSnapshot?, replaceAttendance: Boolean = false): Boolean {
        val course = snapshot.course
        val newMarks = snapshot.assessments.filter { item ->
            previous?.assessments?.firstOrNull { it.key == item.key } != item
        }
        val old = previous?.slots.orEmpty().associateByTo(hashMapOf()) { it.identity() }
        val newSlots = snapshot.slots.filter { old.remove(it.identity()) != it }
        val removeOld = replaceAttendance && old.isNotEmpty()
        if (previous?.course?.copy(savedAt = 0) == course.copy(savedAt = 0) &&
            newMarks.isEmpty() && newSlots.isEmpty() && !removeOld
        ) {
            return false
        }
        dao.upsertCourse(course.copy(savedAt = clock.millis()))
        if (newMarks.isNotEmpty()) dao.upsertAssessments(newMarks)
        if (removeOld) {
            dao.clearAttendance(course.id)
            if (snapshot.slots.isNotEmpty()) dao.upsertSlots(snapshot.slots)
        } else if (newSlots.isNotEmpty()) dao.upsertSlots(newSlots)
        return true
    }
}

// Only verified account/semester imports may retain a component from a previous read.
internal fun reconcilePortalCourse(before: CourseSnapshot, row: CourseSnapshot, scoped: Boolean): CourseSnapshot {
    val old = before.course
    val fresh = row.course
    require(old.id == fresh.id && old.name == fresh.name) { "A previous record is missing. No courses changed." }
    val keys = row.slots.mapTo(hashSetOf()) { it.identity() }
    val missing = before.slots.any { it.identity() !in keys }
    // Never erase history on a transient zero or a summary that contradicts the new rows.
    val canReplace = scoped && fresh.countsVerified && row.slots.isNotEmpty() &&
        fresh.reportedPercent?.let { percent ->
            val calculated = 100.0 * row.slots.count { it.present } / row.slots.size
            kotlin.math.abs(percent - calculated) < COUNT_PERCENT_TOLERANCE ||
                percent == kotlin.math.floor(calculated) || percent == kotlin.math.round(calculated)
        } == true
    val keepAttendance = fresh.attendanceIssue != null || (missing && !canReplace)
    val keepMarks = fresh.marksStale || (old.finalCie != null && fresh.finalCie == null) ||
        before.assessments.any { prev -> row.assessments.none {
            it.key == prev.key && (prev.marks == null || it.marks != null)
        } }
    require(scoped || (!keepAttendance && !keepMarks)) { "A previous record is missing. No courses changed." }
    var course = fresh
    if (keepAttendance) course = course.copy(
        present = old.present, absent = old.absent, conducted = old.conducted,
        attendanceIssue = fresh.attendanceIssue ?: "ATT_INCOMPLETE", countsVerified = false,
    )
    if (keepMarks) course = course.copy(finalCie = old.finalCie, maxCie = old.maxCie, marksStale = true)
    return CourseSnapshot(course, if (keepMarks) before.assessments else row.assessments,
        if (keepAttendance) before.slots else row.slots)
}

// Rank equal intervals by status so row order cannot create phantom changes.
internal fun numberAttendance(slots: List<AttendanceSlot>): List<AttendanceSlot> {
    val seen = HashMap<SlotIdentity, Int>()
    val numbered = slots.toMutableList()
    for (present in listOf(true, false)) {
        slots.forEachIndexed { index, slot ->
            if (slot.present == present) {
                val key = slot.identity()
                val occurrence = seen[key] ?: 0
                seen[key] = occurrence + 1
                if (occurrence > 0) numbered[index] = slot.copy(occurrence = occurrence)
            }
        }
    }
    return numbered
}

internal val attendanceIssues = setOf(
    "ATT_COLUMNS", "ATT_INDEX", "ATT_DATE", "ATT_STATUS", "ATT_TIME", "ATT_TIME_ORDER",
    "ATT_DUPLICATE", "ATT_COUNTS", "ATT_EMPTY", "ATT_INCOMPLETE",
)

internal fun validateCourse(
    profileId: String,
    snapshot: CourseSnapshot,
    today: LocalDate,
    allowFutureSlots: Boolean = false,
) {
    val course = snapshot.course
    require(course.profileId == profileId && course.id == courseKey(profileId, course.code))
    require(course.code.matches(Regex("[A-Z0-9][A-Z0-9./_-]{0,23}"))) {
        "Use up to 24 letters, digits, periods, slashes, dashes or underscores in the course code."
    }
    require(course.name.isNotBlank() && course.name.length <= 100) { "Enter a course name up to 100 characters." }
    val counts = listOfNotNull(course.present, course.absent, course.conducted)
    require(counts.all { it in 0..10_000 }) { "Class counts must be between 0 and 10,000." }
    course.conducted?.let { total ->
        val recorded = (course.present ?: 0) + (course.absent ?: 0)
        require(recorded <= total && (course.present == null || course.absent == null || recorded == total)) {
            "Check the class counts. Present plus absent must match conducted when all three are entered."
        }
    }
    require(course.reportedPercent == null || course.reportedPercent in 0.0..100.0) {
        "Reported attendance must be between 0 and 100 percent."
    }
    require(course.threshold > 0 && course.threshold <= 100) { "The attendance requirement must be above 0 and at most 100 percent." }
    validateScore(course.finalCie, course.maxCie)

    require(snapshot.assessments.distinctBy { it.key }.size == snapshot.assessments.size) {
        "The same assessment appears more than once."
    }
    snapshot.assessments.forEach {
        require(it.courseId == course.id && it.key.isNotBlank())
        require(it.label.isNotBlank() && it.label.length <= 60) { "Enter an assessment label up to 60 characters." }
        require(it.category.isNotBlank() && it.category.length <= 40) { "Enter a category up to 40 characters." }
        require((it.publication == Publication.PUBLISHED) == (it.marks != null)) {
            "Enter marks for published assessments and leave marks blank for other states."
        }
        validateScore(it.marks, it.maximum)
        validateScore(it.average, it.maximum)
    }

    require(course.attendanceIssue == null || course.attendanceIssue in attendanceIssues)
    if (course.countsVerified) {
        require(course.attendanceIssue == null && course.conducted == snapshot.slots.size &&
            course.present == snapshot.slots.count { it.present } && course.absent == snapshot.slots.count { !it.present })
    }
    require(snapshot.slots.distinctBy { it.identity() }.size == snapshot.slots.size) {
        "The same class slot appears more than once."
    }
    snapshot.slots.forEach {
        require(it.courseId == course.id)
        require(it.occurrence in 0..399)
        require((it.startMinute == -1 && it.endMinute == -1 && !it.inferredTime) ||
            (it.startMinute in 0..1439 && it.endMinute in (it.startMinute + 1)..1440))
        require(SLOT_DATE_REGEX.matches(it.date)) { "Invalid class date." }
        val slotDate = LocalDate.parse(it.date)
        require(slotDate.year in 1900..2100) { "Class date out of range." }
        if (!allowFutureSlots) {
            require(slotDate <= today) { "Class dates cannot be in the future." }
        }
    }
}

private fun validateScore(score: Double?, maximum: Double?) {
    require(maximum == null || maximum.isFinite() && maximum > 0) { "Maximum marks must be greater than zero." }
    require(score == null || score.isFinite() && score >= 0 && (maximum == null || score <= maximum)) {
        "Marks must be zero or greater and within the entered maximum."
    }
}

internal suspend fun deleteManualPlans(
    profileId: String,
    ids: Set<String>,
    plans: List<PlanItem>,
    delete: suspend (List<String>) -> Unit,
) {
    val batch = ids.toList()
    require(batch.isNotEmpty())
    val byId = plans.associateBy { it.id }
    batch.forEach { id ->
        val item = byId[id]
        require(item != null && item.profileId == profileId && item.source == EntrySource.MANUAL) {
            "Only your own manual to-dos can be deleted."
        }
    }
    delete(batch)
}
