package dev.msritian.history

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.Keep
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.AcademicRepository
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.SystemNotificationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

internal const val ACADEMIC_CHANGES_CHANNEL_ID = "academic_changes"
internal const val ACADEMIC_CHANGES_NOTIFICATION_ID = 6201
private const val CHANGE_ACCENT_COLOR = 0xFF1B4ED8.toInt()
private val TEST_EPOCH_PREF_KEY = stringPreferencesKey("phase10_history_test_epoch")

internal interface AcademicChangeNotifierPort {
    fun post(payload: AcademicNotificationPayload)
    fun cancelForProfile(profileId: String)
    fun cancelAll()
}

internal class AndroidAcademicChangeNotifierPort(
    private val context: Context,
) : AcademicChangeNotifierPort {
    override fun post(payload: AcademicNotificationPayload) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureAcademicChangeNotificationChannel(context)
        val notification = buildAcademicChangeNotification(context, payload)
        nm.notify(payload.notificationTag, ACADEMIC_CHANGES_NOTIFICATION_ID, notification)
    }

    override fun cancelForProfile(profileId: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val prefix = "academic_changes:$profileId:"
        for (active in nm.activeNotifications) {
            if (active.id == ACADEMIC_CHANGES_NOTIFICATION_ID && active.tag?.startsWith(prefix) == true) {
                nm.cancel(active.tag, active.id)
            }
        }
    }

    override fun cancelAll() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        for (active in nm.activeNotifications) {
            if (active.id == ACADEMIC_CHANGES_NOTIFICATION_ID) {
                nm.cancel(active.tag, active.id)
            }
        }
    }
}

internal fun checkAcademicNotificationStatus(context: Context): SystemNotificationStatus {
    AcademicChangeManager.statusOverride?.let { return it }
    val permissionGranted =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val nm = context.getSystemService(NotificationManager::class.java)
    val appEnabled = nm?.areNotificationsEnabled() == true
    val channel = nm?.getNotificationChannel(ACADEMIC_CHANGES_CHANNEL_ID)
    val channelEnabled = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    return SystemNotificationStatus(
        permissionGranted = permissionGranted,
        appNotificationsEnabled = appEnabled,
        channelEnabled = channelEnabled,
    )
}

internal fun ensureAcademicChangeNotificationChannel(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = NotificationChannel(
        ACADEMIC_CHANGES_CHANNEL_ID,
        context.getString(R.string.academic_changes_channel_name),
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = context.getString(R.string.academic_changes_channel_desc)
        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
    }
    nm.createNotificationChannel(channel)
}

