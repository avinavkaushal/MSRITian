package dev.msritian.history

import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.Publication
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.parseSlotDateOrNull
import java.math.BigDecimal
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

internal data class DetectedImportDiff(
    val syncRecord: AcademicSyncRecord,
    val events: List<AcademicChangeEvent>,
    val nextCourseRevisions: Map<String, Int>,
)

private const val DOUBLE_EPSILON = 1e-6

internal fun detectAcademicChanges(
    profileId: String,
    accountId: String,
    semester: Int,
    isFirstImport: Boolean,
    beforeCourses: List<CourseSnapshot>,
    afterCourses: List<CourseSnapshot>,
    existingCourseRevisions: Map<String, Int>,
    syncId: String,
    committedAtMillis: Long,
    readAtMillis: Long,
    localDate: LocalDate,
): DetectedImportDiff {
    val sortedAfter = afterCourses.sortedBy { it.course.code.trim().uppercase(Locale.ROOT) }
    val sourceDate = deriveSyncSourceDate(sortedAfter)
    val nextRevisions = LinkedHashMap(existingCourseRevisions)

    if (isFirstImport) {
        for (snapshot in sortedAfter) {
            nextRevisions.putIfAbsent(snapshot.course.id, 1)
        }
        val record = AcademicSyncRecord(
            syncId = syncId,
            accountId = accountId,
            profileId = profileId,
            semester = semester,
            committedAtMillis = committedAtMillis,
            readAtMillis = readAtMillis,
            sourceDate = sourceDate,
            status = AcademicSyncStatus.INITIAL_IMPORT,
            courseCount = sortedAfter.size,
            totalChangeCount = 0,
            marksChangeCount = 0,
            attendanceChangeCount = 0,
        )
        return DetectedImportDiff(
            syncRecord = record,
            events = emptyList(),
            nextCourseRevisions = nextRevisions,
        )
    }

    val beforeByCode = beforeCourses.associateBy { normalizeCode(it.course.code) }
    val detectedEvents = mutableListOf<AcademicChangeEvent>()

    for (after in sortedAfter) {
        val code = normalizeCode(after.course.code)
        val before = beforeByCode[code]
        val courseId = after.course.id
        val priorRevision = existingCourseRevisions[courseId] ?: 1
        val courseEvents = mutableListOf<AcademicChangeEvent>()

        fun addEvent(
            category: AcademicChangeCategory,
            kind: AcademicChangeKind,
            entityKey: String,
            title: String,
            previousValue: String?,
            newValue: String,
            detailNote: String?,
            transitionKey: String,
        ) {
            val eventId = computeEventId(profileId, transitionKey, priorRevision)
            courseEvents += AcademicChangeEvent(
                eventId = eventId,
                syncId = syncId,
                accountId = accountId,
                profileId = profileId,
                semester = semester,
                courseId = courseId,
                courseCode = code,
                courseName = after.course.name,
                category = category,
                kind = kind,
                entityKey = entityKey,
                title = title,
                previousValue = previousValue,
                newValue = newValue,
                detailNote = detailNote,
                transitionKey = transitionKey,
                revision = priorRevision,
                detectedAtMillis = committedAtMillis,
                deliveryStatus = ChangeDeliveryStatus.SKIPPED_OPT_OUT,
                acknowledged = false,
            )
        }

        if (before == null) {
            val hasPublishedAssessments = after.assessments.any { it.publication == Publication.PUBLISHED }
            val hasFinalCie = after.course.finalCie != null
            val hasAttendance = hasRecordedAttendance(after.course)
            addEvent(
                category = AcademicChangeCategory.COURSE,
                kind = AcademicChangeKind.COURSE_ADDED,
                entityKey = "course:$code",
                title = "Course added",
                previousValue = null,
                newValue = after.course.name,
                detailNote = null,
                transitionKey = "COURSE_ADD|$code",
            )
            if (hasPublishedAssessments) {
                for (assessment in after.assessments.filter { it.publication == Publication.PUBLISHED }) {
                    val afterSig = assessmentSignature(assessment)
                    addEvent(
                        category = AcademicChangeCategory.MARKS,
                        kind = AcademicChangeKind.MARK_PUBLISHED,
                        entityKey = "assessment:$code:${assessment.key}",
                        title = assessment.label,
                        previousValue = "Not recorded",
                        newValue = formatMarkScore(assessment.marks, assessment.maximum),
                        detailNote = formatCourseAverageNote(assessment.average),
                        transitionKey = "MARK|$code|${assessment.key}|NONE->$afterSig",
                    )
                }
            }
            if (hasFinalCie) {
                addEvent(
                    category = AcademicChangeCategory.MARKS,
                    kind = AcademicChangeKind.FINAL_CIE_PUBLISHED,
                    entityKey = "final_cie:$code",
                    title = "Final CIE",
                    previousValue = "Pending",
                    newValue = formatMarkScore(after.course.finalCie, after.course.maxCie),
                    detailNote = null,
                    transitionKey = "FINAL_CIE|$code|NONE->${finalCieSignature(after.course)}",
                )
            }
            if (hasAttendance) {
                val afterSummary = formatAttendanceSummary(after.course)
                if (afterSummary != null) {
                    addEvent(
                        category = AcademicChangeCategory.ATTENDANCE,
                        kind = AcademicChangeKind.ATTENDANCE_SUMMARY_UPDATED,
                        entityKey = "attendance_summary:$code",
                        title = "Attendance",
                        previousValue = "Not recorded",
                        newValue = afterSummary,
                        detailNote = null,
                        transitionKey = "ATT_SUM|$code|NONE->${attendanceSummarySignature(after.course)}",
                    )
                }
            }
        } else {
            val beforeAssessments = before.assessments.associateBy { it.key }
            for (afterItem in after.assessments) {
                val beforeItem = beforeAssessments[afterItem.key]
                detectAssessmentChange(
                    code = code,
                    before = beforeItem,
                    after = afterItem,
                )?.let { change ->
                    addEvent(
                        category = AcademicChangeCategory.MARKS,
                        kind = change.kind,
                        entityKey = "assessment:$code:${afterItem.key}",
                        title = afterItem.label,
                        previousValue = change.previousValue,
                        newValue = change.newValue,
                        detailNote = formatCourseAverageNote(afterItem.average),
                        transitionKey = change.transitionKey,
                    )
                }
            }

            detectFinalCieChange(
                code = code,
                before = before.course,
                after = after.course,
            )?.let { change ->
                addEvent(
                    category = AcademicChangeCategory.MARKS,
                    kind = change.kind,
                    entityKey = "final_cie:$code",
                    title = "Final CIE",
                    previousValue = change.previousValue,
                    newValue = change.newValue,
                    detailNote = null,
                    transitionKey = change.transitionKey,
                )
            }

            val slotChanges = detectSlotChanges(
                code = code,
                beforeSlots = before.slots,
                afterSlots = after.slots,
                afterCourse = after.course,
                localDate = localDate,
            )
            for (slotChange in slotChanges) {
                addEvent(
                    category = AcademicChangeCategory.ATTENDANCE,
                    kind = slotChange.kind,
                    entityKey = slotChange.entityKey,
                    title = slotChange.title,
                    previousValue = slotChange.previousValue,
                    newValue = slotChange.newValue,
                    detailNote = slotChange.detailNote,
                    transitionKey = slotChange.transitionKey,
                )
            }

            if (slotChanges.isEmpty()) {
                detectAttendanceSummaryChange(
                    code = code,
                    before = before.course,
                    after = after.course,
                )?.let { summaryChange ->
                    addEvent(
                        category = AcademicChangeCategory.ATTENDANCE,
                        kind = AcademicChangeKind.ATTENDANCE_SUMMARY_UPDATED,
                        entityKey = "attendance_summary:$code",
                        title = "Attendance",
                        previousValue = summaryChange.previousValue,
                        newValue = summaryChange.newValue,
                        detailNote = null,
                        transitionKey = summaryChange.transitionKey,
                    )
                }
            }
        }

        if (courseEvents.isNotEmpty()) {
            nextRevisions[courseId] = priorRevision + 1
            detectedEvents += courseEvents
        } else {
            nextRevisions.putIfAbsent(courseId, priorRevision)
        }
    }

    val marksCount = detectedEvents.count { it.category == AcademicChangeCategory.MARKS }
    val attendanceCount = detectedEvents.count { it.category == AcademicChangeCategory.ATTENDANCE }
    val status = if (detectedEvents.isEmpty()) {
        AcademicSyncStatus.UP_TO_DATE
    } else {
        AcademicSyncStatus.UPDATED
    }

    val syncRecord = AcademicSyncRecord(
        syncId = syncId,
        accountId = accountId,
        profileId = profileId,
        semester = semester,
        committedAtMillis = committedAtMillis,
        readAtMillis = readAtMillis,
        sourceDate = sourceDate,
        status = status,
        courseCount = sortedAfter.size,
        totalChangeCount = detectedEvents.size,
        marksChangeCount = marksCount,
        attendanceChangeCount = attendanceCount,
    )

    return DetectedImportDiff(
        syncRecord = syncRecord,
        events = detectedEvents,
        nextCourseRevisions = nextRevisions,
    )
}

