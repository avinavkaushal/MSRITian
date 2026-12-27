package dev.msritian.backup

import dev.msritian.credits.AccountCreditsState
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.PortalSectionStatus
import dev.msritian.data.PortalSyncStatus
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.TimetableEntry
import dev.msritian.data.courseKey
import dev.msritian.data.isPortal
import dev.msritian.data.normalizePlanLocation
import dev.msritian.data.normalizeProfileBranch
import dev.msritian.data.normalizeProfileSection
import dev.msritian.data.normalizeTimetableBatch
import dev.msritian.data.normalizeTimetableRoom
import dev.msritian.data.parseSlotDateOrNull
import dev.msritian.data.portalPlanItemId
import dev.msritian.data.portalTimetableEntryId
import dev.msritian.data.validateCourse
import dev.msritian.data.validatePlanFields
import dev.msritian.data.validateProfileMetadata
import dev.msritian.data.validateTimetableFields
import dev.msritian.ui.normalizeUsn
import dev.msritian.ui.portalAccountId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal class BackupException(message: String) : IllegalArgumentException(message)

internal data class SemesterBackupData(
    val profile: Profile,
    val courses: List<CourseSnapshot>,
    val timetable: List<TimetableEntry>,
    val plans: List<PlanItem>,
    val syncStatus: PortalSyncStatus?,
    val changes: List<SmartTimetableOverride> = emptyList(),
)

internal data class BackupExportSummary(
    val semesterCount: Int,
    val courseCount: Int,
    val timetableCount: Int,
    val planCount: Int,
    val byteCount: Int,
)

internal data class BackupRestoreSummary(
    val semestersRestored: Int,
    val coursesAdded: Int,
    val coursesUpdated: Int,
    val coursesPreserved: Int,
    val timetableAdded: Int,
    val plansAdded: Int,
    val selectedProfileId: String?,
)

internal data class DecodedBackupPayload(
    val exportedAtMillis: Long,
    val activeSemester: Int?,
    val semesters: List<SemesterBackupData>,
    val credits: AccountCreditsState? = null,
)

internal object LocalBackupEngine {
    const val BACKUP_FORMAT = "msritian-local-backup"
    const val BACKUP_VERSION = 1
    const val PAYLOAD_SCHEMA_VERSION = 3
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_ALGORITHM = "AES/GCM/NoPadding"
    const val DEFAULT_KDF_ITERATIONS = 120_000
    const val MIN_KDF_ITERATIONS = 100_000
    const val MAX_KDF_ITERATIONS = 1_000_000
    const val USN_VERIFIER_ITERATIONS = 10_000
    const val MIN_PASSPHRASE_LENGTH = 8
    const val MAX_PASSPHRASE_LENGTH = 128
    const val MAX_BACKUP_FILE_BYTES = 4 * 1024 * 1024
    const val MAX_UNCOMPRESSED_JSON_BYTES = 8 * 1024 * 1024
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val AES_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val random = SecureRandom()
    private val ACCOUNT_ID_REGEX = Regex("^[a-f0-9]{32}$")