internal fun buildAcademicChangeNotification(
    context: Context,
    payload: AcademicNotificationPayload,
): Notification {
    val tapIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val requestCode = (payload.notificationTag.hashCode() * 31 + 17) and 0x7FFF_FFFF
    val tapPendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        tapIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // Public lock-screen notification excludes student names, USNs, course codes, scores, and counts.
    val publicSummary = Notification.Builder(context, ACADEMIC_CHANGES_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_academic_history)
        .setColor(CHANGE_ACCENT_COLOR)
        .setContentTitle(context.getString(R.string.app_name))
        .setContentText(context.getString(R.string.academic_changes_public_text))
        .setCategory(Notification.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setShowWhen(true)
        .setWhen(payload.whenMillis)
        .build()

    val builder = Notification.Builder(context, ACADEMIC_CHANGES_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_academic_history)
        .setColor(CHANGE_ACCENT_COLOR)
        .setContentTitle(payload.title)
        .setContentText(payload.summaryText)
        .setContentIntent(tapPendingIntent)
        .setCategory(Notification.CATEGORY_STATUS)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setPublicVersion(publicSummary)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(true)
        .setWhen(payload.whenMillis)

    if (payload.detailLines.size > 1) {
        val inbox = Notification.InboxStyle()
        payload.detailLines.forEach { inbox.addLine(it) }
        builder.setStyle(inbox)
    }

    return builder.build()
}

@Keep
internal class AcademicChangeImportBridge : AcademicRepository.PortalImportCommitHook {
    override suspend fun onPortalImportCommitted(event: AcademicRepository.PortalImportCommitEvent) {
        AcademicChangeManager.handleCommittedImport(event)
    }
}

internal object AcademicChangeManager {
    private val syncMutex = Mutex()

    @Volatile
    private var attachedAppContext: Context? = null

    @Volatile
    internal var statusOverride: SystemNotificationStatus? = null

    @Volatile
    internal var notifierPortOverride: AcademicChangeNotifierPort? = null

    @Volatile
    internal var activeAccountIdOverride: String? = null

    @Volatile
    internal var testHistoryStoreOverride: AcademicHistoryStore? = null

    internal fun attachContext(context: Context) {
        attachedAppContext = context.applicationContext ?: context
    }

    internal fun clearTestOverrides() {
        statusOverride = null
        notifierPortOverride = null
        activeAccountIdOverride = null
        testHistoryStoreOverride = null
        attachedAppContext = null
    }

    private fun notifierPort(context: Context): AcademicChangeNotifierPort =
        notifierPortOverride ?: AndroidAcademicChangeNotifierPort(context)

    internal suspend fun resolveStoreForContext(context: Context): AcademicHistoryStore {
        testHistoryStoreOverride?.let { return it }
        val dbName = PortalSyncEnvironment.databaseName()
        val store = AcademicHistoryStoreRegistry.storeForContext(context, dbName)
        if (dbName.startsWith("test-")) {
            ensureTestEpochValid(context, dbName, store)
        }
        return store
    }

    private suspend fun resolveStoreForImport(event: AcademicRepository.PortalImportCommitEvent): AcademicHistoryStore {
        testHistoryStoreOverride?.let { return it }
        val dbPath = event.databasePath
        if (dbPath == null || dbPath == ":memory:") {
            return AcademicHistoryStoreRegistry.storeForInMemoryDatabase(event.database)
        }
        val file = AcademicHistoryStoreRegistry.historyFileForDatabase(dbPath)
        val store = AcademicHistoryStoreRegistry.storeForFile(file)
        val dbName = event.databaseName ?: file.name.removePrefix("phase10-history-")
        if (dbName.startsWith("test-")) {
            val ctx = attachedAppContext
            if (ctx != null) {
                ensureTestEpochValid(ctx, dbName, store)
            } else if (!event.hadAnyPortalProfilesBefore) {
                store.resetAllForTest()
            }
        }
        return store
    }

    private suspend fun ensureTestEpochValid(
        context: Context,
        dbName: String,
        store: SqliteAcademicHistoryStore,
    ) {
        val prefsStore = PortalSyncEnvironment.preferences(context)
        val prefs = prefsStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()
        val existingEpoch = prefs[TEST_EPOCH_PREF_KEY]
        if (existingEpoch == null) {
            store.resetAllForTest()
            val freshEpoch = "$dbName:${UUID.randomUUID()}"
            runCatching {
                prefsStore.edit { it[TEST_EPOCH_PREF_KEY] = freshEpoch }
            }
            AcademicHistoryStoreRegistry.recordTestEpoch(freshEpoch)
        } else if (!AcademicHistoryStoreRegistry.isKnownTestEpoch(existingEpoch)) {
            AcademicHistoryStoreRegistry.recordTestEpoch(existingEpoch)
        }
    }

    suspend fun handleCommittedImport(event: AcademicRepository.PortalImportCommitEvent) {
        val scoped = parseScopedPortalIdentity(event.profileId) ?: return
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                val store = resolveStoreForImport(event)
                val existingRevisions = store.getCourseRevisions(event.profileId)
                val syncId = computeSyncId(
                    profileId = event.profileId,
                    readAtMillis = event.readAt,
                    committedAtMillis = event.committedAt,
                    nonce = UUID.randomUUID().toString(),
                )
                val localDate = LocalDate.now(event.clock)
                val diff = detectAcademicChanges(
                    profileId = event.profileId,
                    accountId = scoped.accountId,
                    semester = scoped.semester,
                    isFirstImport = event.isFirstImport,
                    beforeCourses = event.beforeCourses,
                    afterCourses = event.committedCourses,
                    existingCourseRevisions = existingRevisions,
                    syncId = syncId,
                    committedAtMillis = event.committedAt,
                    readAtMillis = event.readAt,
                    localDate = localDate,
                )

                val ctx = attachedAppContext
                val optedIn = store.isNotificationsOptedIn(scoped.accountId)
                val activeAccountId = resolveCurrentActiveAccountId(ctx)
                val systemCanPost = ctx?.let { checkAcademicNotificationStatus(it).canPost } == true

                val decision = evaluateAcademicChangeNotification(
                    diff = diff,
                    activeAccountId = activeAccountId,
                    optedIn = optedIn,
                    systemCanPost = systemCanPost,
                    hasContext = ctx != null,
                )

                val deliveryStatus = when (decision) {
                    is NotificationDecision.Dispatch -> {
                        val posted = runCatching {
                            notifierPort(requireNotNull(ctx)).post(decision.payload)
                        }.isSuccess
                        if (posted) ChangeDeliveryStatus.DELIVERED else ChangeDeliveryStatus.SKIPPED_PERMISSION
                    }
                    is NotificationDecision.Suppress -> decision.status
                }

                val taggedEvents = diff.events.map { it.copy(deliveryStatus = deliveryStatus) }
                store.recordImportResult(
                    record = diff.syncRecord,
                    events = taggedEvents,
                    nextRevisions = diff.nextCourseRevisions,
                )
            }
        }
    }

    private fun resolveCurrentActiveAccountId(context: Context?): String? {
        activeAccountIdOverride?.let { return it }
        val app = context?.applicationContext ?: context ?: return null
        return runCatching { PortalAccountStore(app).current()?.id }.getOrNull()
    }

    suspend fun setNotificationsOptedIn(
        context: Context,
        accountId: String,
        enabled: Boolean,
    ) {
        attachContext(context)
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                val store = resolveStoreForContext(context)
                if (enabled && checkAcademicNotificationStatus(context).canPost) {
                    ensureAcademicChangeNotificationChannel(context)
                }
                store.setNotificationsOptedIn(accountId, enabled)
                if (!enabled) {
                    runCatching { notifierPort(context).cancelAll() }
                }
            }
        }
    }

    suspend fun markPermissionRequested(context: Context) {
        attachContext(context)
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                resolveStoreForContext(context).markPermissionRequested()
            }
        }
    }

    suspend fun isPermissionRequested(context: Context): Boolean {
        attachContext(context)
        return withContext(Dispatchers.IO) {
            syncMutex.withLock {
                resolveStoreForContext(context).isPermissionRequested()
            }
        }
    }

    suspend fun markHistoryViewed(
        context: Context,
        accountId: String,
        profileId: String,
    ) {
        attachContext(context)
        val nowMillis = PortalSyncEnvironment.clock().millis()
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                val store = resolveStoreForContext(context)
                store.markHistoryViewed(accountId, profileId, nowMillis)
                runCatching { notifierPort(context).cancelForProfile(profileId) }
            }
        }
    }

    fun reconcileActiveAccount(context: Context, accountId: String?) {
        attachContext(context)
        if (accountId == null) {
            runCatching { notifierPort(context).cancelAll() }
        }
    }

    suspend fun resetTestEnvironment(context: Context) {
        clearTestOverrides()
        val dbName = PortalSyncEnvironment.databaseName()
        runCatching {
            val app = context.applicationContext as? Application ?: context
            PortalSyncEnvironment.preferences(app).edit { it.remove(TEST_EPOCH_PREF_KEY) }
        }
        AcademicHistoryStoreRegistry.clearAllForTest(context, dbName)
    }
}