private data class FieldChangeSpec(
    val kind: AcademicChangeKind,
    val entityKey: String = "",
    val title: String = "",
    val previousValue: String?,
    val newValue: String,
    val detailNote: String? = null,
    val transitionKey: String,
)

private fun detectAssessmentChange(
    code: String,
    before: Assessment?,
    after: Assessment,
): FieldChangeSpec? {
    if (after.publication != Publication.PUBLISHED) return null
    val afterSig = assessmentSignature(after)
    if (before == null) {
        return FieldChangeSpec(
            kind = AcademicChangeKind.MARK_PUBLISHED,
            previousValue = "Not recorded",
            newValue = formatMarkScore(after.marks, after.maximum),
            transitionKey = "MARK|$code|${after.key}|NONE->$afterSig",
        )
    }
    if (before.publication != Publication.PUBLISHED) {
        val prevLabel = before.maximum?.let { "${before.publication.label} / ${formatHistoryNumber(it)}" }
            ?: before.publication.label
        return FieldChangeSpec(
            kind = AcademicChangeKind.MARK_PUBLISHED,
            previousValue = prevLabel,
            newValue = formatMarkScore(after.marks, after.maximum),
            transitionKey = "MARK|$code|${after.key}|${assessmentSignature(before)}->$afterSig",
        )
    }
    if (!doubleEquals(before.marks, after.marks) || !doubleEquals(before.maximum, after.maximum)) {
        return FieldChangeSpec(
            kind = AcademicChangeKind.MARK_CORRECTED,
            previousValue = formatMarkScore(before.marks, before.maximum),
            newValue = formatMarkScore(after.marks, after.maximum),
            transitionKey = "MARK|$code|${after.key}|${assessmentSignature(before)}->$afterSig",
        )
    }
    return null
}

