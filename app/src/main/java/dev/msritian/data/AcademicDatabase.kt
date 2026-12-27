package dev.msritian.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "profiles")
data class Profile(
    @PrimaryKey val id: String,
    val name: String,
    val semester: Int,
    val section: String? = null,
    val demo: Boolean = false,
    val branch: String? = null,
)

@Entity(
    tableName = "courses",
    foreignKeys = [ForeignKey(
        entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["profileId", "code"], unique = true)],
)
data class Course(
    @PrimaryKey val id: String,
    val profileId: String,
    val code: String,
    val name: String,
    val type: CourseType,
    val present: Int? = null,
    val absent: Int? = null,
    val conducted: Int? = null,
    val reportedPercent: Double? = null,
    val threshold: Double = 85.0,
    val equalWeight: Boolean = false,
    val finalCie: Double? = null,
    val maxCie: Double? = null,
    val sourceDate: String? = null,
    val savedAt: Long = 0,
    val attendanceIssue: String? = null,
    val marksStale: Boolean = false,
    val countsVerified: Boolean = false,
) {
    val calculatedPercent: Double?
        get() = if (equalWeight && present != null && conducted != null && conducted > 0) {
            100.0 * present / conducted
        } else null
    val shownPercent get() = reportedPercent ?: calculatedPercent
}

enum class CourseType(val label: String) { THEORY("Theory"), LAB("Lab"), OTHER("Other") }
enum class Publication(val label: String) {
    PUBLISHED("Published"), PENDING("Pending"), UNAVAILABLE("Unavailable"), INAPPLICABLE("Does not apply"),
}

