package dev.msritian.credits

import dev.msritian.portal.ExamHistory
import dev.msritian.portal.ExamPeriod

import kotlinx.coroutines.launch
import android.content.Context
import android.util.AtomicFile
import dev.msritian.data.Course
import dev.msritian.data.CourseType
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

private const val STORE_SCHEMA_VERSION = 1

/**
 * Pure-Kotlin JSON codec for [AccountCreditsState] persistence.
 * Avoids Android `org.json` runtime dependencies so storage serialization and edge cases
 * are directly testable in local JVM unit tests as well as on-device instrumentation tests.
 */
internal object CreditsGpaJsonCodec {
    fun encode(accounts: Map<String, AccountCreditsState>): String {
        val sb = StringBuilder(512)
        sb.append('{')
        sb.append("\"version\":").append(STORE_SCHEMA_VERSION).append(',')
        sb.append("\"accounts\":{")
        val sortedAccounts = accounts.entries.sortedBy { it.key }
        sortedAccounts.forEachIndexed { idx, (accountKey, state) ->
            if (idx > 0) sb.append(',')
            writeJsonString(sb, accountKey)
            sb.append(':')
            encodeAccountState(sb, state)
        }
        sb.append("}}")
        return sb.toString()
    }

    fun decode(raw: String): Map<String, AccountCreditsState> {
        if (raw.isBlank()) return emptyMap()
        val root = JsonParser(raw).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Credits store root must be an object.")
        val version = (root["version"] as? Number)?.toInt()
            ?: throw IllegalArgumentException("Missing credits store version.")
        require(version == STORE_SCHEMA_VERSION) { "Unsupported credits store version: $version" }
        val rawAccounts = root["accounts"] as? Map<*, *> ?: return emptyMap()
        val result = LinkedHashMap<String, AccountCreditsState>(rawAccounts.size)
        for ((keyObj, valObj) in rawAccounts) {
            val accountKey = keyObj as? String ?: continue
            val stateMap = valObj as? Map<*, *> ?: continue
            result[accountKey] = decodeAccountState(accountKey, stateMap)
        }
        return result
    }

