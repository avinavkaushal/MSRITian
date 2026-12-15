package dev.msritian.history

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import dev.msritian.data.AcademicDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.WeakHashMap

internal interface AcademicHistoryStore {
    fun observeHistory(accountId: String, profileId: String): Flow<AcademicHistorySnapshot>
    suspend fun loadHistory(accountId: String, profileId: String): AcademicHistorySnapshot
    suspend fun getCourseRevisions(profileId: String): Map<String, Int>
    suspend fun recordImportResult(
        record: AcademicSyncRecord,
        events: List<AcademicChangeEvent>,
        nextRevisions: Map<String, Int>,
    ): Boolean

    suspend fun markHistoryViewed(accountId: String, profileId: String, viewedAtMillis: Long)
    suspend fun isNotificationsOptedIn(accountId: String): Boolean
    fun observeNotificationsOptedIn(accountId: String): Flow<Boolean>
    suspend fun setNotificationsOptedIn(accountId: String, enabled: Boolean)
    suspend fun isPermissionRequested(): Boolean
    suspend fun markPermissionRequested()
    suspend fun resetAllForTest()
}

internal class InMemoryAcademicHistoryStore : AcademicHistoryStore {
    private val mutex = Mutex()
    private val changeTicks = MutableStateFlow(0L)
    private val syncRecords = mutableListOf<AcademicSyncRecord>()
    private val changeEvents = mutableListOf<AcademicChangeEvent>()
    private val courseRevisions = mutableMapOf<Pair<String, String>, Int>()
    private val viewedAt = mutableMapOf<Pair<String, String>, Long>()
    private val optIns = mutableMapOf<String, Boolean>()
    private var permissionRequestedFlag = false

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHistory(accountId: String, profileId: String): Flow<AcademicHistorySnapshot> =
        changeTicks.flatMapLatest {
            flow { emit(loadHistory(accountId, profileId)) }
        }

    override suspend fun loadHistory(accountId: String, profileId: String): AcademicHistorySnapshot =
        mutex.withLock {
            if (!matchesAccountAndProfile(accountId, profileId)) {
                return@withLock AcademicHistorySnapshot()
            }
            val syncs = syncRecords
                .filter { it.accountId == accountId && it.profileId == profileId }
                .sortedByDescending { it.committedAtMillis }
            val events = changeEvents
                .filter { it.accountId == accountId && it.profileId == profileId }
                .sortedByDescending { it.detectedAtMillis }
            val unread = events.count { !it.acknowledged }
            AcademicHistorySnapshot(
                syncRecords = syncs,
                changeEvents = events,
                unreadCount = unread,
                lastViewedAtMillis = viewedAt[accountId to profileId],
            )
        }

    override suspend fun getCourseRevisions(profileId: String): Map<String, Int> = mutex.withLock {
        courseRevisions
            .filterKeys { it.first == profileId }
            .mapKeys { it.key.second }
    }

    override suspend fun recordImportResult(
        record: AcademicSyncRecord,
        events: List<AcademicChangeEvent>,
        nextRevisions: Map<String, Int>,
    ): Boolean = mutex.withLock {
        if (syncRecords.any { it.syncId == record.syncId }) return@withLock false
        val uniqueEvents = events.filter { incoming ->
            changeEvents.none { existing ->
                existing.eventId == incoming.eventId ||
                    (existing.profileId == incoming.profileId &&
                        existing.transitionKey == incoming.transitionKey &&
                        existing.revision == incoming.revision)
            }
        }
        syncRecords += record.copy(
            totalChangeCount = uniqueEvents.size,
            marksChangeCount = uniqueEvents.count { it.category == AcademicChangeCategory.MARKS },
            attendanceChangeCount = uniqueEvents.count { it.category == AcademicChangeCategory.ATTENDANCE },
            status = when {
                record.status == AcademicSyncStatus.INITIAL_IMPORT -> AcademicSyncStatus.INITIAL_IMPORT
                uniqueEvents.isEmpty() -> AcademicSyncStatus.UP_TO_DATE
                else -> AcademicSyncStatus.UPDATED
            },
        )
        changeEvents += uniqueEvents
        nextRevisions.forEach { (courseId, rev) ->
            courseRevisions[record.profileId to courseId] = rev
        }
        changeTicks.value++
        true
    }

