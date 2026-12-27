package dev.msritian.portal

import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanKind
import dev.msritian.data.PortalEventImport
import dev.msritian.data.PortalEventsImport
import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalTimetableImport
import dev.msritian.data.PortalTimetableSlotImport
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.data.normalizePlanLocation
import dev.msritian.data.normalizeProfileBranch
import dev.msritian.data.normalizeProfileSection
import dev.msritian.data.normalizeTimetableBatch
import dev.msritian.data.normalizeTimetableRoom
import dev.msritian.data.parseSlotDateOrNull
import dev.msritian.data.validateCourse
import dev.msritian.data.validatePlanFields
import dev.msritian.data.validateProfileMetadata
import dev.msritian.data.validateTimetableFields
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

class ImportFailure(val reason: String) : Exception()

private inline fun <T> guarded(reason: String, action: () -> T): T = try {
    action()
} catch (failure: ImportFailure) {
    throw failure
} catch (_: Exception) {
    throw ImportFailure(reason)
}

private val COURSE_CODE_REGEX = Regex("[A-Z0-9][A-Z0-9./_-]{0,23}")

data class ExamPeriod(val period: String, val sgpa: Double?, val cgpa: Double?, val earnedCredits: Double? = null) {
    init {
        require(Regex("(Odd|Even) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) 20[0-9]{2}", RegexOption.IGNORE_CASE).matches(period))
        require(earnedCredits == null || earnedCredits in 0.0..100.0)
        require(sgpa != null || cgpa != null)
        require(listOfNotNull(sgpa, cgpa).all { it in 0.0..10.0 })
    }
}

data class ExamHistory(val overall: Double?, val terms: List<ExamPeriod>, val readAt: Long) {
    init {
        require(overall == null || overall in 0.0..10.0)
        require(overall != null || terms.isNotEmpty())
        require(terms.size <= 36 && terms.distinctBy { it.period.lowercase() }.size == terms.size)
    }
}

private fun parseExamHistory(obj: JSONObject, time: Long): ExamHistory? = runCatching {
    fun JSONObject.score(key: String) = if (isNull(key)) null else (get(key) as Number).toDouble()
    val history = obj.getJSONObject("examHistory")
    val terms = history.getJSONArray("terms")
    require(terms.length() <= 36)
    ExamHistory(history.score("overall"), List(terms.length()) { i ->
        val row = terms.getJSONObject(i)
        ExamPeriod(row.getString("period"), row.score("sgpa"), row.score("cgpa"), row.score("earnedCredits"))
    }, time)
}.getOrNull()

data class PortalPreview(
    val courses: List<CourseSnapshot>,
    val readAt: Long,
    val suggestedSemester: Int,
    val excludedDates: Map<String, List<String>>,
    val branch: String? = null,
    val section: String? = null,
    val semesterConflict: Boolean = false,
    val conflictMessage: String? = null,
    val timetable: PortalTimetableImport = PortalTimetableImport(),
    val events: PortalEventsImport = PortalEventsImport(),
    val examHistory: ExamHistory? = null,
    val warning: String? = null,
) {
    fun batch(
        semester: Int,
        accountId: String? = null,
        studentName: String? = null,
    ): AcademicBatch {
        require(semester in 1..12)
        require(accountId == null || accountId.matches(Regex("[a-f0-9]{32}")))
        val profileId = if (accountId == null) "portal-$semester" else "portal-$accountId-$semester"
        val name = studentName?.trim()?.takeIf { value ->
            value.length in 2..60 && value.any { it.isLetter() } &&
                value.none { it.isDigit() || it.isISOControl() || Character.getType(it) == 16 }
        }
        val profile = Profile(
            id = profileId,
            name = name ?: "MSRIT",
            semester = semester,
            section = section,
            demo = false,
            branch = branch,
        )
        return AcademicBatch(profile, courses.map { snapshot ->
            val id = courseKey(profile.id, snapshot.course.code)
            CourseSnapshot(
                snapshot.course.copy(id = id, profileId = profile.id),
                snapshot.assessments.map { it.copy(courseId = id) },
                snapshot.slots.map { it.copy(courseId = id) },
            )
        })
    }
}

private fun JSONArray.value(i: Int): Double? {
    val n = get(i)
    if (n === JSONObject.NULL) return null
    return (n as Number).toDouble()
}

private fun JSONObject.nullableText(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun sanitizeOptionalText(raw: String?, maxLen: Int): String? {
    val clean = raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
    require(clean.length <= maxLen && clean.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })
    return clean
}