    private fun encodeAccountState(sb: StringBuilder, state: AccountCreditsState) {
        sb.append('{')
        sb.append("\"scaleMax\":")
        writeJsonDouble(sb, sanitizeScaleMax(state.scaleMax))
        state.examHistory?.let { history ->
            sb.append(",\"examHistory\":{\"readAt\":").append(history.readAt)
            sb.append(",\"overall\":")
            writeJsonNullableDouble(sb, history.overall)
            sb.append(",\"terms\":[")
            history.terms.forEachIndexed { index, term ->
                if (index > 0) sb.append(',')
                sb.append("{\"period\":")
                writeJsonString(sb, term.period)
                sb.append(",\"sgpa\":")
                writeJsonNullableDouble(sb, term.sgpa)
                sb.append(",\"cgpa\":")
                writeJsonNullableDouble(sb, term.cgpa)
                sb.append(",\"earnedCredits\":")
                writeJsonNullableDouble(sb, term.earnedCredits)
                sb.append('}')
            }
            sb.append("]}")
        }


        sb.append(",\"semesterInputs\":{")
        state.semesterInputs.entries.sortedBy { it.key }.forEachIndexed { semIdx, (profileId, courseMap) ->
            if (semIdx > 0) sb.append(',')
            writeJsonString(sb, profileId)
            sb.append(":{")
            courseMap.entries.sortedBy { it.key }.forEachIndexed { cIdx, (code, input) ->
                if (cIdx > 0) sb.append(',')
                writeJsonString(sb, code)
                sb.append(":{")
                sb.append("\"credits\":")
                writeJsonNullableDouble(sb, input.credits)
                sb.append(",\"gradePoint\":")
                writeJsonNullableDouble(sb, input.gradePoint)
                sb.append(",\"seeTarget\":")
                writeJsonNullableDouble(sb, input.seeTarget)
                input.manualGrade?.let {
                    sb.append(",\"manualGrade\":")
                    writeJsonString(sb, it)
                }
                sb.append('}')
            }
            sb.append('}')
        }
        sb.append('}')

        sb.append(",\"publishedCourses\":{")
        state.publishedCourses.entries.sortedBy { it.key }.forEachIndexed { semIdx, (profileId, courseMap) ->
            if (semIdx > 0) sb.append(',')
            writeJsonString(sb, profileId)
            sb.append(":{")
            courseMap.entries.sortedBy { it.key }.forEachIndexed { cIdx, (code, meta) ->
                if (cIdx > 0) sb.append(',')
                writeJsonString(sb, code)
                sb.append(":{")
                sb.append("\"credits\":")
                writeJsonNullableDouble(sb, meta.credits)
                sb.append(",\"examEligibility\":")
                writeJsonString(sb, meta.examEligibility.name)
                sb.append(",\"eligibilityDetail\":")
                writeJsonNullableString(sb, meta.eligibilityDetail)
                sb.append(",\"gradeLabel\":")
                writeJsonNullableString(sb, meta.gradeLabel)
                sb.append(",\"gradePoints\":")
                writeJsonNullableDouble(sb, meta.gradePoints)
                sb.append(",\"sourceLabel\":")
                writeJsonNullableString(sb, meta.sourceLabel)
                sb.append(",\"sourceDate\":")
                writeJsonNullableString(sb, meta.sourceDate)
                sb.append('}')
            }
            sb.append('}')
        }
        sb.append('}')

        sb.append(",\"publishedSemesters\":{")
        state.publishedSemesters.entries.sortedBy { it.key }.forEachIndexed { semIdx, (profileId, meta) ->
            if (semIdx > 0) sb.append(',')
            writeJsonString(sb, profileId)
            sb.append(":{")
            sb.append("\"semester\":")
            writeJsonNullableInt(sb, meta.semester)
            sb.append(",\"sgpa\":")
            writeJsonNullableDouble(sb, meta.sgpa)
            sb.append(",\"cgpa\":")
            writeJsonNullableDouble(sb, meta.cgpa)
            sb.append(",\"earnedCredits\":")
            writeJsonNullableDouble(sb, meta.earnedCredits)
            sb.append(",\"registeredCredits\":")
            writeJsonNullableDouble(sb, meta.registeredCredits)
            sb.append(",\"scaleMax\":")
            writeJsonNullableDouble(sb, meta.scaleMax)
            sb.append(",\"sourceLabel\":")
            writeJsonNullableString(sb, meta.sourceLabel)
            sb.append(",\"sourceDate\":")
            writeJsonNullableString(sb, meta.sourceDate)
            sb.append('}')
        }
        sb.append('}')

        sb.append(",\"semesterSummaries\":{")
        state.semesterSummaries.entries.sortedBy { it.key }.forEachIndexed { semIdx, (profileId, sum) ->
            if (semIdx > 0) sb.append(',')
            writeJsonString(sb, profileId)
            sb.append(":{")
            sb.append("\"semester\":").append(sum.semester)
            sb.append(",\"publishedSgpa\":")
            writeJsonNullableDouble(sb, sum.publishedSgpa)
            sb.append(",\"publishedCredits\":")
            writeJsonNullableDouble(sb, sum.publishedCredits)
            sb.append(",\"estimatedSgpa\":")
            writeJsonNullableDouble(sb, sum.estimatedSgpa)
            sb.append(",\"estimatedGpaCredits\":")
            writeJsonNullableDouble(sb, sum.estimatedGpaCredits)
            sb.append(",\"estimatedTotalCredits\":")
            writeJsonNullableDouble(sb, sum.estimatedTotalCredits)
            sb.append(",\"estimatedWeightedPoints\":")
            writeJsonNullableDouble(sb, sum.estimatedWeightedPoints)
            sb.append(",\"hasStudentEnteredInputs\":").append(sum.hasStudentEnteredInputs)
            sb.append(",\"hasOutOfScaleInputs\":").append(sum.hasOutOfScaleInputs)
            sb.append(",\"updatedAt\":").append(sum.updatedAt)
            sb.append('}')
        }
        sb.append('}')

        sb.append(",\"priorSemesters\":[")
        state.priorSemesters.forEachIndexed { idx, prior ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":")
            writeJsonString(sb, prior.id)
            sb.append(",\"label\":")
            writeJsonString(sb, prior.label)
            sb.append(",\"semesterNumber\":")
            writeJsonNullableInt(sb, prior.semesterNumber)
            sb.append(",\"credits\":")
            writeJsonDouble(sb, prior.credits)
            sb.append(",\"sgpa\":")
            writeJsonDouble(sb, prior.sgpa)
            sb.append('}')
        }
        sb.append(']')
        sb.append('}')
    }

    private fun decodeAccountState(accountKey: String, map: Map<*, *>): AccountCreditsState {
        val scaleMax = sanitizeScaleMax((map["scaleMax"] as? Number)?.toDouble() ?: DEFAULT_GRADE_POINT_SCALE)

        val semesterInputs = LinkedHashMap<String, Map<String, CourseScenarioInput>>()
        (map["semesterInputs"] as? Map<*, *>)?.forEach { (profObj, coursesObj) ->
            val profileId = profObj as? String ?: return@forEach
            val courseMap = coursesObj as? Map<*, *> ?: return@forEach
            val decoded = LinkedHashMap<String, CourseScenarioInput>()
            courseMap.forEach { (codeObj, itemObj) ->
                val rawCode = codeObj as? String ?: return@forEach
                val normCode = normalizeCourseCode(rawCode)
                if (normCode.isEmpty()) return@forEach
                val itemMap = itemObj as? Map<*, *> ?: return@forEach
                val credits = (itemMap["credits"] as? Number)?.toDouble()
                    ?.takeIf { it.isFinite() && it in 0.0..MAX_COURSE_CREDITS }
                    ?.let { if (it == 0.0) 0.0 else it }
                val gradePoint = (itemMap["gradePoint"] as? Number)?.toDouble()
                    ?.takeIf { it.isFinite() && it in 0.0..MAX_GRADE_POINT_SCALE }
                    ?.let { if (it == 0.0) 0.0 else it }
                val see = (itemMap["seeTarget"] as? Number)?.toDouble()?.takeIf { it in 0.0..50.0 }
                val manual = itemMap["manualGrade"] as? String
                if (credits != null || gradePoint != null || see != null || manual != null) {
                    decoded[normCode] = CourseScenarioInput(normCode, credits, gradePoint, see, manual)
                }
            }
            if (decoded.isNotEmpty()) {
                semesterInputs[profileId] = decoded
            }
        }

        val publishedCourses = LinkedHashMap<String, Map<String, PublishedCourseAcademicMeta>>()
        (map["publishedCourses"] as? Map<*, *>)?.forEach { (profObj, coursesObj) ->
            val profileId = profObj as? String ?: return@forEach
            val courseMap = coursesObj as? Map<*, *> ?: return@forEach
            val decoded = LinkedHashMap<String, PublishedCourseAcademicMeta>()
            courseMap.forEach { (codeObj, itemObj) ->
                val rawCode = codeObj as? String ?: return@forEach
                val normCode = normalizeCourseCode(rawCode)
                if (normCode.isEmpty()) return@forEach
                val itemMap = itemObj as? Map<*, *> ?: return@forEach
                val eligibility = (itemMap["examEligibility"] as? String)
                    ?.let { raw -> PublishedExamEligibility.entries.firstOrNull { it.name == raw } }
                    ?: PublishedExamEligibility.UNKNOWN
                val credits = (itemMap["credits"] as? Number)?.toDouble()
                    ?.takeIf { it.isFinite() && it in 0.0..MAX_COURSE_CREDITS }
                val gradePoints = (itemMap["gradePoints"] as? Number)?.toDouble()
                    ?.takeIf { it.isFinite() && it in 0.0..MAX_GRADE_POINT_SCALE }
                runCatching {
                    validatePublishedCourseMeta(
                        PublishedCourseAcademicMeta(
                            courseCode = normCode,
                            credits = credits,
                            examEligibility = eligibility,
                            eligibilityDetail = itemMap["eligibilityDetail"] as? String,
                            gradeLabel = itemMap["gradeLabel"] as? String,
                            gradePoints = gradePoints,
                            sourceLabel = itemMap["sourceLabel"] as? String,
                            sourceDate = itemMap["sourceDate"] as? String,
                        ),
                    )
                }.getOrNull()?.let { decoded[normCode] = it }
            }
            if (decoded.isNotEmpty()) {
                publishedCourses[profileId] = decoded
            }
        }

        val publishedSemesters = LinkedHashMap<String, PublishedSemesterAcademicMeta>()
        (map["publishedSemesters"] as? Map<*, *>)?.forEach { (profObj, itemObj) ->
            val profileId = profObj as? String ?: return@forEach
            val itemMap = itemObj as? Map<*, *> ?: return@forEach
            val meta = runCatching {
                validatePublishedSemesterMeta(
                    PublishedSemesterAcademicMeta(
                        profileId = profileId,
                        semester = (itemMap["semester"] as? Number)?.toInt(),
                        sgpa = (itemMap["sgpa"] as? Number)?.toDouble(),
                        cgpa = (itemMap["cgpa"] as? Number)?.toDouble(),
                        earnedCredits = (itemMap["earnedCredits"] as? Number)?.toDouble(),
                        registeredCredits = (itemMap["registeredCredits"] as? Number)?.toDouble(),
                        scaleMax = (itemMap["scaleMax"] as? Number)?.toDouble(),
                        sourceLabel = itemMap["sourceLabel"] as? String,
                        sourceDate = itemMap["sourceDate"] as? String,
                    ),
                )
            }.getOrNull() ?: return@forEach
            publishedSemesters[profileId] = meta
        }

        val semesterSummaries = LinkedHashMap<String, AccountSemesterScenarioSummary>()
        (map["semesterSummaries"] as? Map<*, *>)?.forEach { (profObj, itemObj) ->
            val profileId = profObj as? String ?: return@forEach
            if (profileId.isBlank()) return@forEach
            val itemMap = itemObj as? Map<*, *> ?: return@forEach
            val semester = (itemMap["semester"] as? Number)?.toInt()?.takeIf { it in 1..12 } ?: return@forEach
            fun finiteDouble(key: String, maxVal: Double): Double? =
                (itemMap[key] as? Number)?.toDouble()
                    ?.takeIf { it.isFinite() && it in 0.0..maxVal }
                    ?.let { if (it == 0.0) 0.0 else it }
            semesterSummaries[profileId] = AccountSemesterScenarioSummary(
                profileId = profileId,
                semester = semester,
                publishedSgpa = finiteDouble("publishedSgpa", MAX_GRADE_POINT_SCALE),
                publishedCredits = finiteDouble("publishedCredits", 2000.0),
                estimatedSgpa = finiteDouble("estimatedSgpa", MAX_GRADE_POINT_SCALE),
                estimatedGpaCredits = finiteDouble("estimatedGpaCredits", 2000.0),
                estimatedTotalCredits = finiteDouble("estimatedTotalCredits", 2000.0),
                estimatedWeightedPoints = finiteDouble("estimatedWeightedPoints", 200_000.0),
                hasStudentEnteredInputs = (itemMap["hasStudentEnteredInputs"] as? Boolean) ?: false,
                hasOutOfScaleInputs = (itemMap["hasOutOfScaleInputs"] as? Boolean) ?: false,
                updatedAt = (itemMap["updatedAt"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
            )
        }

        val priorSemesters = ArrayList<PriorSemesterScenarioEntry>()
        (map["priorSemesters"] as? List<*>)?.forEach { itemObj ->
            val itemMap = itemObj as? Map<*, *> ?: return@forEach
            val id = sanitizeOptionalTextLabel(itemMap["id"] as? String, 64) ?: return@forEach
            val label = sanitizeOptionalTextLabel(itemMap["label"] as? String, 50) ?: return@forEach
            val sem = (itemMap["semesterNumber"] as? Number)?.toInt()?.takeIf { it in 1..12 }
            val credits = (itemMap["credits"] as? Number)?.toDouble() ?: return@forEach
            val sgpa = (itemMap["sgpa"] as? Number)?.toDouble() ?: return@forEach
            if (credits.isFinite() && credits > 0.0 && credits <= MAX_TERM_CREDITS &&
                sgpa.isFinite() && sgpa >= 0.0 && sgpa <= MAX_GRADE_POINT_SCALE
            ) {
                priorSemesters += PriorSemesterScenarioEntry(
                    id = id,
                    label = label,
                    semesterNumber = sem,
                    credits = credits,
                    sgpa = if (sgpa == 0.0) 0.0 else sgpa,
                )
            }
        }

        return AccountCreditsState(
            accountKey = accountKey,
            scaleMax = scaleMax,
            semesterInputs = semesterInputs,
            publishedCourses = publishedCourses,
            publishedSemesters = publishedSemesters,
            semesterSummaries = semesterSummaries,
            priorSemesters = priorSemesters,
            examHistory = (map["examHistory"] as? Map<*, *>)?.let { history ->
                runCatching {
                    val terms = (history["terms"] as List<*>).map {
                        val row = it as Map<*, *>
                        ExamPeriod(row["period"] as String, (row["sgpa"] as? Number)?.toDouble(),
                            (row["cgpa"] as? Number)?.toDouble(), (row["earnedCredits"] as? Number)?.toDouble())
                    }
                    ExamHistory((history["overall"] as? Number)?.toDouble(), terms,
                        (history["readAt"] as Number).toLong())
                }.getOrNull()
            },
        )
    }

    private fun writeJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') {
                    sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun writeJsonNullableString(sb: StringBuilder, value: String?) {
        if (value == null) sb.append("null") else writeJsonString(sb, value)
    }

    private fun writeJsonDouble(sb: StringBuilder, value: Double) {
        require(value.isFinite()) { "Cannot encode non-finite number." }
        sb.append(value.toString())
    }

    private fun writeJsonNullableDouble(sb: StringBuilder, value: Double?) {
        if (value == null) sb.append("null") else writeJsonDouble(sb, value)
    }

    private fun writeJsonNullableInt(sb: StringBuilder, value: Int?) {
        if (value == null) sb.append("null") else sb.append(value)
    }

    private class JsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            val value = readValue()
            skipWhitespace()
            if (pos != src.length) {
                throw IllegalArgumentException("Unexpected trailing JSON content at index $pos.")
            }
            return value
        }

        private fun readValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON input.")
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                '-', in '0'..'9' -> readNumber()
                else -> throw IllegalArgumentException("Unexpected JSON token '${src[pos]}' at index $pos.")
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (peek('}')) {
                    pos++
                    return map
                }
                expect(',')
            }
        }

        private fun readArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                if (peek(']')) {
                    pos++
                    return list
                }
                expect(',')
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape sequence.")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape.")
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode hex: $hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid JSON escape '\\$esc'.")
                        }
                    }
                    else -> {
                        if (ch < ' ') throw IllegalArgumentException("Unescaped control char in JSON string.")
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string.")
        }

        private fun readBoolean(): Boolean = if (src.startsWith("true", pos)) {
            pos += 4
            true
        } else if (src.startsWith("false", pos)) {
            pos += 5
            false
        } else {
            throw IllegalArgumentException("Invalid boolean at index $pos.")
        }

        private fun readNull(): Nothing? {
            if (!src.startsWith("null", pos)) {
                throw IllegalArgumentException("Invalid null literal at index $pos.")
            }
            pos += 4
            return null
        }

        private fun readNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid number at index $start.")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isDouble = false
            if (pos < src.length && src[pos] == '.') {
                isDouble = true
                pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid decimal fraction at index $start.")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid exponent at index $start.")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isDouble) {
                token.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("Invalid floating value: $token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("Invalid integer value: $token")
            }
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos] in " \t\n\r") pos++
        }

        private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at index $pos.")
            }
            pos++
        }
    }
}

