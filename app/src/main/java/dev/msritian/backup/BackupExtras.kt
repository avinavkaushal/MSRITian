package dev.msritian.backup

import dev.msritian.credits.AccountCreditsState
import dev.msritian.credits.CreditsGpaJsonCodec
import dev.msritian.credits.resolveCreditAccountKey
import dev.msritian.data.MAX_TIMETABLE_ROOM_LENGTH
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.TimetableEntry
import dev.msritian.data.appliesToDate
import dev.msritian.data.decodeSmartOverrides
import dev.msritian.data.encodeSmartOverrides
import dev.msritian.data.entryOverrideId
import java.time.LocalDate

// Use semester numbers and course codes on disk. Local profile keys depend on Android Keystore.
private fun AccountCreditsState.rekey(key: String, ids: Map<String, String>): AccountCreditsState {
    fun id(value: String) = requireNotNull(ids[value]) { "Unknown GPA semester." }
    return copy(
        accountKey = key,
        semesterInputs = semesterInputs.mapKeys { id(it.key) },
        publishedCourses = publishedCourses.mapKeys { id(it.key) },
        publishedSemesters = publishedSemesters.mapKeys { id(it.key) }
            .mapValues { (profile, meta) -> meta.copy(profileId = profile) },
        semesterSummaries = semesterSummaries.mapKeys { id(it.key) }
            .mapValues { (profile, summary) -> summary.copy(profileId = profile) },
    )
}

internal fun encodeCredits(state: AccountCreditsState?, semesters: List<SemesterBackupData>): String {
    if (state == null) return ""
    require(state.accountKey == resolveCreditAccountKey(semesters.first().profile.id))
    val ids = semesters.associate { it.profile.id to it.profile.semester.toString() }
    val portable = state.rekey("student", ids)
    val raw = CreditsGpaJsonCodec.encode(mapOf("student" to portable))
    decodeCredits(raw, semesters)
    return raw
}

internal fun decodeCredits(raw: String, semesters: List<SemesterBackupData>): AccountCreditsState? {
    if (raw.isEmpty()) return null
    require(raw.length <= 1_000_000)
    BackupJsonCodec.parse(raw) // Enforce depth and collection limits before the local codec.
    val decoded = CreditsGpaJsonCodec.decode(raw)
    // The local codec tolerates damaged rows. A backup must round-trip without dropping any.
    require(decoded.keys == setOf("student") && CreditsGpaJsonCodec.encode(decoded) == raw)
    val state = decoded.getValue("student")
    require(state.priorSemesters.distinctBy { it.id }.size == state.priorSemesters.size)
    for ((semester, inputs) in state.semesterInputs) {
        val courses = semesters.single { it.profile.semester.toString() == semester }.courses
        require(inputs.keys.all { code -> courses.any { it.course.code == code } })
        require(inputs.values.all { (it.manualGrade?.length ?: 0) <= 16 })
    }
    require(state.semesterSummaries.all { (id, s) -> s.semester.toString() == id })
    require(state.publishedSemesters.all { (id, s) -> s.semester == null || s.semester.toString() == id })
    val ids = semesters.associate { it.profile.semester.toString() to it.profile.id }
    return state.rekey(resolveCreditAccountKey(semesters.first().profile.id), ids)
}

internal fun encodeChanges(sem: SemesterBackupData): String {
    val codes = sem.courses.associate { it.course.id to it.course.code }
    val raw = encodeSmartOverrides(sem.changes.map {
        require(it.profileId == sem.profile.id)
        it.copy(profileId = sem.profile.semester.toString(), courseId = codes.getValue(it.courseId))
    })
    decodeChanges(raw, sem, sem.timetable.associate { it.id to it.id })
    return raw
}

internal fun SmartTimetableOverride.withSource(source: String) =
    copy(sourceEntryId = source, id = entryOverrideId(profileId, source, sourceDate))

internal fun decodeChanges(raw: String, sem: SemesterBackupData, sourceIds: Map<String, String>): List<SmartTimetableOverride> {
    require(raw.length <= 1_000_000)
    val rows = decodeSmartOverrides(raw)
    require(encodeSmartOverrides(rows) == raw)
    val entries = sem.timetable.associateBy(TimetableEntry::id)
    val courses = sem.courses.associate { it.course.code to it.course.id }
    val seen = mutableSetOf<String>()
    return rows.map { row ->
        require(row.profileId == sem.profile.semester.toString() && row.id.length <= 160 && row.updatedAt >= 0)
        require(row.room.orEmpty().length <= MAX_TIMETABLE_ROOM_LENGTH && row.room.orEmpty().none { it.isISOControl() })
        val change = row.copy(profileId = sem.profile.id, courseId = courses.getValue(row.courseId))
        if (row.kind == SmartOverrideKind.CANCELLED || row.kind == SmartOverrideKind.INCLUDE_ON_HOLIDAY) {
            require(row.sourceDate == row.targetDate && row.startMinute == null && row.endMinute == null)
        }
        val mapped = row.sourceEntryId?.let {
            val entry = entries.getValue(sourceIds.getValue(it))
            require(entry.courseId == change.courseId && entry.appliesToDate(LocalDate.parse(row.sourceDate)))
            require(entry.batch == row.batch)
            change.withSource(entry.id)
        } ?: change.also { require(row.batch == null) }
        require(seen.add(mapped.id))
        mapped
    }
}