private fun parseIsoDate(raw: String): LocalDate =
    requireNotNull(parseSlotDateOrNull(raw.trim())) { "Invalid date $raw" }

internal fun parsePreview(
    obj: JSONObject,
    now: Long = System.currentTimeMillis(),
    preserveFutureSlots: Boolean = false,
    today: LocalDate = LocalDate.now(),
): PortalPreview {
    val time = obj.getLong("readAt")
    if (time !in (now - 900_000)..(now + 10_000)) throw ImportFailure("Transfer expired or clock mismatch")
    val excludedDates = mutableMapOf<String, List<String>>()
    val courses = if (obj.has("courses")) {
        val list = obj.getJSONArray("courses")
        require(list.length() in 1..24 && list.length() == obj.getInt("expected"))
        List(list.length()) { i ->
            guarded("Course ${i + 1} · invalid fields") {
                parseRow(list.getJSONObject(i), i + 1, today, excludedDates, preserveFutureSlots)
            }
        }
    } else listOf(parseRow(obj, 1, today, excludedDates, preserveFutureSlots)) // Earlier single-course extension
    require(courses.distinctBy { it.course.id }.size == courses.size)

    val dashSemester = obj.optInt("semester", 0).takeIf { it in 1..12 }
    val dashBranch = guarded("Profile · invalid branch") {
        normalizeProfileBranch(obj.nullableText("branch")).also { validateProfileMetadata(it, null) }
    }
    val dashSection = guarded("Profile · invalid section") {
        normalizeProfileSection(obj.nullableText("section")).also { validateProfileMetadata(null, it) }
    }
    val topConflictFlag = obj.optBoolean("semesterConflict", false)
    val topConflictMessage = guarded("Profile · invalid message") {
        sanitizeOptionalText(obj.nullableText("conflictMessage"), 200)
    }

    val timetable = obj.optJSONObject("timetable")?.let { ttObj ->
        guarded("Timetable · invalid fields") { parseTimetableImport(ttObj) }
    } ?: PortalTimetableImport()

    val events = obj.optJSONObject("events")?.let { evObj ->
        guarded("Calendar of Events · invalid fields") { parseEventsImport(evObj) }
    } ?: PortalEventsImport()

    val conflicts = buildList {
        if (topConflictFlag) add(topConflictMessage ?: "Conflicting semester information on portal dashboard.")
        timetable.conflictMessage?.let { add(it) }
        events.conflictMessage?.let { add(it) }
        val explicitSemesters = listOfNotNull(dashSemester, timetable.semester, events.semester).distinct()
        if (explicitSemesters.size > 1) {
            add("Conflicting semester labels across portal pages (${explicitSemesters.joinToString()}).")
        }
        val explicitBranches = listOfNotNull(dashBranch, timetable.branch).distinct()
        if (explicitBranches.size > 1) {
            add("Conflicting branch labels across portal pages (${explicitBranches.joinToString()}).")
        }
        val explicitSections = listOfNotNull(dashSection, timetable.section).distinct()
        if (explicitSections.size > 1) {
            add("Conflicting section labels across portal pages (${explicitSections.joinToString()}).")
        }
    }

    val hasConflict = conflicts.isNotEmpty()
    val effectiveConflictMessage = conflicts.firstOrNull()
    val effectiveSemester = if (hasConflict) {
        0
    } else {
        dashSemester ?: timetable.semester ?: events.semester ?: 0
    }
    val effectiveBranch = if (hasConflict) null else (timetable.branch ?: dashBranch)
    val effectiveSection = if (hasConflict) null else (timetable.section ?: dashSection)

    return PortalPreview(
        courses = courses,
        readAt = time,
        suggestedSemester = effectiveSemester,
        excludedDates = excludedDates,
        branch = effectiveBranch,
        section = effectiveSection,
        semesterConflict = hasConflict,
        conflictMessage = effectiveConflictMessage,
        timetable = timetable,
        events = events,
        examHistory = parseExamHistory(obj, time),
        warning = optionalWarning(obj.optJSONObject("warning")),
    )
}