private fun detectFinalCieChange(
    code: String,
    before: Course,
    after: Course,
): FieldChangeSpec? {
    val beforeFinal = before.finalCie
    val afterFinal = after.finalCie ?: return null
    val beforeSig = finalCieSignature(before)
    val afterSig = finalCieSignature(after)
    if (beforeFinal == null) {
        val prevText = before.maxCie?.let { "Pending / ${formatHistoryNumber(it)}" } ?: "Pending"
        return FieldChangeSpec(
            kind = AcademicChangeKind.FINAL_CIE_PUBLISHED,
            previousValue = prevText,
            newValue = formatMarkScore(afterFinal, after.maxCie),
            transitionKey = "FINAL_CIE|$code|$beforeSig->$afterSig",
        )
    }
    if (!doubleEquals(beforeFinal, afterFinal) || !doubleEquals(before.maxCie, after.maxCie)) {
        return FieldChangeSpec(
            kind = AcademicChangeKind.FINAL_CIE_CORRECTED,
            previousValue = formatMarkScore(beforeFinal, before.maxCie),
            newValue = formatMarkScore(afterFinal, after.maxCie),
            transitionKey = "FINAL_CIE|$code|$beforeSig->$afterSig",
        )
    }
    return null
}

private fun detectSlotChanges(
    code: String,
    beforeSlots: List<AttendanceSlot>,
    afterSlots: List<AttendanceSlot>,
    afterCourse: Course,
    localDate: LocalDate,
): List<FieldChangeSpec> {
    // Occurrence is local to a snapshot. Match unchanged statuses first so
    // adding a Present alongside an Absent produces one addition, no correction.
    val remaining = beforeSlots.groupingBy {
        it.identity().copy(occurrence = 0) to it.present
    }.eachCount().toMutableMap()
    fun consume(slot: AttendanceSlot, present: Boolean): Boolean {
        val key = slot.identity().copy(occurrence = 0) to present
        val count = remaining[key] ?: return false
        if (count == 1) remaining.remove(key) else remaining[key] = count - 1
        return true
    }
    val sortedAfterSlots = afterSlots.sortedWith(
        compareBy<AttendanceSlot> { it.date }
            .thenBy { it.startMinute }
            .thenBy { it.endMinute },
    )
    val results = mutableListOf<FieldChangeSpec>()
    for (slot in sortedAfterSlots.filterNot { consume(it, it.present) }) {
        val suffix = if (slot.occurrence == 0) "" else "#${slot.occurrence}"
        val correction = consume(slot, !slot.present)
        val timeRange = if (slot.startMinute < 0) "Time unavailable" else "${formatTimeMinute(slot.startMinute)}–${formatTimeMinute(slot.endMinute)}"
        val slotTitle = "${slot.date} · $timeRange"
        val isAdvance = parseSlotDateOrNull(slot.date)?.isAfter(localDate) == true
        val detailNote = buildSlotDetailNote(afterCourse, isAdvance)
        if (!correction) {
            results += FieldChangeSpec(
                kind = AcademicChangeKind.ATTENDANCE_SLOT_ADDED,
                entityKey = "slot:$code:${slot.date}:${slot.startMinute}-${slot.endMinute}$suffix",
                title = slotTitle,
                previousValue = null,
                newValue = attendanceStatusText(slot.present),
                detailNote = detailNote,
                transitionKey = "SLOT_ADD|$code|${slot.date}|${slot.startMinute}-${slot.endMinute}$suffix|${slot.present}",
            )
        } else {
            results += FieldChangeSpec(
                kind = AcademicChangeKind.ATTENDANCE_SLOT_CORRECTED,
                entityKey = "slot:$code:${slot.date}:${slot.startMinute}-${slot.endMinute}$suffix",
                title = slotTitle,
                previousValue = attendanceStatusText(!slot.present),
                newValue = attendanceStatusText(slot.present),
                detailNote = detailNote,
                transitionKey = "SLOT_FIX|$code|${slot.date}|${slot.startMinute}-${slot.endMinute}$suffix|${!slot.present}->${slot.present}",
            )
        }
    }
    return results
}

