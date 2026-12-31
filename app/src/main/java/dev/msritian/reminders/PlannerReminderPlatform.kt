package dev.msritian.reminders

import android.Manifest
import android.os.Build
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import dev.msritian.portal.PortalAccountStore
import dev.msritian.diagnostics.AppLogs
import dev.msritian.diagnostics.AppEvent
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.PlanItem
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.ui.DashboardModel
import dev.msritian.widget.HomeWidgetManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock

internal object PlannerReminderPrefs {
    val activeAccountId = stringPreferencesKey("active_account_id")
    val activeProfile = stringPreferencesKey("active_profile")
    val permissionRequested = booleanPreferencesKey("planner_reminders_permission_requested")
    val armedReminders = stringSetPreferencesKey("planner_reminders_armed")
    val deliveredReminders = stringSetPreferencesKey("planner_reminders_delivered")
    val nextTriggerAt = longPreferencesKey("planner_reminders_next_trigger_at")
    val scheduledCount = intPreferencesKey("planner_reminders_scheduled_count")

    fun enabledForAccount(accountId: String) =
        booleanPreferencesKey("planner_reminders_enabled_$accountId")
}

internal object PlannerReminderIntents {
    const val ACTION_OPEN_PLANNER_REMINDER = "dev.msritian.reminders.OPEN_PLANNER"
    const val ACTION_FIRE_REMINDER = "dev.msritian.reminders.FIRE_REMINDER"
    const val ACTION_COMPLETE_REMINDER = "dev.msritian.reminders.COMPLETE_REMINDER"
    const val EXTRA_PLANNER_PROFILE_ID = "dev.msritian.extra.PLANNER_PROFILE_ID"
    const val EXTRA_PLANNER_ITEM_ID = "dev.msritian.extra.PLANNER_ITEM_ID"
}

internal const val PLANNER_REMINDER_CHANNEL_ID = "planner_reminders"
internal const val PLANNER_NOTIFICATION_ID = 6101
internal const val PLANNER_ALARM_REQUEST_CODE = 6102
private const val TOKEN_ACTION = "dev.msritian.reminders.TOKEN_ACTION"
private const val REMINDER_ACCENT_COLOR = 0xFF1B4ED8.toInt()
private const val BROADCAST_TIMEOUT_MS = 8_000L

internal data class SystemNotificationStatus(
    val permissionGranted: Boolean,
    val appNotificationsEnabled: Boolean,
    val channelEnabled: Boolean,
) {
    val canPost: Boolean
        get() = permissionGranted && appNotificationsEnabled && channelEnabled
}

internal fun checkSystemNotificationStatus(context: Context): SystemNotificationStatus {
    PlannerReminderManager.statusOverride?.let { return it }
    return notificationStatus(context, PLANNER_REMINDER_CHANNEL_ID)
}

internal fun notificationStatus(context: Context, channelId: String): SystemNotificationStatus {
    // Android 11–12 have app and channel switches but no runtime notification permission.
    val permissionGranted = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val nm = context.getSystemService(NotificationManager::class.java)
    val appEnabled = nm?.areNotificationsEnabled() == true
    val channel = nm?.getNotificationChannel(channelId)
    val channelEnabled = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    return SystemNotificationStatus(
        permissionGranted = permissionGranted,
        appNotificationsEnabled = appEnabled,
        channelEnabled = channelEnabled,
    )
}

internal fun ensureReminderNotificationChannel(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = NotificationChannel(
        PLANNER_REMINDER_CHANNEL_ID,
        context.getString(R.string.planner_reminder_channel_name),
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = context.getString(R.string.planner_reminder_channel_desc)
        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
    }
    nm.createNotificationChannel(channel)
}