private fun parseTimetableImport(obj: JSONObject): PortalTimetableImport {
    val status = obj.nullableText("status")?.let { PortalSectionStatus.valueOf(it) }
        ?: PortalSectionStatus.UNAVAILABLE
    val conflictFlag = obj.optBoolean("conflict", false)
    val conflictMessage = sanitizeOptionalText(obj.nullableText("conflictMessage"), 200)
        ?: if (conflictFlag) "Conflicting timetable headers detected." else null
    val semester = obj.optInt("semester", 0).takeIf { it in 1..12 }
    val branch = normalizeProfileBranch(obj.nullableText("branch")).also { validateProfileMetadata(it, null) }
    val section = normalizeProfileSection(obj.nullableText("section")).also { validateProfileMetadata(null, it) }
    val scopeStart = obj.nullableText("scopeStart")?.also { parseIsoDate(it) }
    val scopeEnd = obj.nullableText("scopeEnd")?.also { parseIsoDate(it) }
    if (scopeStart != null && scopeEnd != null) {
        require(!parseIsoDate(scopeEnd).isBefore(parseIsoDate(scopeStart)))
    }
    val weekRanges = obj.optJSONArray("weekRanges")?.let { arr ->
        require(arr.length() <= 16)
        List(arr.length()) { i ->
            val pair = arr.getJSONArray(i)
            require(pair.length() == 2)
            val start = pair.getString(0).trim()
            val end = pair.getString(1).trim()
            require(!parseIsoDate(end).isBefore(parseIsoDate(start)))
            start to end
        }
    } ?: emptyList()

    val entries = obj.optJSONArray("entries")?.let { arr ->
        require(arr.length() <= 500)
        List(arr.length()) { i ->
            val item = arr.getJSONObject(i)
            val courseCode = item.getString("courseCode").trim().uppercase(Locale.ROOT)
            require(COURSE_CODE_REGEX.matches(courseCode))
            val dateStr = item.getString("date").trim()
            val parsedDate = parseIsoDate(dateStr)
            val dayOfWeek = if (item.has("dayOfWeek") && !item.isNull("dayOfWeek")) {
                item.getInt("dayOfWeek")
            } else {
                parsedDate.dayOfWeek.value
            }
            val startMinute = item.getInt("startMinute")
            val endMinute = item.getInt("endMinute")
            val room = normalizeTimetableRoom(item.nullableText("room"))
            val batch = normalizeTimetableBatch(item.nullableText("batch"))
            validateTimetableFields(
                dayOfWeek = dayOfWeek,
                startMinute = startMinute,
                endMinute = endMinute,
                normalizedRoom = room,
                source = EntrySource.PORTAL,
                normalizedDate = dateStr,
                normalizedBatch = batch,
            )
            PortalTimetableSlotImport(
                courseCode = courseCode,
                date = dateStr,
                dayOfWeek = dayOfWeek,
                startMinute = startMinute,
                endMinute = endMinute,
                room = room,
                batch = batch,
            )
        }
    } ?: emptyList()

    return PortalTimetableImport(
        status = status,
        semester = semester,
        branch = branch,
        section = section,
        scopeStart = scopeStart,
        scopeEnd = scopeEnd,
        weekRanges = weekRanges,
        entries = entries,
        conflictMessage = conflictMessage,
    )
}

private fun parseEventsImport(obj: JSONObject): PortalEventsImport {
    val status = obj.nullableText("status")?.let { PortalSectionStatus.valueOf(it) }
        ?: PortalSectionStatus.UNAVAILABLE
    val conflictFlag = obj.optBoolean("conflict", false)
    val conflictMessage = sanitizeOptionalText(obj.nullableText("conflictMessage"), 200)
        ?: if (conflictFlag) "Conflicting semester on Calendar of Events page." else null
    val semester = obj.optInt("semester", 0).takeIf { it in 1..12 }
    val startDate = obj.nullableText("startDate")?.also { parseIsoDate(it) }
    val endDate = obj.nullableText("endDate")?.also { parseIsoDate(it) }
    if (startDate != null && endDate != null) {
        require(!parseIsoDate(endDate).isBefore(parseIsoDate(startDate)))
    }

    val events = obj.optJSONArray("events")?.let { arr ->
        require(arr.length() <= 500)
        List(arr.length()) { i ->
            val item = arr.getJSONObject(i)
            val title = sanitizeOptionalText(item.getString("title"), 100)
                ?: throw IllegalArgumentException("Missing event title")
            val date = item.getString("date").trim().also { parseIsoDate(it) }
            val kind = item.nullableText("kind")?.let { PlanKind.valueOf(it.uppercase(Locale.ROOT)) }
                ?: PlanKind.REMINDER
            val minute = if (!item.has("minute") || item.isNull("minute")) null else item.getInt("minute")
            val endMinute = if (!item.has("endMinute") || item.isNull("endMinute")) null else item.getInt("endMinute")
            val location = normalizePlanLocation(item.nullableText("location"))
            validatePlanFields(
                title = title,
                date = date,
                minute = minute,
                endMinute = endMinute,
                normalizedLocation = location,
            )
            val sourceKey = sanitizeOptionalText(item.nullableText("sourceKey"), 200)
                ?: "$date|${kind.name}|$title|${minute ?: -1}|${endMinute ?: -1}"
            PortalEventImport(
                sourceKey = sourceKey,
                kind = kind,
                title = title,
                date = date,
                minute = minute,
                endMinute = endMinute,
                location = location,
            )
        }
    } ?: emptyList()

    return PortalEventsImport(
        status = status,
        semester = semester,
        startDate = startDate,
        endDate = endDate,
        events = events,
        conflictMessage = conflictMessage,
    )
}

