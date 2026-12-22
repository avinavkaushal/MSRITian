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
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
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
        identifier = notificationTag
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
        .setShowWhen(true)
        .setWhen(triggerAtMillis)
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
        if (!notificationStatus(context, PLANNER_REMINDER_CHANNEL_ID).canPost) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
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
    }

    private fun alarmPort(context: Context): ReminderAlarmPort =
        alarmPortOverride ?: AndroidReminderAlarmPort(context)

    private fun notifierPort(context: Context): ReminderNotifierPort =
        notifierPortOverride ?: AndroidReminderNotifierPort(context)

    suspend fun reconcile(context: Context) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            reconcileMutex.withLock {
                reconcileLocked(app)
            }
        }
    }

    suspend fun onSignedOut(context: Context) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            reconcileMutex.withLock {
                runCatching {
                    alarmPort(app).cancel()
                    notifierPort(app).cancelAll()
                    PortalSyncEnvironment.preferences(app).edit { prefs ->
                        prefs.remove(PlannerReminderPrefs.activeAccountId)
                        prefs.remove(PlannerReminderPrefs.activeProfile)
                        prefs.remove(PlannerReminderPrefs.armedReminders)
                        prefs.remove(PlannerReminderPrefs.deliveredReminders)
                        prefs.remove(PlannerReminderPrefs.nextTriggerAt)
                        prefs.remove(PlannerReminderPrefs.scheduledCount)
                    }
                }
            }
        }
    }

    suspend fun onAccountChanged(context: Context) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            reconcileMutex.withLock {
                runCatching {
                    alarmPort(app).cancel()
                    notifierPort(app).cancelAll()
                    PortalSyncEnvironment.preferences(app).edit { prefs ->
                        prefs.remove(PlannerReminderPrefs.armedReminders)
                        prefs.remove(PlannerReminderPrefs.deliveredReminders)
                        prefs.remove(PlannerReminderPrefs.nextTriggerAt)
                        prefs.remove(PlannerReminderPrefs.scheduledCount)
                    }
                }
                reconcileLocked(app)
            }
        }
    }

    private val widgetRefreshActions = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_DATE_CHANGED,
        Intent.ACTION_TIME_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
    )

    suspend fun handleBroadcast(
        context: Context,
        action: String,
        profileId: String?,
        itemId: String?,
    ) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            reconcileMutex.withLock {
                try {
                    var completedFromNotification = false
                    if (action == PlannerReminderIntents.ACTION_COMPLETE_REMINDER &&
                        !profileId.isNullOrBlank() &&
                        !itemId.isNullOrBlank()
                    ) {
                        completedFromNotification = completePlanFromNotificationLocked(app, profileId, itemId)
                    }
                    reconcileLocked(app)
                    if (completedFromNotification || action in widgetRefreshActions) {
                        HomeWidgetManager.refresh(app)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Never crash a system broadcast receiver on transient storage or OS state errors.
                }
            }
        }
    }

    private fun verifiedAccount(app: Application, prefs: Preferences): String? =
        prefs[PlannerReminderPrefs.activeAccountId]?.takeIf { expected ->
            runCatching { dev.msritian.portal.PortalAccountStore(app).current()?.id }.getOrNull() == expected
        }

    private suspend fun completePlanFromNotificationLocked(
        app: Application,
        profileId: String,
        itemId: String,
    ): Boolean {
        val store = PortalSyncEnvironment.preferences(app)
        val prefs = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()
        val accountId = verifiedAccount(app, prefs) ?: return false
        val selectedProfileId = prefs[PlannerReminderPrefs.activeProfile]
        val repo = DashboardModel.sharedRepository(app)
        val visible = repo.profiles.first().filter { it.belongsToPortalAccount(accountId) }
        val activeProfile = visible.firstOrNull { it.id == selectedProfileId }
            ?: visible.maxByOrNull { it.semester }
            ?: return false
        if (activeProfile.id != profileId || !activeProfile.belongsToPortalAccount(accountId)) return false
        val plan = repo.plans(profileId).first().firstOrNull { it.id == itemId } ?: return false
        if (!plan.completed) {
            repo.savePlan(profileId, plan.copy(completed = true))
            return true
        }
        return false
    }

    private suspend fun reconcileLocked(app: Application) {
        val store = PortalSyncEnvironment.preferences(app)
        val prefs = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()
        val accountId = verifiedAccount(app, prefs)
        val enabled = accountId != null && prefs[PlannerReminderPrefs.enabledForAccount(accountId)] == true
        val selectedProfileId = prefs[PlannerReminderPrefs.activeProfile]
        val previousArmed = prefs[PlannerReminderPrefs.armedReminders].orEmpty()
        val previousDelivered = prefs[PlannerReminderPrefs.deliveredReminders].orEmpty()

        val clock: Clock = PortalSyncEnvironment.clock()
        val nowMillis = clock.millis()
        val zoneId = clock.zone

        val repo = DashboardModel.sharedRepository(app)
        val activeProfile = if (accountId != null) {
            val visible = repo.profiles.first().filter { it.belongsToPortalAccount(accountId) }
            visible.firstOrNull { it.id == selectedProfileId } ?: visible.maxByOrNull { it.semester }
        } else {
            null
        }
        val plans = if (activeProfile != null) repo.plans(activeProfile.id).first() else emptyList()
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

        val needCourses = activeProfile != null && (
            result.dueReminders.any { it.item.courseId != null } ||
                result.validNotificationTags.isNotEmpty()
            )
        val coursesById = if (needCourses && activeProfile != null) {
            repo.courses(activeProfile.id).first().associate { it.course.id to it.course.code }
        } else {
            emptyMap()
        }

        val justPostedTags = HashSet<String>()
        if (status.canPost && result.dueReminders.isNotEmpty()) {
            for (due in result.dueReminders) {
                val courseCode = due.item.courseId?.let { coursesById[it] }
                notifier.post(
                    item = due.item,
                    courseCode = courseCode,
                    triggerAtMillis = due.triggerAtMillis,
                    notificationTag = due.notificationTag,
                )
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
        val pendingResult = goAsync()
        val profileId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID)
        val itemId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID)
        receiverScope.launch {
            try {
                withTimeoutOrNull(BROADCAST_TIMEOUT_MS) {
                    PlannerReminderManager.handleBroadcast(
                        context = appContext,
                        action = action,
                        profileId = profileId,
                        itemId = itemId,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val SUPPORTED_ACTIONS = setOf(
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