internal fun openNotificationSettings(
    context: Context,
    channelId: String = PLANNER_REMINDER_CHANNEL_ID,
): Boolean {
    if (Build.VERSION.SDK_INT < 34) {
        val status = notificationStatus(context, channelId)
        if (status.permissionGranted && status.appNotificationsEnabled && !status.channelEnabled) {
            val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(channelIntent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Fall back to the app notification screen.
            }
        }
    }
    val notificationIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val detailsIntent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(notificationIntent)
        true
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(detailsIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

internal fun buildPlannerReminderNotification(
    context: Context,
    item: PlanItem,
    courseCode: String?,
    triggerAtMillis: Long,
    notificationTag: String,
): Notification {
    val minute = requireNotNull(item.minute) { "Reminder notification requires a timed item." }

    val tapIntent = Intent(context, MainActivity::class.java).apply {
        action = PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER
        identifier = notificationTag
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, item.profileId)
        putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, item.id)
    }
    val tapPendingIntent = PendingIntent.getActivity(
        context,
        requestCodeForTag(notificationTag, 1),
        tapIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val completeIntent = Intent(context, PlannerReminderReceiver::class.java).apply {
        action = PlannerReminderIntents.ACTION_COMPLETE_REMINDER
        identifier = item.toReminderToken()?.encode()
        putExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID, item.profileId)
        putExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID, item.id)
    }
    val completePendingIntent = PendingIntent.getBroadcast(
        context,
        requestCodeForTag(notificationTag, 2),
        completeIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val completeAction = Notification.Action.Builder(
        Icon.createWithResource(context, R.drawable.ic_planner),
        context.getString(R.string.planner_reminder_action_done),
        completePendingIntent,
    ).build()

    // Lock-screen public version omits user titles, course codes, times, and actions.
    val publicSummary = Notification.Builder(context, PLANNER_REMINDER_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_planner)
        .setColor(REMINDER_ACCENT_COLOR)
        .setContentTitle(context.getString(R.string.app_name))
        .setContentText(context.getString(R.string.planner_reminder_public_text))
        .setCategory(Notification.CATEGORY_REMINDER)
        .setAutoCancel(true)
        .setShowWhen(false)
        .build()

    val details = formatPrivateNotificationDetails(
        kind = item.kind,
        courseCode = courseCode,
        minute = minute,
    )

    return Notification.Builder(context, PLANNER_REMINDER_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_planner)
        .setColor(REMINDER_ACCENT_COLOR)
        .setContentTitle(item.title)
        .setContentText(details)
        .setContentIntent(tapPendingIntent)
        .addAction(completeAction)
        .setCategory(Notification.CATEGORY_REMINDER)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setPublicVersion(publicSummary)
        .addExtras(android.os.Bundle().apply { putBoolean(TOKEN_ACTION, true) })
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(true)
        .setWhen(triggerAtMillis)
        .build()
}

private fun requestCodeForTag(tag: String, salt: Int): Int =
    (tag.hashCode() * 31 + salt) and 0x7FFF_FFFF

internal interface ReminderAlarmPort {
    fun scheduleAt(triggerAtMillis: Long)
    fun cancel()
}

internal interface ReminderNotifierPort {
    fun post(item: PlanItem, courseCode: String?, triggerAtMillis: Long, notificationTag: String)
    fun matches(item: PlanItem, courseCode: String?, trigger: Long, tag: String): Boolean
    fun cancelOutside(validTags: Set<String>)
    fun cancelAll()
    fun activeNotificationTags(): Set<String>
}

internal class AndroidReminderAlarmPort(private val context: Context) : ReminderAlarmPort {
    override fun scheduleAt(triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, PlannerReminderReceiver::class.java)
            .setAction(PlannerReminderIntents.ACTION_FIRE_REMINDER)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            PLANNER_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }

    override fun cancel() {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, PlannerReminderReceiver::class.java)
            .setAction(PlannerReminderIntents.ACTION_FIRE_REMINDER)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            PLANNER_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}