    override suspend fun markHistoryViewed(accountId: String, profileId: String, viewedAtMillis: Long) {
        mutex.withLock {
            if (!matchesAccountAndProfile(accountId, profileId)) return@withLock
            var changed = false
            for (i in changeEvents.indices) {
                val e = changeEvents[i]
                if (e.accountId == accountId && e.profileId == profileId && !e.acknowledged) {
                    changeEvents[i] = e.copy(acknowledged = true)
                    changed = true
                }
            }
            val prevViewed = viewedAt[accountId to profileId]
            if (prevViewed == null || viewedAtMillis > prevViewed) {
                viewedAt[accountId to profileId] = viewedAtMillis
                changed = true
            }
            if (changed) changeTicks.value++
        }
    }

    override suspend fun isNotificationsOptedIn(accountId: String): Boolean = mutex.withLock {
        optIns[accountId] == true
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeNotificationsOptedIn(accountId: String): Flow<Boolean> =
        changeTicks.flatMapLatest {
            flow { emit(isNotificationsOptedIn(accountId)) }
        }

    override suspend fun setNotificationsOptedIn(accountId: String, enabled: Boolean) {
        mutex.withLock {
            if (optIns[accountId] != enabled) {
                optIns[accountId] = enabled
                changeTicks.value++
            }
        }
    }

    override suspend fun isPermissionRequested(): Boolean = mutex.withLock {
        permissionRequestedFlag
    }

    override suspend fun markPermissionRequested() {
        mutex.withLock {
            if (!permissionRequestedFlag) {
                permissionRequestedFlag = true
                changeTicks.value++
            }
        }
    }

    override suspend fun resetAllForTest() {
        mutex.withLock {
            syncRecords.clear()
            changeEvents.clear()
            courseRevisions.clear()
            viewedAt.clear()
            optIns.clear()
            permissionRequestedFlag = false
            changeTicks.value++
        }
    }
}

internal class SqliteAcademicHistoryStore(
    private val dbFile: File,
) : AcademicHistoryStore {
    private val mutex = Mutex()
    private val changeTicks = MutableStateFlow(0L)
    private var sqliteDb: SQLiteDatabase? = null

    private fun openWritable(): SQLiteDatabase {
        val current = sqliteDb
        if (current != null && current.isOpen && dbFile.exists()) {
            return current
        }
        runCatching { current?.close() }
        dbFile.parentFile?.mkdirs()
        val opened = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        ensureSchema(opened)
        sqliteDb = opened
        return opened
    }

    private fun ensureSchema(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_history (
                sync_id TEXT PRIMARY KEY,
                account_id TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                semester INTEGER NOT NULL,
                committed_at INTEGER NOT NULL,
                read_at INTEGER NOT NULL,
                source_date TEXT,
                status TEXT NOT NULL,
                course_count INTEGER NOT NULL,
                total_change_count INTEGER NOT NULL,
                marks_change_count INTEGER NOT NULL,
                attendance_change_count INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_sync_history_account_profile ON sync_history(account_id, profile_id, committed_at DESC)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS change_events (
                event_id TEXT PRIMARY KEY,
                sync_id TEXT NOT NULL,
                account_id TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                semester INTEGER NOT NULL,
                course_id TEXT NOT NULL,
                course_code TEXT NOT NULL,
                course_name TEXT NOT NULL,
                category TEXT NOT NULL,
                kind TEXT NOT NULL,
                entity_key TEXT NOT NULL,
                title TEXT NOT NULL,
                previous_value TEXT,
                new_value TEXT NOT NULL,
                detail_note TEXT,
                transition_key TEXT NOT NULL,
                revision INTEGER NOT NULL,
                detected_at INTEGER NOT NULL,
                delivery_status TEXT NOT NULL,
                acknowledged INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_change_events_account_profile ON change_events(account_id, profile_id, detected_at DESC)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS idx_change_events_unique_transition ON change_events(profile_id, transition_key, revision)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS course_revisions (
                profile_id TEXT NOT NULL,
                course_id TEXT NOT NULL,
                revision INTEGER NOT NULL,
                PRIMARY KEY (profile_id, course_id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS history_view_state (
                account_id TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                last_viewed_at INTEGER NOT NULL,
                PRIMARY KEY (account_id, profile_id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notification_settings (
                account_id TEXT PRIMARY KEY,
                opted_in INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS app_flags (
                flag_key TEXT PRIMARY KEY,
                flag_value TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHistory(accountId: String, profileId: String): Flow<AcademicHistorySnapshot> =
        changeTicks.flatMapLatest {
            flow { emit(loadHistory(accountId, profileId)) }
        }.flowOn(Dispatchers.IO)

    override suspend fun loadHistory(accountId: String, profileId: String): AcademicHistorySnapshot =
        mutex.withLock {
            if (!matchesAccountAndProfile(accountId, profileId)) {
                return@withLock AcademicHistorySnapshot()
            }
            val db = openWritable()
            val syncs = mutableListOf<AcademicSyncRecord>()
            db.rawQuery(
                """
                SELECT sync_id, account_id, profile_id, semester, committed_at, read_at, source_date,
                       status, course_count, total_change_count, marks_change_count, attendance_change_count
                FROM sync_history
                WHERE account_id = ? AND profile_id = ?
                ORDER BY committed_at DESC, rowid DESC
                LIMIT 100
                """.trimIndent(),
                arrayOf(accountId, profileId),
            ).use { c ->
                while (c.moveToNext()) {
                    val status = runCatching { AcademicSyncStatus.valueOf(c.getString(7)) }
                        .getOrDefault(AcademicSyncStatus.UP_TO_DATE)
                    syncs += AcademicSyncRecord(
                        syncId = c.getString(0),
                        accountId = c.getString(1),
                        profileId = c.getString(2),
                        semester = c.getInt(3),
                        committedAtMillis = c.getLong(4),
                        readAtMillis = c.getLong(5),
                        sourceDate = if (c.isNull(6)) null else c.getString(6),
                        status = status,
                        courseCount = c.getInt(8),
                        totalChangeCount = c.getInt(9),
                        marksChangeCount = c.getInt(10),
                        attendanceChangeCount = c.getInt(11),
                    )
                }
            }

            val events = mutableListOf<AcademicChangeEvent>()
            db.rawQuery(
                """
                SELECT event_id, sync_id, account_id, profile_id, semester, course_id, course_code,
                       course_name, category, kind, entity_key, title, previous_value, new_value,
                       detail_note, transition_key, revision, detected_at, delivery_status, acknowledged
                FROM change_events
                WHERE account_id = ? AND profile_id = ?
                ORDER BY detected_at DESC, rowid DESC
                LIMIT 300
                """.trimIndent(),
                arrayOf(accountId, profileId),
            ).use { c ->
                while (c.moveToNext()) {
                    val category = runCatching { AcademicChangeCategory.valueOf(c.getString(8)) }
                        .getOrDefault(AcademicChangeCategory.MARKS)
                    val kind = runCatching { AcademicChangeKind.valueOf(c.getString(9)) }
                        .getOrDefault(AcademicChangeKind.MARK_PUBLISHED)
                    val delivery = runCatching { ChangeDeliveryStatus.valueOf(c.getString(18)) }
                        .getOrDefault(ChangeDeliveryStatus.SKIPPED_OPT_OUT)
                    events += AcademicChangeEvent(
                        eventId = c.getString(0),
                        syncId = c.getString(1),
                        accountId = c.getString(2),
                        profileId = c.getString(3),
                        semester = c.getInt(4),
                        courseId = c.getString(5),
                        courseCode = c.getString(6),
                        courseName = c.getString(7),
                        category = category,
                        kind = kind,
                        entityKey = c.getString(10),
                        title = c.getString(11),
                        previousValue = if (c.isNull(12)) null else c.getString(12),
                        newValue = c.getString(13),
                        detailNote = if (c.isNull(14)) null else c.getString(14),
                        transitionKey = c.getString(15),
                        revision = c.getInt(16),
                        detectedAtMillis = c.getLong(17),
                        deliveryStatus = delivery,
                        acknowledged = c.getInt(19) != 0,
                    )
                }
            }

            var lastViewed: Long? = null
            db.rawQuery(
                "SELECT last_viewed_at FROM history_view_state WHERE account_id = ? AND profile_id = ?",
                arrayOf(accountId, profileId),
            ).use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    lastViewed = c.getLong(0)
                }
            }

            val unreadCount = db.rawQuery(
                "SELECT COUNT(*) FROM change_events WHERE account_id = ? AND profile_id = ? AND acknowledged = 0",
                arrayOf(accountId, profileId),
            ).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }

            AcademicHistorySnapshot(
                syncRecords = syncs,
                changeEvents = events,
                unreadCount = unreadCount,
                lastViewedAtMillis = lastViewed,
            )
        }

    override suspend fun getCourseRevisions(profileId: String): Map<String, Int> = mutex.withLock {
        val db = openWritable()
        val revisions = LinkedHashMap<String, Int>()
        db.rawQuery(
            "SELECT course_id, revision FROM course_revisions WHERE profile_id = ?",
            arrayOf(profileId),
        ).use { c ->
            while (c.moveToNext()) {
                revisions[c.getString(0)] = c.getInt(1)
            }
        }
        revisions
    }

    override suspend fun recordImportResult(
        record: AcademicSyncRecord,
        events: List<AcademicChangeEvent>,
        nextRevisions: Map<String, Int>,
    ): Boolean = mutex.withLock {
        val db = openWritable()
        db.beginTransaction()
        try {
            val existingSync = db.rawQuery(
                "SELECT 1 FROM sync_history WHERE sync_id = ? LIMIT 1",
                arrayOf(record.syncId),
            ).use { it.moveToFirst() }
            if (existingSync) {
                db.setTransactionSuccessful()
                return@withLock false
            }

            val insertedEvents = mutableListOf<AcademicChangeEvent>()
            for (event in events) {
                val values = ContentValues().apply {
                    put("event_id", event.eventId)
                    put("sync_id", event.syncId)
                    put("account_id", event.accountId)
                    put("profile_id", event.profileId)
                    put("semester", event.semester)
                    put("course_id", event.courseId)
                    put("course_code", event.courseCode)
                    put("course_name", event.courseName)
                    put("category", event.category.name)
                    put("kind", event.kind.name)
                    put("entity_key", event.entityKey)
                    put("title", event.title)
                    if (event.previousValue == null) putNull("previous_value") else put("previous_value", event.previousValue)
                    put("new_value", event.newValue)
                    if (event.detailNote == null) putNull("detail_note") else put("detail_note", event.detailNote)
                    put("transition_key", event.transitionKey)
                    put("revision", event.revision)
                    put("detected_at", event.detectedAtMillis)
                    put("delivery_status", event.deliveryStatus.name)
                    put("acknowledged", if (event.acknowledged) 1 else 0)
                }
                val rowId = db.insertWithOnConflict("change_events", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                if (rowId != -1L) {
                    insertedEvents += event
                }
            }

            val marksCount = insertedEvents.count { it.category == AcademicChangeCategory.MARKS }
            val attendanceCount = insertedEvents.count { it.category == AcademicChangeCategory.ATTENDANCE }
            val effectiveStatus = when {
                record.status == AcademicSyncStatus.INITIAL_IMPORT -> AcademicSyncStatus.INITIAL_IMPORT
                insertedEvents.isEmpty() -> AcademicSyncStatus.UP_TO_DATE
                else -> AcademicSyncStatus.UPDATED
            }

            val syncValues = ContentValues().apply {
                put("sync_id", record.syncId)
                put("account_id", record.accountId)
                put("profile_id", record.profileId)
                put("semester", record.semester)
                put("committed_at", record.committedAtMillis)
                put("read_at", record.readAtMillis)
                if (record.sourceDate == null) putNull("source_date") else put("source_date", record.sourceDate)
                put("status", effectiveStatus.name)
                put("course_count", record.courseCount)
                put("total_change_count", insertedEvents.size)
                put("marks_change_count", marksCount)
                put("attendance_change_count", attendanceCount)
            }
            db.insertWithOnConflict("sync_history", null, syncValues, SQLiteDatabase.CONFLICT_IGNORE)

            for ((courseId, rev) in nextRevisions) {
                val revValues = ContentValues().apply {
                    put("profile_id", record.profileId)
                    put("course_id", courseId)
                    put("revision", rev)
                }
                db.insertWithOnConflict("course_revisions", null, revValues, SQLiteDatabase.CONFLICT_REPLACE)
            }

            pruneOldRecords(db, record.accountId, record.profileId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changeTicks.value++
        true
    }

    private fun pruneOldRecords(db: SQLiteDatabase, accountId: String, profileId: String) {
        db.execSQL(
            """
            DELETE FROM sync_history
            WHERE account_id = ? AND profile_id = ? AND rowid NOT IN (
                SELECT rowid FROM sync_history
                WHERE account_id = ? AND profile_id = ?
                ORDER BY committed_at DESC, rowid DESC
                LIMIT 200
            )
            """.trimIndent(),
            arrayOf(accountId, profileId, accountId, profileId),
        )
        db.execSQL(
            """
            DELETE FROM change_events
            WHERE account_id = ? AND profile_id = ? AND rowid NOT IN (
                SELECT rowid FROM change_events
                WHERE account_id = ? AND profile_id = ?
                ORDER BY detected_at DESC, rowid DESC
                LIMIT 500
            )
            """.trimIndent(),
            arrayOf(accountId, profileId, accountId, profileId),
        )
    }

    override suspend fun markHistoryViewed(accountId: String, profileId: String, viewedAtMillis: Long) {
        if (!matchesAccountAndProfile(accountId, profileId)) return
        var changed = false
        mutex.withLock {
            val db = openWritable()
            db.beginTransaction()
            try {
                val ackValues = ContentValues().apply { put("acknowledged", 1) }
                val updatedRows = db.update(
                    "change_events",
                    ackValues,
                    "account_id = ? AND profile_id = ? AND acknowledged = 0",
                    arrayOf(accountId, profileId),
                )
                val viewValues = ContentValues().apply {
                    put("account_id", accountId)
                    put("profile_id", profileId)
                    put("last_viewed_at", viewedAtMillis)
                }
                db.insertWithOnConflict("history_view_state", null, viewValues, SQLiteDatabase.CONFLICT_REPLACE)
                db.setTransactionSuccessful()
                changed = updatedRows > 0
            } finally {
                db.endTransaction()
            }
        }
        if (changed) {
            changeTicks.value++
        }
    }

    override suspend fun isNotificationsOptedIn(accountId: String): Boolean = mutex.withLock {
        val db = openWritable()
        db.rawQuery(
            "SELECT opted_in FROM notification_settings WHERE account_id = ?",
            arrayOf(accountId),
        ).use { c ->
            c.moveToFirst() && c.getInt(0) != 0
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeNotificationsOptedIn(accountId: String): Flow<Boolean> =
        changeTicks.flatMapLatest {
            flow { emit(isNotificationsOptedIn(accountId)) }
        }.flowOn(Dispatchers.IO)

    override suspend fun setNotificationsOptedIn(accountId: String, enabled: Boolean) {
        mutex.withLock {
            val db = openWritable()
            val values = ContentValues().apply {
                put("account_id", accountId)
                put("opted_in", if (enabled) 1 else 0)
            }
            db.insertWithOnConflict("notification_settings", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
        changeTicks.value++
    }

    override suspend fun isPermissionRequested(): Boolean = mutex.withLock {
        val db = openWritable()
        db.rawQuery(
            "SELECT flag_value FROM app_flags WHERE flag_key = ?",
            arrayOf("permission_requested"),
        ).use { c ->
            c.moveToFirst() && c.getString(0) == "true"
        }
    }

    override suspend fun markPermissionRequested() {
        mutex.withLock {
            val db = openWritable()
            val values = ContentValues().apply {
                put("flag_key", "permission_requested")
                put("flag_value", "true")
            }
            db.insertWithOnConflict("app_flags", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
        changeTicks.value++
    }

    override suspend fun resetAllForTest() {
        mutex.withLock {
            val db = openWritable()
            db.beginTransaction()
            try {
                db.delete("sync_history", null, null)
                db.delete("change_events", null, null)
                db.delete("course_revisions", null, null)
                db.delete("history_view_state", null, null)
                db.delete("notification_settings", null, null)
                db.delete("app_flags", null, null)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        changeTicks.value++
    }

    internal suspend fun closeDatabase() {
        mutex.withLock {
            runCatching { sqliteDb?.close() }
            sqliteDb = null
        }
    }
}

private fun matchesAccountAndProfile(accountId: String, profileId: String): Boolean {
    val parsed = parseScopedPortalIdentity(profileId) ?: return false
    return parsed.accountId == accountId
}

internal object AcademicHistoryStoreRegistry {
    private val lock = Any()
    private val fileStores = HashMap<String, SqliteAcademicHistoryStore>()
    private val memoryStores = WeakHashMap<AcademicDatabase, InMemoryAcademicHistoryStore>()
    private val knownTestEpochs = HashSet<String>()

    fun historyFileForDatabase(mainDatabasePath: String): File {
        val mainFile = File(mainDatabasePath)
        val parent = mainFile.parentFile ?: File(".")
        return File(parent, "phase10-history-${mainFile.name}")
    }

    fun historyFileForContext(context: Context, mainDatabaseName: String): File =
        historyFileForDatabase(context.getDatabasePath(mainDatabaseName).absolutePath)

    fun storeForFile(historyFile: File): SqliteAcademicHistoryStore = synchronized(lock) {
        val key = runCatching { historyFile.canonicalPath }.getOrElse { historyFile.absolutePath }
        fileStores.getOrPut(key) { SqliteAcademicHistoryStore(historyFile) }
    }

    fun storeForContext(context: Context, mainDatabaseName: String): SqliteAcademicHistoryStore =
        storeForFile(historyFileForContext(context, mainDatabaseName))

    fun storeForInMemoryDatabase(database: AcademicDatabase?): InMemoryAcademicHistoryStore =
        synchronized(lock) {
            if (database == null) return@synchronized InMemoryAcademicHistoryStore()
            memoryStores.getOrPut(database) { InMemoryAcademicHistoryStore() }
        }

    fun isKnownTestEpoch(epochKey: String): Boolean = synchronized(lock) {
        epochKey in knownTestEpochs
    }

    fun recordTestEpoch(epochKey: String) {
        synchronized(lock) {
            knownTestEpochs += epochKey
        }
    }

    suspend fun clearAllForTest(context: Context? = null, mainDatabaseName: String? = null) {
        val toReset = synchronized(lock) {
            knownTestEpochs.clear()
            fileStores.values.toList()
        }
        toReset.forEach { it.resetAllForTest() }
        if (context != null && mainDatabaseName != null) {
            storeForContext(context, mainDatabaseName).resetAllForTest()
        }
        synchronized(lock) {
            memoryStores.clear()
        }
    }
}