@Entity(
    tableName = "assessments",
    primaryKeys = ["courseId", "key"],
    foreignKeys = [ForeignKey(
        entity = Course::class, parentColumns = ["id"], childColumns = ["courseId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class Assessment(
    val courseId: String,
    val key: String,
    val label: String,
    val category: String,
    val publication: Publication,
    val marks: Double? = null,
    val maximum: Double? = null,
    val average: Double? = null,
)

@Entity(
    tableName = "attendance_slots",
    primaryKeys = ["courseId", "date", "startMinute", "endMinute", "occurrence"],
    foreignKeys = [ForeignKey(
        entity = Course::class, parentColumns = ["id"], childColumns = ["courseId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class AttendanceSlot(
    val courseId: String,
    val date: String,
    val startMinute: Int,
    val endMinute: Int,
    val present: Boolean,
    val occurrence: Int = 0,
    val inferredTime: Boolean = false,
) {
    fun identity() = SlotIdentity(date, startMinute, endMinute, occurrence)
}

data class SlotIdentity(val date: String, val start: Int, val end: Int, val occurrence: Int)

enum class EntrySource(val label: String) { MANUAL("Manual"), PORTAL("Portal") }
enum class PortalSectionStatus { UNAVAILABLE, PARTIAL, AVAILABLE }

@Entity(
    tableName = "timetable_entries",
    foreignKeys = [
        ForeignKey(
            entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Course::class, parentColumns = ["id"], childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["profileId", "dayOfWeek", "startMinute"]),
        Index(value = ["profileId", "date", "startMinute"]),
        Index(value = ["courseId"]),
    ],
)
data class TimetableEntry(
    @PrimaryKey val id: String,
    val profileId: String,
    val courseId: String,
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
    val room: String? = null,
    val savedAt: Long = 0,
    val source: EntrySource = EntrySource.MANUAL,
    val date: String? = null,
    val batch: String? = null,
)

enum class PlanKind(val label: String) {
    DEADLINE("Deadline"), EXAM("Exam"), REMINDER("Reminder"), STUDY("Study"), HOLIDAY("Holiday"),
}

@Entity(
    tableName = "planner_items",
    primaryKeys = ["profileId", "id"],
    foreignKeys = [ForeignKey(
        entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class PlanItem(
    val profileId: String,
    val id: String,
    val kind: PlanKind,
    val title: String,
    val date: String,
    val minute: Int? = null,
    val courseId: String? = null,
    val completed: Boolean = false,
    val source: EntrySource = EntrySource.MANUAL,
    val endMinute: Int? = null,
    val location: String? = null,
)

@Entity(
    tableName = "portal_sync_status",
    foreignKeys = [ForeignKey(
        entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class PortalSyncStatus(
    @PrimaryKey val profileId: String,
    val timetableStatus: PortalSectionStatus = PortalSectionStatus.UNAVAILABLE,
    val timetableSyncedAt: Long? = null,
    val eventsStatus: PortalSectionStatus = PortalSectionStatus.UNAVAILABLE,
    val eventsSyncedAt: Long? = null,
    val timetableScopeStart: String? = null,
    val timetableScopeEnd: String? = null,
    val eventsStartDate: String? = null,
    val eventsEndDate: String? = null,
)

data class CourseSnapshot(
    @Embedded val course: Course,
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val assessments: List<Assessment> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val slots: List<AttendanceSlot> = emptyList(),
)

@Dao
interface AcademicDao {
    @Query("SELECT * FROM planner_items WHERE profileId = :profileId ORDER BY date, minute, title, id")
    fun observePlans(profileId: String): Flow<List<PlanItem>>

    @Query("SELECT * FROM planner_items WHERE profileId = :profileId ORDER BY date, minute, title, id")
    suspend fun findPlansForProfile(profileId: String): List<PlanItem>

    @Query("SELECT * FROM planner_items WHERE profileId = :profileId AND id = :id")
    suspend fun findPlan(profileId: String, id: String): PlanItem?

    @Upsert suspend fun savePlan(item: PlanItem)

    @Upsert suspend fun upsertPlans(items: List<PlanItem>)

    @Query("DELETE FROM planner_items WHERE profileId = :profileId AND id = :id")
    suspend fun deletePlan(profileId: String, id: String): Int

    @Query("DELETE FROM planner_items WHERE profileId = :profileId AND id IN (:ids)")
    suspend fun deletePlansByIds(profileId: String, ids: List<String>)


    @Query("SELECT * FROM profiles ORDER BY demo, name, semester, id")
    fun observeProfiles(): Flow<List<Profile>>

    @Query("SELECT * FROM profiles ORDER BY demo, name, semester, id")
    suspend fun findAllProfiles(): List<Profile>

    @Transaction
    @Query("SELECT * FROM courses WHERE profileId = :profileId ORDER BY code")
    fun observeCourses(profileId: String): Flow<List<CourseSnapshot>>

    @Transaction
    @Query("SELECT * FROM courses WHERE id = :id")
    suspend fun findCourse(id: String): CourseSnapshot?

    @Transaction
    @Query("SELECT * FROM courses WHERE id IN (:ids)")
    suspend fun findCourseSnapshots(ids: List<String>): List<CourseSnapshot>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun findProfile(id: String): Profile?

    @Query("SELECT code FROM courses WHERE profileId = :profileId ORDER BY code")
    suspend fun findCourseCodes(profileId: String): List<String>

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun removeProfile(id: String)

    @Upsert suspend fun upsertProfile(profile: Profile)
    @Upsert suspend fun upsertCourse(course: Course)
    @Upsert suspend fun upsertAssessments(assessments: List<Assessment>)
    @Query("DELETE FROM attendance_slots WHERE courseId = :courseId")
    suspend fun clearAttendance(courseId: String)
    @Upsert suspend fun upsertSlots(slots: List<AttendanceSlot>)

    @Query("SELECT * FROM timetable_entries WHERE profileId = :profileId ORDER BY dayOfWeek, startMinute, endMinute, date, batch, id")
    fun observeTimetable(profileId: String): Flow<List<TimetableEntry>>

    @Query("SELECT * FROM timetable_entries WHERE profileId = :profileId ORDER BY dayOfWeek, startMinute, endMinute, date, batch, id")
    suspend fun findTimetableForProfile(profileId: String): List<TimetableEntry>

    @Query("SELECT * FROM timetable_entries WHERE id = :id")
    suspend fun findTimetableEntry(id: String): TimetableEntry?

    @Upsert suspend fun upsertTimetableEntry(entry: TimetableEntry)

    @Upsert suspend fun upsertTimetableEntries(entries: List<TimetableEntry>)

    @Query("DELETE FROM timetable_entries WHERE id = :id AND profileId = :profileId")
    suspend fun deleteTimetableEntry(id: String, profileId: String): Int

    @Query("DELETE FROM timetable_entries WHERE profileId = :profileId AND id IN (:ids)")
    suspend fun deleteTimetableEntriesByIds(profileId: String, ids: List<String>)

    @Query("SELECT * FROM portal_sync_status WHERE profileId = :profileId")
    fun observePortalSyncStatus(profileId: String): Flow<PortalSyncStatus?>

    @Query("SELECT * FROM portal_sync_status WHERE profileId = :profileId")
    suspend fun findPortalSyncStatus(profileId: String): PortalSyncStatus?

    @Upsert suspend fun upsertPortalSyncStatus(status: PortalSyncStatus)
}

@Database(
    entities = [
        Profile::class,
        Course::class,
        Assessment::class,
        AttendanceSlot::class,
        TimetableEntry::class,
        PlanItem::class,
        PortalSyncStatus::class,
    ],
    version = 5,
)
abstract class AcademicDatabase : RoomDatabase() {
    abstract fun academicDao(): AcademicDao

    companion object {
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE courses ADD COLUMN attendanceIssue TEXT")
                db.execSQL("ALTER TABLE courses ADD COLUMN marksStale INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE courses ADD COLUMN countsVerified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("""CREATE TABLE attendance_new (
                    courseId TEXT NOT NULL, date TEXT NOT NULL, startMinute INTEGER NOT NULL,
                    endMinute INTEGER NOT NULL, present INTEGER NOT NULL, occurrence INTEGER NOT NULL,
                    inferredTime INTEGER NOT NULL, PRIMARY KEY(courseId,date,startMinute,endMinute,occurrence),
                    FOREIGN KEY(courseId) REFERENCES courses(id) ON DELETE CASCADE)""")
                db.execSQL("""INSERT INTO attendance_new
                    SELECT courseId,date,startMinute,endMinute,present,0,0 FROM attendance_slots""")
                db.execSQL("DROP TABLE attendance_slots")
                db.execSQL("ALTER TABLE attendance_new RENAME TO attendance_slots")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `profiles` ADD COLUMN `branch` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `timetable_entries` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'MANUAL'",
                )
                db.execSQL(
                    "ALTER TABLE `timetable_entries` ADD COLUMN `date` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `timetable_entries` ADD COLUMN `batch` TEXT",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_timetable_entries_profileId_date_startMinute` ON `timetable_entries` (`profileId`, `date`, `startMinute`)",
                )
                db.execSQL(
                    "ALTER TABLE `planner_items` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'MANUAL'",
                )
                db.execSQL(
                    "ALTER TABLE `planner_items` ADD COLUMN `endMinute` INTEGER",
                )
                db.execSQL(
                    "ALTER TABLE `planner_items` ADD COLUMN `location` TEXT",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `portal_sync_status` (`profileId` TEXT NOT NULL, `timetableStatus` TEXT NOT NULL, `timetableSyncedAt` INTEGER, `eventsStatus` TEXT NOT NULL, `eventsSyncedAt` INTEGER, `timetableScopeStart` TEXT, `timetableScopeEnd` TEXT, `eventsStartDate` TEXT, `eventsEndDate` TEXT, PRIMARY KEY(`profileId`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE planner_items (
                        profileId TEXT NOT NULL, id TEXT NOT NULL, kind TEXT NOT NULL,
                        title TEXT NOT NULL, date TEXT NOT NULL, minute INTEGER, courseId TEXT,
                        completed INTEGER NOT NULL, PRIMARY KEY(profileId, id),
                        FOREIGN KEY(profileId) REFERENCES profiles(id) ON DELETE CASCADE
                    )""".trimIndent(),
                )
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `timetable_entries` (`id` TEXT NOT NULL, `profileId` TEXT NOT NULL, `courseId` TEXT NOT NULL, `dayOfWeek` INTEGER NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `room` TEXT, `savedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_timetable_entries_profileId_dayOfWeek_startMinute` ON `timetable_entries` (`profileId`, `dayOfWeek`, `startMinute`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_timetable_entries_courseId` ON `timetable_entries` (`courseId`)",
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
        )
    }
}

val Profile.isPortal: Boolean get() = id.startsWith("portal-")
val Profile.editable: Boolean get() = !demo && !isPortal