internal class AndroidReminderNotifierPort(private val context: Context) : ReminderNotifierPort {
    override fun post(
        item: PlanItem,
        courseCode: String?,
        triggerAtMillis: Long,
        notificationTag: String,
    ) {
        check(notificationStatus(context, PLANNER_REMINDER_CHANNEL_ID).canPost)
        val nm = requireNotNull(context.getSystemService(NotificationManager::class.java))
        ensureReminderNotificationChannel(context)
        val notification = buildPlannerReminderNotification(
            context = context,
            item = item,
            courseCode = courseCode,
            triggerAtMillis = triggerAtMillis,
            notificationTag = notificationTag,
        )
        nm.notify(notificationTag, PLANNER_NOTIFICATION_ID, notification)
    }

    override fun matches(item: PlanItem, courseCode: String?, trigger: Long, tag: String): Boolean {
        val active = context.getSystemService(NotificationManager::class.java)?.activeNotifications
            ?.firstOrNull { it.id == PLANNER_NOTIFICATION_ID && it.tag == tag }?.notification ?: return false
        return active.extras.getBoolean(TOKEN_ACTION) && active.`when` == trigger &&
            active.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == item.title &&
            active.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ==
                formatPrivateNotificationDetails(item.kind, courseCode, requireNotNull(item.minute))
    }

    override fun cancelOutside(validTags: Set<String>) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        for (active in nm.activeNotifications) {
            if (active.id == PLANNER_NOTIFICATION_ID && active.tag !in validTags) {
                nm.cancel(active.tag, active.id)
            }
        }
    }

    override fun cancelAll() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        for (active in nm.activeNotifications) {
            if (active.id == PLANNER_NOTIFICATION_ID) {
                nm.cancel(active.tag, active.id)
            }
        }
    }

    override fun activeNotificationTags(): Set<String> {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return emptySet()
        return nm.activeNotifications
            .asSequence()
            .filter { it.id == PLANNER_NOTIFICATION_ID }
            .mapNotNull { it.tag }
            .toSet()
    }
}

internal object PlannerReminderManager {
    private val reconcileMutex = Mutex()

    @Volatile
    internal var alarmPortOverride: ReminderAlarmPort? = null

    @Volatile
    internal var notifierPortOverride: ReminderNotifierPort? = null

    @Volatile
    internal var statusOverride: SystemNotificationStatus? = null

    internal fun clearTestOverrides() {
        alarmPortOverride = null
        notifierPortOverride = null
        statusOverride = null
        storeOverride = null
        plansOverride = null
        accountOverride = null
        lockedOverride = null
    }

    private fun alarmPort(context: Context): ReminderAlarmPort =
        alarmPortOverride ?: AndroidReminderAlarmPort(context)

    private fun notifierPort(context: Context): ReminderNotifierPort =
        notifierPortOverride ?: AndroidReminderNotifierPort(context)

    @Volatile internal var storeOverride: DataStore<Preferences>? = null
    @Volatile internal var plansOverride: (suspend (String) -> List<PlanItem>)? = null
    @Volatile internal var accountOverride: (() -> String?)? = null
    @Volatile internal var lockedOverride: Boolean? = null

    private fun locked(app: Application) = lockedOverride ?:
        (app.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked == true)

    private fun verifiedAccount(app: Application, prefs: Preferences) =
        reminderAccount(prefs[PlannerReminderPrefs.activeAccountId], locked(app)) {
            val reader = accountOverride
            if (reader != null) reader() else PortalAccountStore(app).current()?.id
        }

    suspend fun <T> mutate(block: suspend () -> T): T = reconcileMutex.withLock { block() }

    suspend fun reconcile(context: Context) {
        handleBroadcast(context, "", null, null)
    }

    suspend fun bindAccount(app: Application, id: String?): Boolean = withContext(Dispatchers.IO) {
        mutate {
            val store = PortalSyncEnvironment.preferences(app)
            val previous = store.data.first()[PlannerReminderPrefs.activeAccountId]
            if (previous == id || locked(app) || PortalAccountStore(app).current()?.id != id) {
                return@mutate false
            }
            if (previous != null) clearLocked(app, removeSelection = id == null)
            if (id != null) store.edit { it[PlannerReminderPrefs.activeAccountId] = id }
            previous != null
        }
    }