    fun validateNewPassphrase(passphrase: CharArray, confirm: CharArray) {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            throw BackupException("Use a passphrase with at least $MIN_PASSPHRASE_LENGTH characters.")
        }
        if (passphrase.size > MAX_PASSPHRASE_LENGTH) {
            throw BackupException("Use a passphrase up to $MAX_PASSPHRASE_LENGTH characters.")
        }
        if (passphrase.all { it.isWhitespace() }) {
            throw BackupException("Passphrase cannot be blank.")
        }
        if (!passphrase.contentEquals(confirm)) {
            throw BackupException("Passphrases do not match.")
        }
    }

    fun sealEncryptedBackup(
        accountId: String,
        accountUsn: String,
        activeProfileId: String?,
        semesters: List<SemesterBackupData>,
        passphrase: CharArray,
        exportedAtMillis: Long,
        today: LocalDate = LocalDate.now(),
        iterations: Int = DEFAULT_KDF_ITERATIONS,
        credits: AccountCreditsState? = null,
    ): Pair<ByteArray, BackupExportSummary> {
        if (!accountId.matches(ACCOUNT_ID_REGEX)) {
            throw BackupException("Sign in before creating a backup.")
        }
        val normalizedUsn = normalizeUsn(accountUsn)
        if (normalizedUsn.isBlank()) {
            throw BackupException("Sign in before creating a backup.")
        }
        if (passphrase.size !in MIN_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH || passphrase.all { it.isWhitespace() }) {
            throw BackupException("Use a passphrase of $MIN_PASSPHRASE_LENGTH to $MAX_PASSPHRASE_LENGTH characters.")
        }
        if (semesters.isEmpty()) {
            throw BackupException("Sync at least one semester before exporting a backup.")
        }
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS)

        val scopedSemesters = semesters
            .sortedBy { it.profile.semester }
        val seenSemesters = HashSet<Int>(scopedSemesters.size)
        for (sem in scopedSemesters) {
            val profile = sem.profile
            if (profile.demo || !profile.isPortal || portalAccountId(profile.id) != accountId) {
                throw BackupException("Only active account semesters can be backed up.")
            }
            if (profile.semester !in 1..12 || !seenSemesters.add(profile.semester)) {
                throw BackupException("Duplicate or invalid semester ${profile.semester} in local records.")
            }
            validateSemesterDataForBackup(sem, today)
        }

        val activeSemester = activeProfileId
            ?.let { id -> scopedSemesters.firstOrNull { it.profile.id == id }?.profile?.semester }
            ?: scopedSemesters.maxOf { it.profile.semester }

        val verifierSalt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val verifierHash = deriveUsnVerifier(normalizedUsn, verifierSalt, USN_VERIFIER_ITERATIONS)
        val payloadJson = encodePayloadJson(
            exportedAtMillis = exportedAtMillis,
            activeSemester = activeSemester,
            verifierSalt = verifierSalt,
            verifierHash = verifierHash,
            semesters = scopedSemesters,
            credits = credits,
        )
        val payloadBytes = payloadJson.toByteArray(Charsets.UTF_8)
        if (payloadBytes.size > MAX_UNCOMPRESSED_JSON_BYTES) throw BackupException("Backup data is too large.")
        val compressed = gzipCompress(payloadBytes)
        if (compressed.size > MAX_BACKUP_FILE_BYTES - 2048) {
            throw BackupException("Backup size exceeds the local backup limit.")
        }

        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val ivB64 = Base64.getEncoder().encodeToString(iv)
        val aad = envelopeAad(BACKUP_VERSION, iterations, saltB64, ivB64)

        val keyBytes = deriveAesKeyBytes(passphrase, salt, iterations)
        val ciphertext = try {
            val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(compressed)
        } finally {
            keyBytes.fill(0)
        }

        val envelope = BackupJsonCodec.obj(
            "format" to BackupJsonCodec.str(BACKUP_FORMAT),
            "version" to BackupJsonCodec.num(BACKUP_VERSION),
            "kdf" to BackupJsonCodec.str(KDF_ALGORITHM),
            "iterations" to BackupJsonCodec.num(iterations),
            "salt" to BackupJsonCodec.str(saltB64),
            "cipher" to BackupJsonCodec.str(CIPHER_ALGORITHM),
            "iv" to BackupJsonCodec.str(ivB64),
            "payload" to BackupJsonCodec.str(Base64.getEncoder().encodeToString(ciphertext)),
        )
        val outBytes = BackupJsonCodec.encode(envelope).toByteArray(Charsets.UTF_8)
        if (outBytes.size > MAX_BACKUP_FILE_BYTES) {
            throw BackupException("Backup size exceeds the local backup limit.")
        }

        val summary = BackupExportSummary(
            semesterCount = scopedSemesters.size,
            courseCount = scopedSemesters.sumOf { it.courses.size },
            timetableCount = scopedSemesters.sumOf { it.timetable.size },
            planCount = scopedSemesters.sumOf { it.plans.size },
            byteCount = outBytes.size,
        )
        return outBytes to summary
    }

    fun unsealAndValidateBackup(
        bytes: ByteArray,
        accountId: String,
        accountUsn: String,
        passphrase: CharArray,
        today: LocalDate = LocalDate.now(),
    ): DecodedBackupPayload {
        if (!accountId.matches(ACCOUNT_ID_REGEX)) {
            throw BackupException("Sign in before restoring a backup.")
        }
        val normalizedUsn = normalizeUsn(accountUsn)
        if (normalizedUsn.isBlank()) {
            throw BackupException("Sign in before restoring a backup.")
        }
        if (passphrase.isEmpty() || passphrase.size > MAX_PASSPHRASE_LENGTH) {
            throw BackupException("Enter the backup passphrase.")
        }
        if (bytes.isEmpty() || bytes.size > MAX_BACKUP_FILE_BYTES) {
            throw BackupException("Selected file is empty or exceeds the maximum backup size.")
        }

        val envelope = try {
            BackupJsonCodec.parse(bytes.decodeToString()).asObj()
        } catch (_: Exception) {
            throw BackupException("Selected file is not a valid MSRITian backup.")
        }

        val format = runCatching { envelope.req("format").asStr() }.getOrNull()
        val version = runCatching { envelope.req("version").asInt() }.getOrNull()
        val kdf = runCatching { envelope.req("kdf").asStr() }.getOrNull()
        val cipherAlg = runCatching { envelope.req("cipher").asStr() }.getOrNull()
        val iterations = runCatching { envelope.req("iterations").asInt() }.getOrNull()
        val saltB64 = runCatching { envelope.req("salt").asStr() }.getOrNull()
        val ivB64 = runCatching { envelope.req("iv").asStr() }.getOrNull()
        val payloadB64 = runCatching { envelope.req("payload").asStr() }.getOrNull()

        if (format != BACKUP_FORMAT || version != BACKUP_VERSION) {
            throw BackupException("Unsupported backup file format or version.")
        }
        if (kdf != KDF_ALGORITHM || cipherAlg != CIPHER_ALGORITHM ||
            iterations == null || iterations !in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS
        ) {
            throw BackupException("Unsupported encryption parameters in backup file.")
        }
        if (saltB64 == null || ivB64 == null || payloadB64 == null) {
            throw BackupException("Corrupted backup envelope.")
        }

        val salt = runCatching { Base64.getDecoder().decode(saltB64) }.getOrNull()
        val iv = runCatching { Base64.getDecoder().decode(ivB64) }.getOrNull()
        val ciphertext = runCatching { Base64.getDecoder().decode(payloadB64) }.getOrNull()
        if (salt == null || salt.size != SALT_BYTES || iv == null || iv.size != IV_BYTES ||
            ciphertext == null || ciphertext.size < 16
        ) {
            throw BackupException("Corrupted backup envelope.")
        }

        val aad = envelopeAad(version, iterations, saltB64, ivB64)
        val keyBytes = deriveAesKeyBytes(passphrase, salt, iterations)
        val compressed = try {
            val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            throw BackupException("Incorrect passphrase or tampered backup file.")
        } catch (_: Exception) {
            throw BackupException("Could not decrypt backup file.")
        } finally {
            keyBytes.fill(0)
        }

        val rawJsonBytes = try {
            gzipDecompressBounded(compressed)
        } finally {
            compressed.fill(0)
        }
        val payloadObj = try {
            BackupJsonCodec.parse(rawJsonBytes.decodeToString()).asObj()
        } catch (_: Exception) {
            throw BackupException("Backup payload is malformed.")
        } finally {
            rawJsonBytes.fill(0)
        }

        return parseAndValidatePayload(
            root = payloadObj,
            targetAccountId = accountId,
            normalizedUsn = normalizedUsn,
            today = today,
        )
    }

    private fun validateSemesterDataForBackup(sem: SemesterBackupData, today: LocalDate) {
        val p = sem.profile
        require(p.name.isNotBlank() && p.name.length <= 60) { "Invalid profile name." }
        validateProfileMetadata(p.branch, p.section)
        require(sem.courses.distinctBy { it.course.code.trim().uppercase(Locale.ROOT) }.size == sem.courses.size) {
            "Duplicate course codes in semester ${p.semester}."
        }
        val courseIds = HashSet<String>(sem.courses.size)
        for (snapshot in sem.courses) {
            validateCourse(p.id, snapshot, today, allowFutureSlots = true)
            courseIds += snapshot.course.id
        }
        for (entry in sem.timetable) {
            require(entry.profileId == p.id && entry.courseId in courseIds) {
                "Timetable references unknown course."
            }
            validateTimetableFields(
                dayOfWeek = entry.dayOfWeek,
                startMinute = entry.startMinute,
                endMinute = entry.endMinute,
                normalizedRoom = normalizeTimetableRoom(entry.room),
                source = entry.source,
                normalizedDate = entry.date,
                normalizedBatch = normalizeTimetableBatch(entry.batch),
            )
        }
        for (plan in sem.plans) {
            require(plan.profileId == p.id) { "Plan belongs to another profile." }
            require(plan.courseId == null || plan.courseId in courseIds) {
                "Plan references unknown course."
            }
            validatePlanFields(
                title = plan.title,
                date = plan.date,
                minute = plan.minute,
                endMinute = plan.endMinute,
                normalizedLocation = normalizePlanLocation(plan.location),
            )
        }
    }

    private fun encodePayloadJson(
        exportedAtMillis: Long,
        activeSemester: Int,
        verifierSalt: ByteArray,
        verifierHash: ByteArray,
        semesters: List<SemesterBackupData>,
        credits: AccountCreditsState?,
    ): String {
        val semesterValues = semesters.map { sem ->
            val p = sem.profile
            val codeByCourseId = sem.courses.associate { it.course.id to it.course.code }

            val coursesJson = sem.courses.map { snapshot ->
                val c = snapshot.course
                BackupJsonCodec.obj(
                    "code" to BackupJsonCodec.str(c.code),
                    "name" to BackupJsonCodec.str(c.name),
                    "type" to BackupJsonCodec.str(c.type.name),
                    "attendanceIssue" to BackupJsonCodec.str(c.attendanceIssue),
                    "marksStale" to BackupJsonCodec.bool(c.marksStale),
                    "countsVerified" to BackupJsonCodec.bool(c.countsVerified),
                    "present" to BackupJsonCodec.num(c.present),
                    "absent" to BackupJsonCodec.num(c.absent),
                    "conducted" to BackupJsonCodec.num(c.conducted),
                    "reportedPercent" to BackupJsonCodec.num(c.reportedPercent),
                    "threshold" to BackupJsonCodec.num(c.threshold),
                    "equalWeight" to BackupJsonCodec.bool(c.equalWeight),
                    "finalCie" to BackupJsonCodec.num(c.finalCie),
                    "maxCie" to BackupJsonCodec.num(c.maxCie),
                    "sourceDate" to BackupJsonCodec.str(c.sourceDate),
                    "savedAt" to BackupJsonCodec.num(c.savedAt),
                    "assessments" to BackupJsonCodec.arr(snapshot.assessments.map { a ->
                        BackupJsonCodec.obj(
                            "key" to BackupJsonCodec.str(a.key),
                            "label" to BackupJsonCodec.str(a.label),
                            "category" to BackupJsonCodec.str(a.category),
                            "publication" to BackupJsonCodec.str(a.publication.name),
                            "marks" to BackupJsonCodec.num(a.marks),
                            "maximum" to BackupJsonCodec.num(a.maximum),
                            "average" to BackupJsonCodec.num(a.average),
                        )
                    }),
                    "slots" to BackupJsonCodec.arr(snapshot.slots.map { s ->
                        BackupJsonCodec.obj(
                            "date" to BackupJsonCodec.str(s.date),
                            "startMinute" to BackupJsonCodec.num(s.startMinute),
                            "endMinute" to BackupJsonCodec.num(s.endMinute),
                            "present" to BackupJsonCodec.bool(s.present),
                            "occurrence" to BackupJsonCodec.num(s.occurrence),
                            "inferredTime" to BackupJsonCodec.bool(s.inferredTime),
                        )
                    }),
                )
            }

            val timetableJson = sem.timetable.mapNotNull { t ->
                val courseCode = codeByCourseId[t.courseId] ?: return@mapNotNull null
                BackupJsonCodec.obj(
                    "id" to BackupJsonCodec.str(t.id),
                    "courseCode" to BackupJsonCodec.str(courseCode),
                    "dayOfWeek" to BackupJsonCodec.num(t.dayOfWeek),
                    "startMinute" to BackupJsonCodec.num(t.startMinute),
                    "endMinute" to BackupJsonCodec.num(t.endMinute),
                    "room" to BackupJsonCodec.str(t.room),
                    "savedAt" to BackupJsonCodec.num(t.savedAt),
                    "source" to BackupJsonCodec.str(t.source.name),
                    "date" to BackupJsonCodec.str(t.date),
                    "batch" to BackupJsonCodec.str(t.batch),
                )
            }

            val plansJson = sem.plans.map { item ->
                val courseCode = item.courseId?.let { codeByCourseId[it] }
                BackupJsonCodec.obj(
                    "id" to BackupJsonCodec.str(item.id),
                    "kind" to BackupJsonCodec.str(item.kind.name),
                    "title" to BackupJsonCodec.str(item.title),
                    "date" to BackupJsonCodec.str(item.date),
                    "minute" to BackupJsonCodec.num(item.minute),
                    "courseCode" to BackupJsonCodec.str(courseCode),
                    "completed" to BackupJsonCodec.bool(item.completed),
                    "source" to BackupJsonCodec.str(item.source.name),
                    "endMinute" to BackupJsonCodec.num(item.endMinute),
                    "location" to BackupJsonCodec.str(item.location),
                )
            }

            val syncStatusJson = sem.syncStatus?.let { st ->
                BackupJsonCodec.obj(
                    "timetableStatus" to BackupJsonCodec.str(st.timetableStatus.name),
                    "timetableSyncedAt" to BackupJsonCodec.num(st.timetableSyncedAt),
                    "eventsStatus" to BackupJsonCodec.str(st.eventsStatus.name),
                    "eventsSyncedAt" to BackupJsonCodec.num(st.eventsSyncedAt),
                    "timetableScopeStart" to BackupJsonCodec.str(st.timetableScopeStart),
                    "timetableScopeEnd" to BackupJsonCodec.str(st.timetableScopeEnd),
                    "eventsStartDate" to BackupJsonCodec.str(st.eventsStartDate),
                    "eventsEndDate" to BackupJsonCodec.str(st.eventsEndDate),
                )
            }

            BackupJsonCodec.obj(
                "semester" to BackupJsonCodec.num(p.semester),
                "name" to BackupJsonCodec.str(p.name),
                "branch" to BackupJsonCodec.str(p.branch),
                "section" to BackupJsonCodec.str(p.section),
                "portalSyncStatus" to syncStatusJson,
                "courses" to BackupJsonCodec.arr(coursesJson),
                "changes" to BackupJsonCodec.str(encodeChanges(sem)),
                "timetable" to BackupJsonCodec.arr(timetableJson),
                "plans" to BackupJsonCodec.arr(plansJson),
            )
        }

        val root = BackupJsonCodec.obj(
            "schemaVersion" to BackupJsonCodec.num(PAYLOAD_SCHEMA_VERSION),
            "exportedAt" to BackupJsonCodec.num(exportedAtMillis),
            "activeSemester" to BackupJsonCodec.num(activeSemester),
            "usnVerifier" to BackupJsonCodec.obj(
                "salt" to BackupJsonCodec.str(Base64.getEncoder().encodeToString(verifierSalt)),
                "iterations" to BackupJsonCodec.num(USN_VERIFIER_ITERATIONS),
                "hash" to BackupJsonCodec.str(Base64.getEncoder().encodeToString(verifierHash)),
            ),
            "credits" to BackupJsonCodec.str(encodeCredits(credits, semesters)),
            "semesters" to BackupJsonCodec.arr(semesterValues),
        )
        return BackupJsonCodec.encode(root)
    }

    private fun parseAndValidatePayload(
        root: JsonValue.Obj,
        targetAccountId: String,
        normalizedUsn: String,
        today: LocalDate,
    ): DecodedBackupPayload {
        val schemaVersion = runCatching { root.req("schemaVersion").asInt() }.getOrNull()
        if (schemaVersion == null || schemaVersion !in 1..PAYLOAD_SCHEMA_VERSION) {
            throw BackupException("Unsupported backup payload version.")
        }
        val exportedAt = runCatching { root.req("exportedAt").asLong() }.getOrElse {
            throw BackupException("Backup timestamp is invalid.")
        }
        if (exportedAt < 0L) {
            throw BackupException("Backup timestamp is invalid.")
        }
        val activeSemester = runCatching { root.optInt("activeSemester") }.getOrElse {
            throw BackupException("Active semester field is invalid.")
        }?.takeIf { it in 1..12 }

        val verifierObj = runCatching { root.req("usnVerifier").asObj() }.getOrElse {
            throw BackupException("Backup account verifier is missing.")
        }
        val vSalt = runCatching {
            Base64.getDecoder().decode(verifierObj.req("salt").asStr())
        }.getOrNull()
        val vIter = runCatching { verifierObj.req("iterations").asInt() }.getOrNull()
        val vHash = runCatching {
            Base64.getDecoder().decode(verifierObj.req("hash").asStr())
        }.getOrNull()
        if (vSalt == null || vSalt.size != SALT_BYTES || vIter == null || vIter !in 1_000..100_000 ||
            vHash == null || vHash.size != 32
        ) {
            throw BackupException("Backup account verifier is corrupted.")
        }
        val expectedHash = deriveUsnVerifier(normalizedUsn, vSalt, vIter)
        if (!MessageDigest.isEqual(expectedHash, vHash)) {
            throw BackupException("This backup belongs to a different USN.")
        }

        val semestersArr = runCatching { root.req("semesters").asArr().items }.getOrElse {
            throw BackupException("Backup semester list is invalid.")
        }
        if (semestersArr.isEmpty() || semestersArr.size > 12) {
            throw BackupException("Backup must contain between 1 and 12 semesters.")
        }

        val seenSemesters = HashSet<Int>(semestersArr.size)
        val parsedSemesters = ArrayList<SemesterBackupData>(semestersArr.size)

        for (rawSem in semestersArr) {
            val semObj = try {
                rawSem.asObj()
            } catch (_: Exception) {
                throw BackupException("Invalid semester entry in backup.")
            }
            val parsed = parseSemesterObj(semObj, targetAccountId, today, schemaVersion)
            if (!seenSemesters.add(parsed.profile.semester)) {
                throw BackupException("Duplicate semester ${parsed.profile.semester} in backup.")
            }
            parsedSemesters += parsed
        }

        return DecodedBackupPayload(
            exportedAtMillis = exportedAt,
            activeSemester = activeSemester,
            semesters = parsedSemesters.sortedBy { it.profile.semester },
            credits = if (schemaVersion == 1) null else try {
                decodeCredits(root.req("credits").asStr(), parsedSemesters)
            } catch (_: Exception) {
                throw BackupException("Invalid GPA data in backup.")
            },
        )
    }

    private fun parseSemesterObj(
        semObj: JsonValue.Obj,
        targetAccountId: String,
        today: LocalDate,
        schemaVersion: Int,
    ): SemesterBackupData {
        return try {
            val semester = semObj.req("semester").asInt()
            require(semester in 1..12) { "Invalid semester number $semester." }
            val name = semObj.req("name").asStr().trim()
            require(
                name.isNotBlank() &&
                    name.length <= 60 &&
                    name.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() },
            ) {
                "Invalid profile name."
            }
            val branch = normalizeProfileBranch(semObj.optStr("branch"))
            val section = normalizeProfileSection(semObj.optStr("section"))
            validateProfileMetadata(branch, section)

            val profileId = "portal-$targetAccountId-$semester"
            val profile = Profile(
                id = profileId,
                name = name,
                semester = semester,
                section = section,
                demo = false,
                branch = branch,
            )

            val coursesArr = semObj.req("courses").asArr().items
            require(coursesArr.size in 0..24) { "Invalid course count for Semester $semester." }
            val snapshots = ArrayList<CourseSnapshot>(coursesArr.size)
            val courseIdByCode = HashMap<String, String>(coursesArr.size)

            for (rawCourse in coursesArr) {
                val cObj = rawCourse.asObj()
                val code = cObj.req("code").asStr().trim().uppercase(Locale.ROOT)
                val courseId = courseKey(profileId, code)
                require(!courseIdByCode.containsKey(code)) { "Duplicate course code $code." }
                courseIdByCode[code] = courseId

                val course = Course(
                    id = courseId,
                    profileId = profileId,
                    code = code,
                    name = cObj.req("name").asStr().trim(),
                    type = CourseType.valueOf(cObj.req("type").asStr()),
                    attendanceIssue = cObj.optStr("attendanceIssue"),
                    marksStale = schemaVersion >= 3 && cObj.req("marksStale").asBool(),
                    countsVerified = schemaVersion >= 3 && cObj.req("countsVerified").asBool(),
                    present = cObj.optInt("present"),
                    absent = cObj.optInt("absent"),
                    conducted = cObj.optInt("conducted"),
                    reportedPercent = cObj.optDouble("reportedPercent"),
                    threshold = cObj.req("threshold").asDouble(),
                    equalWeight = cObj.req("equalWeight").asBool(),
                    finalCie = cObj.optDouble("finalCie"),
                    maxCie = cObj.optDouble("maxCie"),
                    sourceDate = cObj.optStr("sourceDate")?.trim()?.takeIf {
                        it.isNotEmpty() &&
                            it.length <= 64 &&
                            it.none { ch -> ch.isISOControl() || Character.getType(ch) == Character.FORMAT.toInt() }
                    },
                    savedAt = cObj.optLong("savedAt")?.coerceAtLeast(0L) ?: 0L,
                )
                val assessments = cObj.req("assessments").asArr().items.map { rawA ->
                    val aObj = rawA.asObj()
                    Assessment(
                        courseId = courseId,
                        key = aObj.req("key").asStr(),
                        label = aObj.req("label").asStr().trim(),
                        category = aObj.req("category").asStr().trim(),
                        publication = Publication.valueOf(aObj.req("publication").asStr()),
                        marks = aObj.optDouble("marks"),
                        maximum = aObj.optDouble("maximum"),
                        average = aObj.optDouble("average"),
                    )
                }
                val slots = cObj.req("slots").asArr().items.map { rawS ->
                    val sObj = rawS.asObj()
                    AttendanceSlot(
                        courseId = courseId,
                        date = sObj.req("date").asStr().trim(),
                        startMinute = sObj.req("startMinute").asInt(),
                        endMinute = sObj.req("endMinute").asInt(),
                        present = sObj.req("present").asBool(),
                        occurrence = sObj.optInt("occurrence") ?: 0,
                        inferredTime = schemaVersion >= 3 && sObj.req("inferredTime").asBool(),
                    )
                }
                val snapshot = CourseSnapshot(course = course, assessments = assessments, slots = slots)
                validateCourse(profileId, snapshot, today, allowFutureSlots = true)
                snapshots += snapshot
            }

            val sourceIds = mutableMapOf<String, String>()
            val seenTimetableIds = HashSet<String>()
            val timetableItems = semObj.req("timetable").asArr().items.map { rawT ->
                val tObj = rawT.asObj()
                val courseCode = tObj.req("courseCode").asStr().trim().uppercase(Locale.ROOT)
                val courseId = requireNotNull(courseIdByCode[courseCode]) {
                    "Timetable entry references missing course $courseCode."
                }
                val source = EntrySource.valueOf(tObj.req("source").asStr())
                val dayOfWeek = tObj.req("dayOfWeek").asInt()
                val startMinute = tObj.req("startMinute").asInt()
                val endMinute = tObj.req("endMinute").asInt()
                val room = normalizeTimetableRoom(tObj.optStr("room"))
                val date = tObj.optStr("date")?.trim()?.takeIf { it.isNotEmpty() }
                val batch = normalizeTimetableBatch(tObj.optStr("batch"))
                validateTimetableFields(
                    dayOfWeek = dayOfWeek,
                    startMinute = startMinute,
                    endMinute = endMinute,
                    normalizedRoom = room,
                    source = source,
                    normalizedDate = date,
                    normalizedBatch = batch,
                )
                val rawId = tObj.req("id").asStr().trim()
                require(rawId.isNotBlank() && rawId.length <= 160) { "Invalid timetable ID." }
                val resolvedId = if (source == EntrySource.PORTAL) {
                    portalTimetableEntryId(profileId, courseCode, dayOfWeek, startMinute, endMinute, date, batch)
                } else {
                    rawId
                }
                require(sourceIds.put(rawId, resolvedId) == null)
                require(seenTimetableIds.add(resolvedId)) { "Duplicate timetable entry ID." }
                TimetableEntry(
                    id = resolvedId,
                    profileId = profileId,
                    courseId = courseId,
                    dayOfWeek = dayOfWeek,
                    startMinute = startMinute,
                    endMinute = endMinute,
                    room = room,
                    savedAt = tObj.optLong("savedAt")?.coerceAtLeast(0L) ?: 0L,
                    source = source,
                    date = date,
                    batch = batch,
                )
            }

            val seenPlanIds = HashSet<String>()
            val planItems = semObj.req("plans").asArr().items.map { rawP ->
                val pObj = rawP.asObj()
                val rawId = pObj.req("id").asStr().trim()
                require(rawId.isNotBlank() && rawId.length <= 160) { "Invalid plan ID." }
                val source = EntrySource.valueOf(pObj.req("source").asStr())
                val kind = PlanKind.valueOf(pObj.req("kind").asStr())
                val title = pObj.req("title").asStr().trim()
                val date = pObj.req("date").asStr().trim()
                val minute = pObj.optInt("minute")
                val endMinute = pObj.optInt("endMinute")
                val location = normalizePlanLocation(pObj.optStr("location"))
                validatePlanFields(title, date, minute, endMinute, location)
                val courseCode = pObj.optStr("courseCode")?.trim()?.uppercase(Locale.ROOT)
                val courseId = if (courseCode != null) {
                    requireNotNull(courseIdByCode[courseCode]) {
                        "Planner item references missing course $courseCode."
                    }
                } else {
                    null
                }
                val resolvedId = rawId
                require(seenPlanIds.add(resolvedId)) { "Duplicate plan item ID." }
                PlanItem(
                    profileId = profileId,
                    id = resolvedId,
                    kind = kind,
                    title = title,
                    date = date,
                    minute = minute,
                    courseId = courseId,
                    completed = pObj.req("completed").asBool(),
                    source = source,
                    endMinute = endMinute,
                    location = location,
                )
            }

            val syncStatus = when (val rawSync = semObj.entries["portalSyncStatus"]) {
                null, JsonValue.Null -> null
                else -> {
                    val sObj = rawSync.asObj()
                    val ttStart = sObj.optStr("timetableScopeStart")?.also {
                        require(parseSlotDateOrNull(it) != null) { "Invalid sync scope date." }
                    }
                    val ttEnd = sObj.optStr("timetableScopeEnd")?.also {
                        require(parseSlotDateOrNull(it) != null) { "Invalid sync scope date." }
                    }
                    val evStart = sObj.optStr("eventsStartDate")?.also {
                        require(parseSlotDateOrNull(it) != null) { "Invalid events scope date." }
                    }
                    val evEnd = sObj.optStr("eventsEndDate")?.also {
                        require(parseSlotDateOrNull(it) != null) { "Invalid events scope date." }
                    }
                    PortalSyncStatus(
                        profileId = profileId,
                        timetableStatus = PortalSectionStatus.valueOf(sObj.req("timetableStatus").asStr()),
                        timetableSyncedAt = sObj.optLong("timetableSyncedAt"),
                        eventsStatus = PortalSectionStatus.valueOf(sObj.req("eventsStatus").asStr()),
                        eventsSyncedAt = sObj.optLong("eventsSyncedAt"),
                        timetableScopeStart = ttStart,
                        timetableScopeEnd = ttEnd,
                        eventsStartDate = evStart,
                        eventsEndDate = evEnd,
                    )
                }
            }

            val sem = SemesterBackupData(
                profile = profile,
                courses = snapshots,
                timetable = timetableItems,
                plans = planItems,
                syncStatus = syncStatus,
            )
            if (schemaVersion == 1) sem else sem.copy(changes = decodeChanges(semObj.req("changes").asStr(), sem, sourceIds))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(e.message ?: "Backup validation failed.")
        }
    }

    private fun envelopeAad(version: Int, iterations: Int, saltB64: String, ivB64: String): ByteArray =
        "$BACKUP_FORMAT:v$version:$KDF_ALGORITHM:$iterations:$saltB64:$CIPHER_ALGORITHM:$ivB64"
            .toByteArray(Charsets.UTF_8)

    private fun deriveAesKeyBytes(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, AES_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun deriveUsnVerifier(normalizedUsn: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = normalizedUsn.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun gzipCompress(raw: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream(raw.size.coerceAtMost(65_536))
        GZIPOutputStream(baos).use { it.write(raw) }
        return baos.toByteArray()
    }

    private fun gzipDecompressBounded(compressed: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        try {
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
                while (true) {
                    val read = gz.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_UNCOMPRESSED_JSON_BYTES) {
                        throw BackupException("Backup payload exceeds maximum allowed decompressed size.")
                    }
                    baos.write(buffer, 0, read)
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (_: Exception) {
            throw BackupException("Corrupted compressed backup payload.")
        } finally {
            buffer.fill(0)
        }
        return baos.toByteArray()
    }

    private fun sha256ShortHex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }
}