/**
 * Thread-safe, account-and-semester-isolated Phase 11 store backed by atomic UTF-8 JSON persistence.
 */
internal class CreditsGpaFileStore(
    private val readBytes: () -> ByteArray?,
    private val writeBytes: (ByteArray) -> Unit,
    private val deleteStorage: () -> Unit,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val accountsFlow = MutableStateFlow(loadInitialState())

    private fun loadInitialState(): Map<String, AccountCreditsState> = try {
        val raw = readBytes()?.toString(StandardCharsets.UTF_8) ?: return emptyMap()
        CreditsGpaJsonCodec.decode(raw)
    } catch (_: Exception) {
        emptyMap()
    }

    fun observeAccountState(accountKey: String): Flow<AccountCreditsState> =
        accountsFlow
            .map { map -> map[accountKey] ?: AccountCreditsState(accountKey = accountKey) }
            .distinctUntilChanged()

    fun getAccountState(accountKey: String): AccountCreditsState = synchronized(lock) {
        accountsFlow.value[accountKey] ?: AccountCreditsState(accountKey = accountKey)
    }

    fun reload() {
        synchronized(lock) {
            accountsFlow.value = loadInitialState()
        }
    }

    fun clearAll() {
        synchronized(lock) {
            deleteStorage()
            accountsFlow.value = emptyMap()
        }
    }

    fun saveCourseScenario(
        profileId: String,
        courseCode: String,
        credits: Double?,
        gradePoint: Double?,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        val normCode = normalizeCourseCode(courseCode)
        require(normCode.isNotEmpty() && normCode.length <= 24) { "Invalid course code." }
        val cleanCredits = credits?.let {
            require(it.isFinite() && it in 0.0..MAX_COURSE_CREDITS) { "Credits out of range." }
            if (it == 0.0) 0.0 else it
        }
        return mutateAccount(profileId) { current ->
            val safeScale = sanitizeScaleMax(current.scaleMax)
            val cleanGradePoint = gradePoint?.let {
                require(it.isFinite() && it >= 0.0 && it <= safeScale + CREDITS_EPSILON) {
                    "Grade point out of range."
                }
                val clamped = it.coerceIn(0.0, safeScale)
                if (clamped == 0.0) 0.0 else clamped
            }
            val currentSemMap = current.semesterInputs[profileId].orEmpty().toMutableMap()
            val existing = currentSemMap[normCode]
            if (cleanCredits == null && cleanGradePoint == null && existing?.seeTarget == null && existing?.manualGrade == null) {
                currentSemMap.remove(normCode)
            } else {
                currentSemMap[normCode] = CourseScenarioInput(
                    courseCode = normCode,
                    credits = cleanCredits,
                    gradePoint = cleanGradePoint,
                    seeTarget = existing?.seeTarget,
                    manualGrade = existing?.manualGrade,
                )
            }
            val updatedInputs = current.semesterInputs.toMutableMap()
            if (currentSemMap.isEmpty()) updatedInputs.remove(profileId) else updatedInputs[profileId] = currentSemMap
            rebuildSemesterSummary(
                profileId = profileId,
                state = current.copy(semesterInputs = updatedInputs),
                knownCourseCodes = knownCourseCodes,
                preserveExistingPublishedCreditsOnEmptyKnown = true,
            )
        }
    }

    fun resetSemesterScenario(
        profileId: String,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        return mutateAccount(profileId) { current ->
            val updatedInputs = current.semesterInputs.toMutableMap().apply { remove(profileId) }
            rebuildSemesterSummary(
                profileId = profileId,
                state = current.copy(semesterInputs = updatedInputs),
                knownCourseCodes = knownCourseCodes,
                preserveExistingPublishedCreditsOnEmptyKnown = true,
            )
        }
    }

    fun saveTarget(profileId: String, code: String, see: Double?, manual: String?) =
        mutateAccount(profileId) { state ->
            val key = normalizeCourseCode(code)
            require(key.isNotEmpty() && (see == null || see in 0.0..50.0))
            val inputs = state.semesterInputs[profileId].orEmpty()
            val old = inputs[key] ?: CourseScenarioInput(key)
            val next = old.copy(seeTarget = see, manualGrade = manual)
            val updated = if (next == CourseScenarioInput(key)) inputs - key else inputs + (key to next)
            state.copy(semesterInputs = if (updated.isEmpty()) state.semesterInputs - profileId
                else state.semesterInputs + (profileId to updated))
        }

    fun setScaleMax(profileId: String, scaleMax: Double): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        require(scaleMax.isFinite() && scaleMax in MIN_GRADE_POINT_SCALE..MAX_GRADE_POINT_SCALE) {
            "Scale out of range."
        }
        return mutateAccount(profileId) { current ->
            var updated = current.copy(scaleMax = scaleMax)
            val allSemIds = (updated.semesterInputs.keys + updated.publishedCourses.keys + updated.publishedSemesters.keys).distinct()
            for (semProfileId in allSemIds) {
                updated = rebuildSemesterSummary(
                    profileId = semProfileId,
                    state = updated,
                    preserveExistingPublishedCreditsOnEmptyKnown = true,
                )
            }
            updated
        }
    }

    fun savePriorSemester(profileId: String, entry: PriorSemesterScenarioEntry): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        val cleanLabel = sanitizeOptionalTextLabel(entry.label, 50)
            ?: throw IllegalArgumentException("Enter a valid semester label.")
        require(entry.id.isNotBlank() && entry.id.length <= 64) { "Invalid entry ID." }
        require(entry.semesterNumber == null || entry.semesterNumber in 1..12) { "Invalid semester number." }
        require(entry.credits.isFinite() && entry.credits > 0.0 && entry.credits <= MAX_TERM_CREDITS) {
            "Credits must be greater than zero."
        }
        return mutateAccount(profileId) { current ->
            val safeScale = sanitizeScaleMax(current.scaleMax)
            require(entry.sgpa.isFinite() && entry.sgpa >= 0.0 && entry.sgpa <= safeScale + CREDITS_EPSILON) {
                "SGPA exceeds scale."
            }
            val clampedSgpa = entry.sgpa.coerceIn(0.0, safeScale)
            val sanitized = entry.copy(
                label = cleanLabel,
                sgpa = if (clampedSgpa == 0.0) 0.0 else clampedSgpa,
            )
            val nextList = current.priorSemesters.filterNot { it.id == sanitized.id } + sanitized
            current.copy(priorSemesters = nextList)
        }
    }

    fun deletePriorSemester(profileId: String, priorId: String): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        return mutateAccount(profileId) { current ->
            current.copy(priorSemesters = current.priorSemesters.filterNot { it.id == priorId })
        }
    }

    fun savePublishedCourses(
        profileId: String,
        entries: List<PublishedCourseAcademicMeta>,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        return mutateAccount(profileId) { current ->
            val validated = entries.map(::validatePublishedCourseMeta)
            val semMap = validated.associateBy { it.courseCode }
            val updatedPublished = current.publishedCourses.toMutableMap()
            if (semMap.isEmpty()) updatedPublished.remove(profileId) else updatedPublished[profileId] = semMap
            rebuildSemesterSummary(
                profileId = profileId,
                state = current.copy(publishedCourses = updatedPublished),
                knownCourseCodes = knownCourseCodes,
                preserveExistingPublishedCreditsOnEmptyKnown = false,
            )
        }
    }

    fun savePublishedSemester(
        meta: PublishedSemesterAcademicMeta,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState {
        val validated = validatePublishedSemesterMeta(meta)
        return mutateAccount(validated.profileId) { current ->
            val updatedSemesters = current.publishedSemesters.toMutableMap()
            updatedSemesters[validated.profileId] = validated
            rebuildSemesterSummary(
                profileId = validated.profileId,
                state = current.copy(publishedSemesters = updatedSemesters),
                knownCourseCodes = knownCourseCodes,
                preserveExistingPublishedCreditsOnEmptyKnown = false,
            )
        }
    }

    fun clearPublishedForSemester(
        profileId: String,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState {
        require(profileId.isNotBlank()) { "Invalid profile ID." }
        return mutateAccount(profileId) { current ->
            val updatedCourses = current.publishedCourses.toMutableMap().apply { remove(profileId) }
            val updatedSemesters = current.publishedSemesters.toMutableMap().apply { remove(profileId) }
            rebuildSemesterSummary(
                profileId = profileId,
                state = current.copy(
                    publishedCourses = updatedCourses,
                    publishedSemesters = updatedSemesters,
                ),
                knownCourseCodes = knownCourseCodes,
                preserveExistingPublishedCreditsOnEmptyKnown = false,
            )
        }
    }

    fun saveExamHistory(profileId: String, history: ExamHistory) = mutateAccount(profileId) { state ->
        if ((state.examHistory?.readAt ?: 0L) > history.readAt) state
        else state.copy(examHistory = history)
    }

    fun mergeBackup(profileId: String, incoming: AccountCreditsState) = mutateAccount(profileId) { local ->
        require(local.accountKey == incoming.accountKey)
        if (local == AccountCreditsState(local.accountKey)) return@mutateAccount incoming
        val inputs = incoming.semesterInputs.toMutableMap()
        for ((id, courses) in local.semesterInputs) {
            val merged = inputs[id].orEmpty().toMutableMap()
            for ((code, value) in courses) {
                val backup = merged[code]
                merged[code] = value.copy(
                    credits = value.credits ?: backup?.credits,
                    gradePoint = value.gradePoint ?: backup?.gradePoint,
                    seeTarget = value.seeTarget ?: backup?.seeTarget,
                    manualGrade = value.manualGrade ?: backup?.manualGrade,
                )
            }
            inputs[id] = merged
        }
        val published = incoming.publishedCourses.toMutableMap()
        local.publishedCourses.forEach { (id, courses) -> published[id] = published[id].orEmpty() + courses }
        local.copy(
            scaleMax = if (local.semesterInputs.isEmpty() && local.priorSemesters.isEmpty() &&
                local.scaleMax == DEFAULT_GRADE_POINT_SCALE) incoming.scaleMax else local.scaleMax,
            semesterInputs = inputs,
            publishedCourses = published,
            publishedSemesters = incoming.publishedSemesters + local.publishedSemesters,
            semesterSummaries = incoming.semesterSummaries + local.semesterSummaries,
            priorSemesters = (local.priorSemesters + incoming.priorSemesters).distinctBy { it.id },
            examHistory = listOfNotNull(local.examHistory, incoming.examHistory).maxByOrNull { it.readAt },
        )
    }

    private fun mutateAccount(
        profileId: String,
        transform: (AccountCreditsState) -> AccountCreditsState,
    ): AccountCreditsState = synchronized(lock) {
        val accountKey = resolveCreditAccountKey(profileId)
        val currentMap = accountsFlow.value.toMutableMap()
        val existing = currentMap[accountKey] ?: AccountCreditsState(accountKey = accountKey)
        val updated = transform(existing)
        if (updated == AccountCreditsState(accountKey = accountKey)) {
            currentMap.remove(accountKey)
        } else {
            currentMap[accountKey] = updated
        }
        val encoded = CreditsGpaJsonCodec.encode(currentMap).toByteArray(StandardCharsets.UTF_8)
        writeBytes(encoded)
        accountsFlow.value = currentMap
        updated
    }

    private fun rebuildSemesterSummary(
        profileId: String,
        state: AccountCreditsState,
        knownCourseCodes: Set<String> = emptySet(),
        preserveExistingPublishedCreditsOnEmptyKnown: Boolean = false,
    ): AccountCreditsState {
        val publishedMap = state.publishedCourses[profileId].orEmpty()
        val scenarioMap = state.semesterInputs[profileId].orEmpty()
        val publishedSem = state.publishedSemesters[profileId]
        val normalizedKnown = knownCourseCodes.map(::normalizeCourseCode).filter { it.isNotEmpty() }.toSet()
        val allCodes = (publishedMap.keys + scenarioMap.keys + normalizedKnown).sorted()
        val resolved = allCodes.map { code ->
            val syntheticCourse = Course(
                id = courseKey(profileId, code),
                profileId = profileId,
                code = code,
                name = code,
                type = CourseType.OTHER,
            )
            resolveCourseAcademicInfo(
                course = syntheticCourse,
                publishedMeta = publishedMap[code],
                studentScenario = scenarioMap[code],
                scaleMax = state.scaleMax,
            )
        }
        val eval = evaluateSgpa(resolved, publishedSem, state.scaleMax)
        val explicitPublishedCredits = publishedSem?.earnedCredits ?: publishedSem?.registeredCredits
        val summaryPublishedCredits = when {
            normalizedKnown.isNotEmpty() -> eval.publishedCredits
            explicitPublishedCredits != null -> explicitPublishedCredits
            preserveExistingPublishedCreditsOnEmptyKnown && publishedMap.isNotEmpty() ->
                state.semesterSummaries[profileId]?.publishedCredits
            else -> null
        }
        val semesterNum = publishedSem?.semester ?: extractSemesterFromProfileId(profileId)
        val updatedSummaries = state.semesterSummaries.toMutableMap()
        val hasGpaData = eval.estimatedSgpa != null ||
            eval.publishedSgpa != null ||
            eval.gpaCreditDenominator > CREDITS_EPSILON ||
            eval.outOfScaleCount > 0 ||
            (summaryPublishedCredits != null && summaryPublishedCredits > CREDITS_EPSILON)
        if (semesterNum != null && hasGpaData) {
            updatedSummaries[profileId] = AccountSemesterScenarioSummary(
                profileId = profileId,
                semester = semesterNum,
                publishedSgpa = eval.publishedSgpa,
                publishedCredits = summaryPublishedCredits,
                estimatedSgpa = eval.estimatedSgpa,
                estimatedGpaCredits = eval.gpaCreditDenominator.takeIf { it > CREDITS_EPSILON },
                estimatedTotalCredits = eval.totalAssignedCredits.takeIf { eval.totalAssignedCredits > 0.0 || eval.zeroCreditCourseCount > 0 },
                estimatedWeightedPoints = eval.weightedGradePointSum.takeIf { eval.gpaCreditDenominator > CREDITS_EPSILON },
                hasStudentEnteredInputs = eval.hasStudentEnteredInputs,
                hasOutOfScaleInputs = eval.outOfScaleCount > 0,
                updatedAt = clockMillis(),
            )
        } else {
            updatedSummaries.remove(profileId)
        }
        return state.copy(semesterSummaries = updatedSummaries)
    }

    companion object {
        fun forDirectoryFile(file: File, clockMillis: () -> Long = { System.currentTimeMillis() }): CreditsGpaFileStore =
            CreditsGpaFileStore(
                readBytes = { if (file.exists()) file.readBytes() else null },
                writeBytes = { bytes ->
                    file.parentFile?.mkdirs()
                    val temp = File(file.parentFile, "${file.name}.tmp")
                    temp.writeBytes(bytes)
                    if (!temp.renameTo(file)) {
                        file.writeBytes(bytes)
                        temp.delete()
                    }
                },
                deleteStorage = { file.delete() },
                clockMillis = clockMillis,
            )
    }
}

/**
 * Android application wrapper around [CreditsGpaFileStore], isolated per
 * [PortalSyncEnvironment.databaseName] and stored in `noBackupFilesDir` via [AtomicFile].
 */
internal object CreditsGpaStore {
    private val instancesLock = Any()
    private val instances = HashMap<String, CreditsGpaFileStore>()

    private fun storeFor(context: Context): CreditsGpaFileStore {
        val dbName = PortalSyncEnvironment.databaseName()
        val appContext = context.applicationContext
        val key = "${appContext.noBackupFilesDir.absolutePath}|$dbName"
        return synchronized(instancesLock) {
            instances.getOrPut(key) {
                val hash = MessageDigest.getInstance("SHA-256")
                    .digest(dbName.toByteArray(StandardCharsets.UTF_8))
                    .take(16)
                    .joinToString("") { "%02x".format(Locale.ROOT, it) }
                val file = appContext.noBackupFilesDir.resolve("phase11-credits-v1-$hash.json")
                val atomic = AtomicFile(file)
                CreditsGpaFileStore(
                    readBytes = {
                        if (atomic.baseFile.exists()) atomic.readFully() else null
                    },
                    writeBytes = { bytes ->
                        val stream = atomic.startWrite()
                        try {
                            stream.write(bytes)
                            atomic.finishWrite(stream)
                        } catch (e: Exception) {
                            atomic.failWrite(stream)
                            throw e
                        }
                    },
                    deleteStorage = {
                        atomic.delete()
                    },
                    clockMillis = { PortalSyncEnvironment.clock().millis() },
                )
            }
        }
    }

    private val targetDispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1)
    private val targetWrites = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + targetDispatcher
    )

    suspend fun backupState(context: Context, profileId: String): AccountCreditsState =
        kotlinx.coroutines.withContext(targetDispatcher) { getAccountState(context, profileId) }

    suspend fun mergeBackup(context: Context, profileId: String, state: AccountCreditsState) =
        kotlinx.coroutines.withContext(targetDispatcher) { storeFor(context).mergeBackup(profileId, state) }

    fun saveTarget(context: Context, profileId: String, code: String, see: Double?, manual: String?) {
        val store = storeFor(context)
        targetWrites.launch {
            try {
                store.saveTarget(profileId, code, see, manual)
            } catch (_: java.io.IOException) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Couldn’t save target", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun saveExamHistory(context: Context, profileId: String, history: ExamHistory) =
        storeFor(context).saveExamHistory(profileId, history)

    fun observeAccountState(context: Context, profileId: String): Flow<AccountCreditsState> =
        storeFor(context).observeAccountState(resolveCreditAccountKey(profileId))

    fun getAccountState(context: Context, profileId: String): AccountCreditsState =
        storeFor(context).getAccountState(resolveCreditAccountKey(profileId))

    fun saveCourseScenario(
        context: Context,
        profileId: String,
        courseCode: String,
        credits: Double?,
        gradePoint: Double?,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState = storeFor(context).saveCourseScenario(profileId, courseCode, credits, gradePoint, knownCourseCodes)

    fun resetSemesterScenario(
        context: Context,
        profileId: String,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState =
        storeFor(context).resetSemesterScenario(profileId, knownCourseCodes)

    fun setScaleMax(context: Context, profileId: String, scaleMax: Double): AccountCreditsState =
        storeFor(context).setScaleMax(profileId, scaleMax)

    fun savePriorSemester(
        context: Context,
        profileId: String,
        entry: PriorSemesterScenarioEntry,
    ): AccountCreditsState = storeFor(context).savePriorSemester(profileId, entry)

    fun deletePriorSemester(
        context: Context,
        profileId: String,
        priorId: String,
    ): AccountCreditsState = storeFor(context).deletePriorSemester(profileId, priorId)

    fun savePublishedCourses(
        context: Context,
        profileId: String,
        entries: List<PublishedCourseAcademicMeta>,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState = storeFor(context).savePublishedCourses(profileId, entries, knownCourseCodes)

    fun savePublishedSemester(
        context: Context,
        meta: PublishedSemesterAcademicMeta,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState = storeFor(context).savePublishedSemester(meta, knownCourseCodes)

    fun clearPublishedForSemester(
        context: Context,
        profileId: String,
        knownCourseCodes: Set<String> = emptySet(),
    ): AccountCreditsState = storeFor(context).clearPublishedForSemester(profileId, knownCourseCodes)

    internal fun reloadForTests(context: Context) {
        storeFor(context).reload()
    }

    internal fun clearForTests(context: Context) {
        storeFor(context).clearAll()
    }
}