    suspend fun onSignedOut(context: Context, forget: () -> Unit = {}) {
        val app = context.applicationContext as Application
        withContext(Dispatchers.IO + NonCancellable) {
            mutate {
                try {
                    forget()
                } finally {
                    try {
                        clearLocked(app, removeSelection = true)
                    } catch (_: Exception) {
                        defer(app, 0, locked(app))
                    }
                }
            }
        }
    }

    private suspend fun clearLocked(app: Application, removeSelection: Boolean) {
        val notifications = runCatching { notifierPort(app).cancelAll() }
        val alarm = runCatching { alarmPort(app).cancel() }
        val recovery = runCatching { PlannerRecovery.cancel(app, resetAttempt = false) }
        (storeOverride ?: PortalSyncEnvironment.preferences(app)).edit { prefs ->
            if (removeSelection) {
                prefs.remove(PlannerReminderPrefs.activeAccountId)
                prefs.remove(PlannerReminderPrefs.activeProfile)
            }
            prefs.remove(PlannerReminderPrefs.armedReminders)
            prefs.remove(PlannerReminderPrefs.deliveredReminders)
            prefs.remove(PlannerReminderPrefs.nextTriggerAt)
            prefs.remove(PlannerReminderPrefs.scheduledCount)
        }
        notifications.getOrThrow()
        alarm.getOrThrow()
        recovery.getOrThrow()
        PlannerRecovery.cancelAlarmOnly(app)
    }