private fun detectAttendanceSummaryChange(
    code: String,
    before: Course,
    after: Course,
): FieldChangeSpec? {
    val percentChanged = !doubleEquals(before.reportedPercent, after.reportedPercent)
    val countsChanged = before.present != after.present ||
        before.absent != after.absent ||
        before.conducted != after.conducted
    if (!percentChanged && !countsChanged) return null
    val afterSummary = formatAttendanceSummary(after) ?: return null
    val beforeSummary = formatAttendanceSummary(before) ?: "Not recorded"
    return FieldChangeSpec(
        kind = AcademicChangeKind.ATTENDANCE_SUMMARY_UPDATED,
        previousValue = beforeSummary,
        newValue = afterSummary,
        transitionKey = "ATT_SUM|$code|${attendanceSummarySignature(before)}->${attendanceSummarySignature(after)}",
    )
}

private fun hasRecordedAttendance(course: Course): Boolean =
    course.reportedPercent != null ||
        (course.conducted != null && course.conducted > 0) ||
        course.present != null ||
        course.absent != null

private fun formatAttendanceSummary(course: Course): String? {
    val percentPart = course.reportedPercent?.let { "${formatHistoryNumber(it)}%" }
    val countsPart = when {
        course.present != null && course.conducted != null -> "${course.present}/${course.conducted} classes"
        course.conducted == 0 -> "0 conducted"
        else -> null
    }
    return listOfNotNull(percentPart, countsPart).joinToString(" · ").takeIf { it.isNotEmpty() }
}

