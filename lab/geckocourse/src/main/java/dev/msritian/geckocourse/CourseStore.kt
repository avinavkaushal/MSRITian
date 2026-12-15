package dev.msritian.geckocourse

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import dev.msritian.data.AcademicBatch
import dev.msritian.data.AcademicDatabase
import dev.msritian.data.AcademicRepository
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.Profile
import dev.msritian.geckocourse.PrivateCoursePolicy.DbScope
import dev.msritian.portal.PortalPreview
import kotlinx.coroutines.flow.first
import java.time.Clock

data class SavedProfileRecords(
    val profile: Profile,
    val courses: List<CourseSnapshot>,
)

/**
 * Manages strictly separated file-backed Room databases for Live portal records and
 * Synthetic fixture records, delegating all validation and persistence to the shared
 * [AcademicDatabase] and [AcademicRepository].
 */
object CourseStore {
    const val LIVE_DB_NAME = "geckocourse-live.db"
    const val FIXTURE_DB_NAME = "geckocourse-fixture.db"

    private val databases = mutableMapOf<DbScope, AcademicDatabase>()

    internal var instrumentationMode = false

    fun dbNameFor(scope: DbScope): String = (if (instrumentationMode) "test-" else "") + when (scope) {
        DbScope.LIVE -> LIVE_DB_NAME
        DbScope.FIXTURE -> FIXTURE_DB_NAME
    }

    @Synchronized
    fun openDatabase(context: Context, scope: DbScope): AcademicDatabase {
        databases[scope]?.let { return it }
        val db = Room.databaseBuilder(
            context.applicationContext,
            AcademicDatabase::class.java,
            dbNameFor(scope),
        ).addMigrations(
            AcademicDatabase.MIGRATION_1_2,
            AcademicDatabase.MIGRATION_2_3,
            AcademicDatabase.MIGRATION_3_4,
        ).build()
        databases[scope] = db
        return db
    }

    @Synchronized
    fun closeAll() {
        databases.values.forEach { runCatching { it.close() } }
        databases.clear()
    }

    fun repository(
        context: Context,
        scope: DbScope,
        clock: Clock = Clock.systemDefaultZone(),
    ): AcademicRepository = AcademicRepository(openDatabase(context, scope), clock)

    suspend fun loadAll(context: Context, scope: DbScope): List<SavedProfileRecords> {
        val repo = repository(context, scope)
        val profiles = repo.profiles.first()
        return profiles.map { profile ->
            SavedProfileRecords(profile, repo.courses(profile.id).first())
        }
    }

    suspend fun saveCoursePreview(
        context: Context,
        scope: DbScope,
        preview: PortalPreview,
        semester: Int,
        clock: Clock = Clock.systemDefaultZone(),
    ): AcademicBatch = savePortalPreview(
        context = context,
        scope = scope,
        preview = preview,
        semester = semester,
        isSemester = false,
        clock = clock,
    )

    suspend fun savePortalPreview(
        context: Context,
        scope: DbScope,
        preview: PortalPreview,
        semester: Int,
        isSemester: Boolean,
        clock: Clock = Clock.systemDefaultZone(),
    ): AcademicBatch {
        if (isSemester) {
            require(preview.courses.size in 1..PrivateCoursePolicy.MAX_BATCH_COURSES) {
                "Semester import requires 1 to ${PrivateCoursePolicy.MAX_BATCH_COURSES} courses."
            }
        } else {
            require(preview.courses.size == 1) { "Only single-course import is supported in one-course mode." }
        }
        val db = openDatabase(context, scope)
        val repo = AcademicRepository(db, clock)
        val batch = preview.batch(semester)
        val incomingCodes = batch.courses.map { it.course.code }.toSet()
        db.withTransaction {
            if (isSemester) {
                val existingCodes = queryProfileCourseCodes(db, batch.profile.id)
                val missingCodes = PrivateCoursePolicy.findMissingSavedCodes(existingCodes, incomingCodes)
                require(missingCodes.isEmpty()) {
                    "Previously saved course(s) missing from semester read (${missingCodes.joinToString()}). No courses changed."
                }
            }
            repo.savePortal(batch, preview.readAt)
        }
        return batch
    }

    private fun queryProfileCourseCodes(db: AcademicDatabase, profileId: String): Set<String> {
        val codes = LinkedHashSet<String>()
        db.openHelper.writableDatabase.query(
            "SELECT code FROM courses WHERE profileId = ? ORDER BY code",
            arrayOf(profileId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                codes.add(cursor.getString(0))
            }
        }
        return codes
    }

    suspend fun deleteProfile(context: Context, scope: DbScope, profileId: String) {
        repository(context, scope).removePortal(profileId)
    }
}