    suspend fun setEnabled(app: Application, account: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        mutate {
            val store = PortalSyncEnvironment.preferences(app)
            val updated = store.edit { prefs ->
                if (prefs[PlannerReminderPrefs.activeAccountId] == account) {
                    prefs[PlannerReminderPrefs.enabledForAccount(account)] = enabled
                }
            }
            if (!enabled && updated[PlannerReminderPrefs.activeAccountId] == account) {
                // Explicit opt-out supersedes recovery even if the device just locked.
                try {
                    clearLocked(app, removeSelection = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    defer(app, 0, locked(app))
                }
            }
        }
    }

    suspend fun onAccountChanged(context: Context) = reconcile(context)

    private val widgetRefreshActions = setOf(
        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
    )

    suspend fun handleBroadcast(
        context: Context, action: String, profileId: String?, itemId: String?,
        attempt: Int = 0, actionToken: String? = null,
    ) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            var completed = false
            mutate {
                var snapshot: Preferences? = null
                try {
                    val prefs = (storeOverride ?: PortalSyncEnvironment.preferences(app)).data.first()
                    snapshot = prefs
                    val state = verifiedAccount(app, prefs)
                    withReminderAccount(state) { account ->
                        if (account == null) {
                            // A cleanup failure must never re-arm the previous account's tokens.
                            snapshot = null
                            clearLocked(app, removeSelection = false)
                        } else {
                            if (action == PlannerReminderIntents.ACTION_COMPLETE_REMINDER &&
                                !profileId.isNullOrBlank() && !itemId.isNullOrBlank()
                            ) {
                                completed = completeLocked(app, prefs, account, profileId, itemId, actionToken)
                            }
                            reconcileLocked(app, prefs, account)
                            PlannerRecovery.cancel(app)
                        }
                    }
                    when (state) {
                        is ReminderAccount.Available, ReminderAccount.SignedOut, ReminderAccount.Mismatch -> Unit
                        ReminderAccount.Invalid -> {
                            PlannerRecovery.cancel(app)
                            AppLogs.event(app, AppEvent.REMINDER_EXHAUSTED)
                        }
                        else -> {
                            defer(app, attempt, state == ReminderAccount.Locked, prefs)
                        }
                    }
                } catch (e: CancellationException) {
                    defer(app, attempt, locked(app), snapshot, storageFailure = true)
                    throw e
                } catch (_: Exception) {
                    defer(app, attempt, locked(app), snapshot, storageFailure = true)
                }
            }
            if (completed || action in widgetRefreshActions) HomeWidgetManager.refresh(app)
        }
    }

    private fun defer(
        app: Application, attempt: Int, locked: Boolean, prefs: Preferences? = null,
        storageFailure: Boolean = false,
    ) {
        val armed = prefs?.get(PlannerReminderPrefs.armedReminders).orEmpty()
        val expected = prefs?.get(PlannerReminderPrefs.activeAccountId)
        if (prefs != null && armed.isEmpty() && prefs[PlannerReminderPrefs.deliveredReminders].isNullOrEmpty() &&
            (expected == null || prefs[PlannerReminderPrefs.enabledForAccount(expected)] != true) &&
            runCatching { notifierPort(app).activeNotificationTags().isEmpty() }.getOrDefault(false)
        ) {
            // A partial opt-out may have cleared tracking before cancellation succeeded.
            if (runCatching { alarmPort(app).cancel() }.isSuccess) {
                runCatching { PlannerRecovery.cancel(app) }
                return
            }
            PlannerRecovery.setCleanupPending(app, true)
        }
        val clock = PortalSyncEnvironment.clock()
        val nowMillis = clock.millis()
        val zoneId = clock.zone
        // A consumed alarm or reboot must not strand later entries if Room is unavailable.
        runCatching {
            nextTrackedAlarm(armed, nowMillis, zoneId)?.let { alarmPort(app).scheduleAt(it) }
        }
        val newestDue = newestDueSlot(armed, nowMillis, zoneId)
        val effectiveAttempt = recoveryAttempt(
            PlannerRecovery.completedAttempts(app), attempt, PlannerRecovery.previousDue(app), newestDue,
        )
        if (prefs == null) PlannerRecovery.setCleanupPending(app, true)
        val cleanupPending = PlannerRecovery.isCleanupPending(app)

        // Dismissed historical deliveredReminders must not force locked retry polling; pending failed cleanups must.
        val keepWithoutOverdue = prefs == null || cleanupPending || storageFailure || !locked
        val exhausted = recoveryDelayMillis(effectiveAttempt) == null
        val delay = if (prefs == null) {
            recoveryDelayMillis(effectiveAttempt)
        } else {
            adaptiveRecoveryDelayMillis(effectiveAttempt, armed, nowMillis, zoneId, keepWithoutOverdue)
        }
        runCatching {
            if (delay == null) {
                // Zero-alarm live unlock listener catches pre-lock edits without unregister/re-register gaps.
                if (locked && (armed.isNotEmpty() || prefs == null)) {
                    PlannerRecovery.cancelAlarmOnly(app, resetAttempt = !exhausted && armed.isEmpty())
                    PlannerRecovery.listen(app, true)
                } else {
                    PlannerRecovery.cancel(app, resetAttempt = !exhausted)
                }
            } else {
                PlannerRecovery.schedule(app, effectiveAttempt, delay, newestDue)
                PlannerRecovery.listen(app, locked)
            }
            AppLogs.event(app, when {
                exhausted -> AppEvent.REMINDER_EXHAUSTED
                locked -> AppEvent.REMINDER_LOCKED
                else -> AppEvent.REMINDER_DEFERRED
            })
        }
    }

    private suspend fun completeLocked(
        app: Application, prefs: Preferences, account: String, profileId: String, itemId: String,
        actionToken: String?,
    ): Boolean {
        if (prefs[PlannerReminderPrefs.enabledForAccount(account)] != true) return false
        val db = DashboardModel.sharedDatabase(app)
        val dao = db.academicDao()
        return db.withTransaction {
            val visible = dao.findAllProfiles().filter { it.belongsToPortalAccount(account) }
            val active = visible.firstOrNull { it.id == prefs[PlannerReminderPrefs.activeProfile] }
                ?: visible.maxByOrNull { it.semester }
            if (active?.id != profileId) return@withTransaction false
            val plan = dao.findPlan(profileId, itemId) ?: return@withTransaction false
            val token = plan.toReminderToken()?.encode() ?: return@withTransaction false
            if (token !in prefs[PlannerReminderPrefs.deliveredReminders].orEmpty() ||
                actionToken != token || locked(app)
            ) return@withTransaction false
            dao.savePlan(plan.copy(completed = true))
            true
        }
    }

    private suspend fun reconcileLocked(app: Application, prefs: Preferences, accountId: String) {
        val store = storeOverride ?: PortalSyncEnvironment.preferences(app)
        val enabled = prefs[PlannerReminderPrefs.enabledForAccount(accountId)] == true
        val selectedProfileId = prefs[PlannerReminderPrefs.activeProfile]
        val previousArmed = prefs[PlannerReminderPrefs.armedReminders].orEmpty()
        val previousDelivered = prefs[PlannerReminderPrefs.deliveredReminders].orEmpty()

        val clock: Clock = PortalSyncEnvironment.clock()
        val nowMillis = clock.millis()
        val zoneId = clock.zone

        val repo = DashboardModel.sharedRepository(app)
        val activeProfile = run {
            val visible = repo.profiles.first().filter { it.belongsToPortalAccount(accountId) }
            visible.firstOrNull { it.id == selectedProfileId } ?: visible.maxByOrNull { it.semester }
        }
        val plans = if (activeProfile != null) {
            plansOverride?.invoke(activeProfile.id) ?: repo.plans(activeProfile.id).first()
        } else emptyList()
        val status = checkSystemNotificationStatus(app)

        val result = reconcilePlannerReminders(
            enabled = enabled,
            permissionGranted = status.canPost,
            accountId = accountId,
            activeProfile = activeProfile,
            plans = plans,
            previousArmed = previousArmed,
            previousDelivered = previousDelivered,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )

        val alarm = alarmPort(app)
        val notifier = notifierPort(app)

        val needCourses = (
            result.dueReminders.any { it.item.courseId != null } ||
                result.validNotificationTags.isNotEmpty()
            )
        val coursesById = if (needCourses && activeProfile != null) {
            repo.courses(activeProfile.id).first().associate { it.course.id to it.course.code }
        } else {
            emptyMap()
        }

        val latest = store.data.first()
        check(latest[PlannerReminderPrefs.activeProfile] == selectedProfileId)
        check(latest[PlannerReminderPrefs.enabledForAccount(accountId)] == prefs[PlannerReminderPrefs.enabledForAccount(accountId)])
        check(verifiedAccount(app, latest) == ReminderAccount.Available(accountId))
        check(checkSystemNotificationStatus(app).canPost == status.canPost)
        val justPostedTags = HashSet<String>()
        if (status.canPost && result.dueReminders.isNotEmpty()) {
            for (due in result.dueReminders) {
                val courseCode = due.item.courseId?.let { coursesById[it] }
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) {
                    check(!locked(app))
                    if (!notifier.matches(due.item, courseCode, due.triggerAtMillis, due.notificationTag)) {
                        notifier.post(due.item, courseCode, due.triggerAtMillis, due.notificationTag)
                    }
                    // Commit each delivery before another due item can fail or cancellation resumes.
                    store.edit { editable ->
                        val key = PlannerReminderPrefs.deliveredReminders
                        editable[key] = editable[key].orEmpty() + due.token.encode()
                    }
                    AppLogs.event(app, AppEvent.REMINDER_DELIVERED)
                }
                justPostedTags += due.notificationTag
            }
        }

        // Refresh already-visible notifications silently if an open timed item's title/course changed.
        if (status.canPost && activeProfile != null && result.validNotificationTags.isNotEmpty()) {
            val activeTags = notifier.activeNotificationTags()
            for (item in plans) {
                val token = item.toReminderToken() ?: continue
                val encoded = token.encode()
                if (encoded !in result.nextDelivered) continue
                val tag = notificationTagForPlan(item.profileId, item.id)
                if (tag in activeTags && tag !in justPostedTags) {
                    val date = parsePlanDateOrNull(item.date) ?: continue
                    val triggerAt = computeReminderTriggerMillis(date, token.minute, zoneId) ?: continue
                    currentCoroutineContext().ensureActive()
                    check(!locked(app))
                    if (notifier.matches(item, item.courseId?.let { coursesById[it] }, triggerAt, tag)) continue
                    notifier.post(
                        item = item,
                        courseCode = item.courseId?.let { coursesById[it] },
                        triggerAtMillis = triggerAt,
                        notificationTag = tag,
                    )
                }
            }
        }

        if (result.validNotificationTags.isEmpty()) {
            notifier.cancelAll()
        } else {
            notifier.cancelOutside(result.validNotificationTags)
        }

        val nextAlarmMillis = result.nextAlarmTriggerMillis
        if (nextAlarmMillis != null) {
            alarm.scheduleAt(nextAlarmMillis)
        } else {
            alarm.cancel()
        }

        updatePreferenceTrackingIfChanged(
            prefs = prefs,
            store = store,
            nextArmed = result.nextArmed,
            nextDelivered = result.nextDelivered,
            nextAlarmMillis = nextAlarmMillis,
            scheduledCount = result.scheduledCount,
        )
    }

    private suspend fun updatePreferenceTrackingIfChanged(
        prefs: Preferences,
        store: androidx.datastore.core.DataStore<Preferences>,
        nextArmed: Set<String>,
        nextDelivered: Set<String>,
        nextAlarmMillis: Long?,
        scheduledCount: Int,
    ) {
        val currentArmed = prefs[PlannerReminderPrefs.armedReminders].orEmpty()
        val currentDelivered = prefs[PlannerReminderPrefs.deliveredReminders].orEmpty()
        val currentNext = prefs[PlannerReminderPrefs.nextTriggerAt]
        val currentCount = prefs[PlannerReminderPrefs.scheduledCount] ?: 0
        if (currentArmed == nextArmed &&
            currentDelivered == nextDelivered &&
            currentNext == nextAlarmMillis &&
            currentCount == scheduledCount
        ) {
            return
        }
        store.edit { editable ->
            if (nextArmed.isEmpty()) editable.remove(PlannerReminderPrefs.armedReminders)
            else editable[PlannerReminderPrefs.armedReminders] = nextArmed

            if (nextDelivered.isEmpty()) editable.remove(PlannerReminderPrefs.deliveredReminders)
            else editable[PlannerReminderPrefs.deliveredReminders] = nextDelivered

            if (nextAlarmMillis == null) editable.remove(PlannerReminderPrefs.nextTriggerAt)
            else editable[PlannerReminderPrefs.nextTriggerAt] = nextAlarmMillis

            if (scheduledCount == 0) editable.remove(PlannerReminderPrefs.scheduledCount)
            else editable[PlannerReminderPrefs.scheduledCount] = scheduledCount
        }
    }
}

class PlannerReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val attempt = intent.getIntExtra(RETRY_ATTEMPT, 0)
        val profileId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID)
        val itemId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID)
        val pendingResult = goAsync()
        val work = receiverScope.launch {
            runCatching {
                PlannerRecovery.scheduleIfAbsent(appContext, attempt,
                    consumed = action == RETRY_REMINDERS || action == Intent.ACTION_BOOT_COMPLETED)
            }
            try {
                PlannerReminderManager.handleBroadcast(
                    appContext, action, profileId, itemId, attempt, intent.identifier,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The pre-armed retry covers failures before reconciliation started.
            }
        }
        // A blocking platform call may not observe coroutine cancellation immediately.
        receiverScope.launch(Dispatchers.Default) {
            try {
                withTimeoutOrNull(BROADCAST_TIMEOUT_MS) { work.join() }
            } finally {
                work.cancel()
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val SUPPORTED_ACTIONS = setOf(
            RETRY_REMINDERS, UNLOCK_REMINDERS,
            PlannerReminderIntents.ACTION_FIRE_REMINDER,
            PlannerReminderIntents.ACTION_COMPLETE_REMINDER,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