private fun parseRow(
    obj: JSONObject,
    position: Int,
    today: LocalDate,
    excludedDates: MutableMap<String, List<String>>,
    preserveFutureSlots: Boolean,
): CourseSnapshot {
    val code = obj.getString("code")
    val id = courseKey("preview", code)
    fun label(s: String) = s.also { require(it.none { c -> c.isISOControl() || Character.getType(c) == 16 }) }
    val issue = obj.nullableText("attendanceIssue")
    val marksStale = obj.optBoolean("marksStale", false)
    val counts = obj.optJSONArray("counts")
    val inferred = obj.optJSONArray("inferred")?.let { indices ->
        require(indices.length() <= 400)
        List(indices.length()) { indices.getInt(it) }.toSet()
    }.orEmpty()
    require(preserveFutureSlots || (issue == null && !marksStale))
    val slots = obj.getJSONArray("slots").let { list ->
        require(list.length() in 0..400 && inferred.all { it in 0 until list.length() })
        if (issue != null) require(list.length() == 0 && counts == null)
        else require(list.length() > 0 || counts != null)
        List(list.length()) { i ->
            val a = list.getJSONArray(i)
            require(a.length() == 4 && a.get(3) is Boolean)
            AttendanceSlot(id, a.getString(0), a.getInt(1), a.getInt(2), a.getBoolean(3), inferredTime = i in inferred)
        }
    }
    val present = slots.count { it.present }
    counts?.let {
        require(it.length() == 2 && it.get(0) == present && it.get(1) == slots.size - present)
    }
    val marks = obj.getJSONArray("marks").let { list ->
        require(if (marksStale) list.length() == 0 else list.length() in 1..30)
        List(list.length()) { i ->
            val a = list.getJSONArray(i)
            val name = label(a.getString(0))
            val status = Publication.valueOf(a.getString(1))
            val result = Assessment(id, name.lowercase(), name, "CIE", status, a.value(2), a.value(3))
            require(a.length() == 4 && (status != Publication.PUBLISHED || result.maximum != null))
            result
        }
    }
    val final = obj.getJSONArray("final")
    require(final.length() == 2 && (final.value(0) == null || final.value(1) != null))
    if (marksStale) require(final.isNull(0) && final.isNull(1))
    val course = Course(
        id, "preview", code, label(obj.getString("name")), CourseType.OTHER,
        present.takeIf { issue == null }, (slots.size - present).takeIf { issue == null },
        slots.size.takeIf { issue == null }, obj.getDouble("percent"),
        attendanceIssue = issue, marksStale = marksStale, countsVerified = counts != null,
        equalWeight = false, finalCie = final.value(0), maxCie = final.value(1),
    )
    val row = CourseSnapshot(course, marks, dev.msritian.data.numberAttendance(slots))
    // Validate the entire source before optionally separating out future-dated sessions.
    // Never turn scheduled attendance into an absence or infer an equal weight.
    guarded("Course $position · invalid attendance or marks") {
        validateCourse("preview", row, today, allowFutureSlots = true)
    }
    if (preserveFutureSlots || slots.isEmpty()) return row
    val latest = slots.maxOf { LocalDate.parse(it.date) }
    if (latest <= today) return row
    val (future, completed) = row.slots.partition { LocalDate.parse(it.date) > today }
    excludedDates[code] = future.map { it.date }.sorted()
    return row.copy(
        course = course.copy(
            present = completed.takeIf { it.isNotEmpty() }?.count { it.present },
            absent = completed.takeIf { it.isNotEmpty() }?.count { !it.present },
            countsVerified = false,
            conducted = completed.size.takeIf { it > 0 },
        ),
        slots = completed,
    )
}