private fun buildSlotDetailNote(course: Course, isAdvance: Boolean): String? {
    val parts = mutableListOf<String>()
    if (isAdvance) parts += "Recorded in advance"
    formatAttendanceSummary(course)?.let { parts += it }
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

private fun formatCourseAverageNote(average: Double?): String? =
    average?.let { "Class avg ${formatHistoryNumber(it)}" }

private fun attendanceStatusText(present: Boolean): String = if (present) "Present" else "Absent"

internal fun formatMarkScore(marks: Double?, maximum: Double?): String = when {
    marks == null && maximum == null -> "Unavailable"
    marks == null -> "Unavailable / ${formatHistoryNumber(requireNotNull(maximum))}"
    maximum == null -> formatHistoryNumber(marks)
    else -> "${formatHistoryNumber(marks)} / ${formatHistoryNumber(maximum)}"
}

internal fun formatHistoryNumber(value: Double): String {
    if (!value.isFinite()) return value.toString()
    val normalized = if (abs(value) < 1e-9) 0.0 else value
    val df = DecimalFormat("0.##", DecimalFormatSymbols(Locale.US))
    return df.format(normalized)
}

internal fun doubleEquals(a: Double?, b: Double?): Boolean {
    if (a == null && b == null) return true
    if (a == null || b == null) return false
    if (!a.isFinite() || !b.isFinite()) return a == b
    return abs(a - b) <= DOUBLE_EPSILON
}

private fun canonicalDouble(value: Double?): String = when {
    value == null -> "null"
    !value.isFinite() -> value.toString()
    abs(value) < 1e-9 -> "0"
    else -> BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}

private fun assessmentSignature(a: Assessment): String =
    "${a.publication.name}:${canonicalDouble(a.marks)}:${canonicalDouble(a.maximum)}"

private fun finalCieSignature(c: Course): String =
    "${canonicalDouble(c.finalCie)}:${canonicalDouble(c.maxCie)}"

private fun attendanceSummarySignature(c: Course): String =
    "${canonicalDouble(c.reportedPercent)}:${c.present}:${c.absent}:${c.conducted}"

private fun normalizeCode(code: String): String = code.trim().uppercase(Locale.ROOT)

private fun deriveSyncSourceDate(courses: List<CourseSnapshot>): String? =
    courses.mapNotNull { it.course.sourceDate?.trim()?.takeIf(String::isNotEmpty) }.maxOrNull()

internal fun computeEventId(profileId: String, transitionKey: String, revision: Int): String =
    sha256Hex("$profileId|$transitionKey|rev=$revision").take(32)

internal fun computeSyncId(profileId: String, readAtMillis: Long, committedAtMillis: Long, nonce: String): String =
    sha256Hex("sync|$profileId|$readAtMillis|$committedAtMillis|$nonce").take(24)

private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
}
