package dev.msritian.reminders

import dev.msritian.portal.configure
import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.R
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.ui.DashboardModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class PlannerRemindersTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val dbName = "test-planner-reminders.db"
    private val zone = ZoneId.of("Asia/Kolkata")

    private class SpyAlarmPort : ReminderAlarmPort {
        val scheduledTimes = mutableListOf<Long>()
        var cancelCount = 0
        var activeScheduledMillis: Long? = null

        override fun scheduleAt(triggerAtMillis: Long) {
            scheduledTimes += triggerAtMillis
            activeScheduledMillis = triggerAtMillis
        }

        override fun cancel() {
            cancelCount++
            activeScheduledMillis = null
        }
    }

    private class SpyNotifierPort : ReminderNotifierPort {
        data class Posted(
            val item: PlanItem,
            val courseCode: String?,
            val triggerAtMillis: Long,
            val tag: String,
        )

        val posted = mutableListOf<Posted>()
        val active = linkedMapOf<String, Posted>()
        var cancelAllCount = 0

        override fun post(item: PlanItem, courseCode: String?, triggerAtMillis: Long, notificationTag: String) {
            val entry = Posted(item, courseCode, triggerAtMillis, notificationTag)
            posted += entry
            active[notificationTag] = entry
        }

        override fun matches(item: PlanItem, courseCode: String?, trigger: Long, tag: String) =
            active[tag] == Posted(item, courseCode, trigger, tag)

        override fun cancelOutside(validTags: Set<String>) {
            val toRemove = active.keys.filter { it !in validTags }
            toRemove.forEach { active.remove(it) }
        }

        override fun cancelAll() {
            cancelAllCount++
            active.clear()
        }

        override fun activeNotificationTags(): Set<String> = active.keys.toSet()
    }

    private fun fixedClock(year: Int, month: Int, day: Int, hour: Int, minute: Int): Clock {
        val instant = ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant()
        return Clock.fixed(instant, zone)
    }

    private fun resetAll() {
        PlannerReminderManager.clearTestOverrides()
        runBlocking { PlannerReminderManager.onSignedOut(app) }
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(dbName)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        PortalAccountStore(app).forget()
    }

    @Suppress("DEPRECATION")
    @Test
    fun manifestLacksExactAlarmAndReceiverIsNonExported() {
        val packageInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = packageInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in requested)
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in requested)
        assertFalse("android.permission.SCHEDULE_EXACT_ALARM" in requested)
        assertFalse("android.permission.USE_EXACT_ALARM" in requested)
        // Sync confirmation uses VIBRATE independently of reminder scheduling.
        // GeckoView already contributes WAKE_LOCK to the merged app manifest.

        val receiverInfo = app.packageManager.getReceiverInfo(
            ComponentName(app, PlannerReminderReceiver::class.java),
            0,
        )
        assertFalse("PlannerReminderReceiver must not be exported", receiverInfo.exported)
    }

    @Test
    fun lockScreenPublicNotificationExcludesPrivatePlannerDetails() {
        val item = PlanItem(
            profileId = "portal-0123456789abcdef0123456789abcdef-4",
            id = "priv-1",
            kind = PlanKind.EXAM,
            title = "Secret OS Viva Draft",
            date = "2026-12-15",
            minute = 570,
            courseId = "portal-0123456789abcdef0123456789abcdef-4:CS301",
        )
        val triggerMillis = ZonedDateTime.of(2026, 12, 15, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
        val tag = notificationTagForPlan(item.profileId, item.id)
        val notification = buildPlannerReminderNotification(
            context = app,
            item = item,
            courseCode = "CS301",
            triggerAtMillis = triggerMillis,
            notificationTag = tag,
        )

        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("Secret OS Viva Draft", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Exam · CS301 · 09:30", notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNotNull(notification.contentIntent)
        assertEquals(listOf(app.getString(R.string.planner_reminder_action_done)), notification.actions?.map { it.title?.toString() })

        val publicVersion = requireNotNull(notification.publicVersion)
        val publicTitle = publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val publicText = publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertEquals(app.getString(R.string.app_name), publicTitle)
        assertEquals(app.getString(R.string.planner_reminder_public_text), publicText)
        assertFalse(publicTitle.contains("Secret") || publicText.contains("Secret"))
        assertFalse(publicTitle.contains("CS301") || publicText.contains("CS301"))
        assertFalse(publicTitle.contains("09:30") || publicText.contains("09:30"))
        assertTrue(publicVersion.actions.isNullOrEmpty())
    }

    @Test
    fun androidAlarmPortSchedulesAndCancelsPendingIntentWithoutExactPrivileges() {
        val alarmPort = AndroidReminderAlarmPort(app)
        val probeIntent = Intent(app, PlannerReminderReceiver::class.java)
            .setAction(PlannerReminderIntents.ACTION_FIRE_REMINDER)
        try {
            alarmPort.cancel()
            assertNull(
                PendingIntent.getBroadcast(
                    app,
                    PLANNER_ALARM_REQUEST_CODE,
                    probeIntent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            val trigger = Instant.now().plusSeconds(3600).toEpochMilli()
            alarmPort.scheduleAt(trigger)
            assertNotNull(
                PendingIntent.getBroadcast(
                    app,
                    PLANNER_ALARM_REQUEST_CODE,
                    probeIntent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            alarmPort.cancel()
            assertNull(
                PendingIntent.getBroadcast(
                    app,
                    PLANNER_ALARM_REQUEST_CODE,
                    probeIntent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } finally {
            alarmPort.cancel()
        }
    }

    @Test
    fun lifecycleHandlesOptInUntimedEditRescheduleCompleteDeleteAccountIsolationBootAndDenial() = runBlocking {
        PortalSyncEnvironment.configureTestEnvironment(dbName, fixedClock(2026, 12, 15, 9, 0)) {
            error("Reminders must never start portal sync")
        }
        resetAll()
        val alarm = SpyAlarmPort()
        val notifier = SpyNotifierPort()
        PlannerReminderManager.alarmPortOverride = alarm
        PlannerReminderManager.notifierPortOverride = notifier
        PlannerReminderManager.statusOverride = SystemNotificationStatus(
            permissionGranted = true,
            appNotificationsEnabled = true,
            channelEnabled = true,
        )

        try {
            val store = PortalAccountStore(app)
            val accountA = store.configure("1MS24ZZ101", LocalDate.of(2004, 1, 10))
            val profileA4 = Profile("portal-${accountA.id}-4", "Mira Example", 4)
            val cs301 = Course(courseKey(profileA4.id, "CS301"), profileA4.id, "CS301", "OS", CourseType.THEORY)

            val accountB = store.configure("1MS24ZZ102", LocalDate.of(2004, 2, 20))
            val profileB4 = Profile("portal-${accountB.id}-4", "Other Student", 4)
            val cs401 = Course(courseKey(profileB4.id, "CS401"), profileB4.id, "CS401", "Networks", CourseType.THEORY)

            // Switch back to Account A as active signed-in account.
            store.configure("1MS24ZZ101", LocalDate.of(2004, 1, 10))

            val repo = DashboardModel.sharedRepository(app)
            repo.savePortalBatch(AcademicBatch(profileA4, listOf(CourseSnapshot(cs301))), fixedClock(2026, 12, 15, 9, 0).millis())
            repo.savePortalBatch(AcademicBatch(profileB4, listOf(CourseSnapshot(cs401))), fixedClock(2026, 12, 15, 9, 0).millis())

            val prefs = PortalSyncEnvironment.preferences(app)
            prefs.edit {
                it[PlannerReminderPrefs.activeAccountId] = accountA.id
                it[PlannerReminderPrefs.activeProfile] = profileA4.id
            }

            // Account B has a future timed item that must stay completely isolated.
            val itemB = PlanItem(profileB4.id, "b1", PlanKind.DEADLINE, "Account B Task", "2026-12-15", 600, cs401.id)
            repo.savePlan(profileB4.id, itemB)

            // Account A has an untimed item (in-app only) and a timed item at 10:00.
            val untimedA = PlanItem(profileA4.id, "a-untimed", PlanKind.STUDY, "Read chapter 3", "2026-12-15", null, cs301.id)
            val timedA = PlanItem(profileA4.id, "a-timed", PlanKind.EXAM, "OS Quiz", "2026-12-15", 600, cs301.id)
            repo.savePlan(profileA4.id, untimedA)
            repo.savePlan(profileA4.id, timedA)

            // Default opt-in is false -> nothing scheduled or notified.
            PlannerReminderManager.reconcile(app)
            assertNull(alarm.activeScheduledMillis)
            assertTrue(notifier.posted.isEmpty())

            // Opt-in enabled -> schedules 10:00 for timedA only.
            prefs.edit { it[PlannerReminderPrefs.enabledForAccount(accountA.id)] = true }
            PlannerReminderManager.reconcile(app)
            val t1000 = ZonedDateTime.of(2026, 12, 15, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
            assertEquals(t1000, alarm.activeScheduledMillis)
            assertTrue(notifier.posted.isEmpty())

            // Edit title before firing -> alarm stays at 10:00, fired notification reflects edited title.
            val renamedA = timedA.copy(title = "OS Final Quiz")
            repo.savePlan(profileA4.id, renamedA)
            PlannerReminderManager.reconcile(app)
            assertEquals(t1000, alarm.activeScheduledMillis)

            // Advance clock to 10:00 and deliver alarm broadcast.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 10, 0))
            PlannerReminderManager.handleBroadcast(app, PlannerReminderIntents.ACTION_FIRE_REMINDER, null, null)
            assertEquals(1, notifier.posted.size)
            assertEquals("OS Final Quiz", notifier.posted.single().item.title)
            assertEquals("CS301", notifier.posted.single().courseCode)
            assertNull(alarm.activeScheduledMillis)
            assertEquals(setOf(notificationTagForPlan(profileA4.id, "a-timed")), notifier.activeNotificationTags())

            // Once dismissed, delivery must not repeat on a duplicate alarm or resume.
            notifier.active.clear()
            PlannerReminderManager.handleBroadcast(app, PlannerReminderIntents.ACTION_FIRE_REMINDER, null, null)
            PlannerReminderManager.reconcile(app)
            assertEquals(1, notifier.posted.size)
            assertTrue(notifier.activeNotificationTags().isEmpty())

            // Reschedule delivered item to 12:00 -> old active notification cancelled and 12:00 scheduled.
            val rescheduledA = renamedA.copy(minute = 720)
            repo.savePlan(profileA4.id, rescheduledA)
            PlannerReminderManager.reconcile(app)
            val t1200 = ZonedDateTime.of(2026, 12, 15, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
            assertEquals(t1200, alarm.activeScheduledMillis)
            assertTrue(notifier.activeNotificationTags().isEmpty())

            // Simulate reboot / time advance past 12:00 (at 13:30) -> BOOT_COMPLETED delivers missed reminder within 24h.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 13, 30))
            PlannerReminderManager.handleBroadcast(app, Intent.ACTION_BOOT_COMPLETED, null, null)
            assertEquals(2, notifier.posted.size)
            assertEquals(setOf(notificationTagForPlan(profileA4.id, "a-timed")), notifier.activeNotificationTags())

            // Tap notification "Mark done" action -> completes item in Room and removes notification.
            PlannerReminderManager.handleBroadcast(
                app,
                PlannerReminderIntents.ACTION_COMPLETE_REMINDER,
                profileA4.id,
                "a-timed",
                actionToken = rescheduledA.toReminderToken()!!.encode(),
            )
            assertTrue(repo.plans(profileA4.id).first().single { it.id == "a-timed" }.completed)
            assertTrue(notifier.activeNotificationTags().isEmpty())
            assertNull(alarm.activeScheduledMillis)

            // Reopen and edit to 15:00 -> schedules again; then edit to untimed -> cancels alarm.
            val reopenedFuture = rescheduledA.copy(completed = false, minute = 900)
            repo.savePlan(profileA4.id, reopenedFuture)
            PlannerReminderManager.reconcile(app)
            val t1500 = ZonedDateTime.of(2026, 12, 15, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
            assertEquals(t1500, alarm.activeScheduledMillis)

            repo.savePlan(profileA4.id, reopenedFuture.copy(minute = null))
            PlannerReminderManager.reconcile(app)
            assertNull(alarm.activeScheduledMillis)

            // Restore timed for 15:00, then test TIMEZONE_CHANGED and deletion.
            repo.savePlan(profileA4.id, reopenedFuture)
            PlannerReminderManager.reconcile(app)
            assertEquals(t1500, alarm.activeScheduledMillis)

            val tokyo = ZoneId.of("Asia/Tokyo")
            PortalSyncEnvironment.setTestClock(
                Clock.fixed(ZonedDateTime.of(2026, 12, 15, 14, 0, 0, 0, tokyo).toInstant(), tokyo),
            )
            PlannerReminderManager.handleBroadcast(app, Intent.ACTION_TIMEZONE_CHANGED, null, null)
            val t1500Tokyo = ZonedDateTime.of(2026, 12, 15, 15, 0, 0, 0, tokyo).toInstant().toEpochMilli()
            assertEquals(t1500Tokyo, alarm.activeScheduledMillis)

            repo.deletePlan(profileA4.id, "a-timed")
            PlannerReminderManager.reconcile(app)
            assertNull(alarm.activeScheduledMillis)

            // Re-add timed item for 16:00 Tokyo, verify denied permission suppresses alarm & posts.
            val item16 = PlanItem(profileA4.id, "a-denied", PlanKind.REMINDER, "Check grade", "2026-12-15", 960)
            repo.savePlan(profileA4.id, item16)
            PlannerReminderManager.reconcile(app)
            assertNotNull(alarm.activeScheduledMillis)

            PlannerReminderManager.statusOverride = SystemNotificationStatus(
                permissionGranted = false,
                appNotificationsEnabled = false,
                channelEnabled = true,
            )
            PlannerReminderManager.reconcile(app)
            assertNull(alarm.activeScheduledMillis)
            PortalSyncEnvironment.setTestClock(
                Clock.fixed(ZonedDateTime.of(2026, 12, 15, 16, 1, 0, 0, tokyo).toInstant(), tokyo),
            )
            PlannerReminderManager.handleBroadcast(app, PlannerReminderIntents.ACTION_FIRE_REMINDER, null, null)
            assertEquals(2, notifier.posted.size) // Unchanged!

            // Restore permission, schedule new 17:00 item, switch to Account B -> cancels Account A's alarms & notifications,
            // Account B opt-in remains false, and foreign ACTION_COMPLETE_REMINDER against Account A is ignored.
            PlannerReminderManager.statusOverride = SystemNotificationStatus(true, true, true)
            val item17 = PlanItem(profileA4.id, "a-17", PlanKind.DEADLINE, "Submit lab", "2026-12-15", 1020)
            repo.savePlan(profileA4.id, item17)
            PlannerReminderManager.reconcile(app)
            assertNotNull(alarm.activeScheduledMillis)

            store.configure("1MS24ZZ102", LocalDate.of(2004, 2, 20))
            prefs.edit {
                it[PlannerReminderPrefs.activeAccountId] = accountB.id
                it[PlannerReminderPrefs.activeProfile] = profileB4.id
            }
            PlannerReminderManager.onAccountChanged(app)
            assertNull(alarm.activeScheduledMillis)
            assertTrue(notifier.activeNotificationTags().isEmpty())

            // Foreign complete broadcast cannot alter Account A's plan while Account B is signed in.
            PlannerReminderManager.handleBroadcast(
                app,
                PlannerReminderIntents.ACTION_COMPLETE_REMINDER,
                profileA4.id,
                "a-17",
            )
            assertFalse(repo.plans(profileA4.id).first().single { it.id == "a-17" }.completed)

            // Sign out clears tracking and cancels alarms/notifications.
            PlannerReminderManager.onSignedOut(app)
            val finalPrefs = prefs.data.first()
            assertNull(finalPrefs[PlannerReminderPrefs.activeAccountId])
            assertNull(finalPrefs[PlannerReminderPrefs.armedReminders])
            assertNull(finalPrefs[PlannerReminderPrefs.deliveredReminders])
        } finally {
            resetAll()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun lockedAlarmStorageFailuresAndConcurrentRecoveryPreserveScopeAndDelivery() = runBlocking {
        PortalSyncEnvironment.configureTestEnvironment(dbName, fixedClock(2026, 12, 15, 8, 0)) {
            error("No network expected")
        }
        resetAll()
        val manager = PlannerReminderManager
        val alarm = SpyAlarmPort()
        val notifier = SpyNotifierPort()
        manager.alarmPortOverride = alarm
        manager.notifierPortOverride = notifier
        manager.statusOverride = SystemNotificationStatus(true, true, true)
        val account = "0123456789abcdef0123456789abcdef"
        val profile = Profile("portal-$account-4", "Example", 4)
        val store = PortalSyncEnvironment.preferences(app)
        val repo = DashboardModel.sharedRepository(app)
        fun retry() = PendingIntent.getBroadcast(app, 0,
            Intent(app, PlannerReminderReceiver::class.java).setAction(RETRY_REMINDERS),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        try {
            manager.accountOverride = { account }
            manager.lockedOverride = false
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(Course(
                courseKey(profile.id, "CS301"), profile.id, "CS301", "OS", CourseType.THEORY)))),
                fixedClock(2026, 12, 15, 8, 0).millis())
            store.edit {
                it[PlannerReminderPrefs.activeAccountId] = account
                it[PlannerReminderPrefs.activeProfile] = profile.id
                it[PlannerReminderPrefs.enabledForAccount(account)] = true
            }
            val plans = (9..11).map { PlanItem(profile.id, "task-$it", PlanKind.EXAM, "Example", "2026-12-15", it * 60) }
            plans.forEach { repo.savePlan(profile.id, it) }
            manager.reconcile(app)
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 9, 1))
            manager.reconcile(app)
            val before = store.data.first()
            assertEquals(2, before[PlannerReminderPrefs.armedReminders]?.size)
            assertEquals(1, before[PlannerReminderPrefs.deliveredReminders]?.size)
            assertEquals(1, notifier.posted.size)
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 10, 1))
            alarm.activeScheduledMillis = null
            manager.lockedOverride = true
            manager.handleBroadcast(app, PlannerReminderIntents.ACTION_FIRE_REMINDER, null, null)
            manager.handleBroadcast(app, PlannerReminderIntents.ACTION_COMPLETE_REMINDER, profile.id, plans.first().id,
                actionToken = plans.first().toReminderToken()!!.encode())
            assertFalse(repo.plans(profile.id).first().any { it.completed })
            assertNotNull(retry())
            val next = fixedClock(2026, 12, 15, 11, 0).millis()
            assertEquals(next, alarm.activeScheduledMillis)
            manager.lockedOverride = false
            manager.accountOverride = { throw java.security.InvalidKeyException() }
            repeat(2) { manager.handleBroadcast(app, RETRY_REMINDERS, null, null, it + 1) }
            manager.accountOverride = { account }
            manager.storeOverride = object : DataStore<Preferences> by store {
                override val data = kotlinx.coroutines.flow.flow<Preferences> { throw java.io.IOException() }
            }
            manager.reconcile(app)
            manager.storeOverride = null
            manager.plansOverride = { throw android.database.sqlite.SQLiteException() }
            manager.reconcile(app)
            manager.plansOverride = null
            assertEquals(before, store.data.first())
            assertEquals(next, alarm.activeScheduledMillis)
            assertEquals(1, notifier.posted.size)
            assertEquals(1, notifier.active.size)
            val failedWrites = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    throw java.io.IOException()
            }
            manager.storeOverride = failedWrites
            manager.handleBroadcast(app, UNLOCK_REMINDERS, null, null)
            assertEquals(before, store.data.first())
            assertEquals(2, notifier.posted.size)
            manager.storeOverride = null
            coroutineScope {
                for (action in listOf(RETRY_REMINDERS, UNLOCK_REMINDERS, Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED, PlannerReminderIntents.ACTION_FIRE_REMINDER, "")) {
                    launch { manager.handleBroadcast(app, action, null, null) }
                }
            }
            assertNull(retry())
            assertEquals(2, notifier.posted.size)
            assertEquals(2, store.data.first()[PlannerReminderPrefs.deliveredReminders]?.size)
            assertEquals(next, alarm.activeScheduledMillis)
            manager.accountOverride = { "fedcba9876543210fedcba9876543210" }
            manager.storeOverride = failedWrites
            manager.reconcile(app)
            assertNull(alarm.activeScheduledMillis)
            assertTrue(notifier.active.isEmpty())
            assertNotNull(retry())
            manager.storeOverride = null
            manager.accountOverride = { account }
            manager.lockedOverride = true
            manager.reconcile(app)
            assertNotNull(retry())
            manager.setEnabled(app, account, false)
            assertNull(retry())
            assertNull(alarm.activeScheduledMillis)
            assertTrue(notifier.active.isEmpty())
            assertEquals(false, store.data.first()[PlannerReminderPrefs.enabledForAccount(account)])
            manager.lockedOverride = false
            manager.setEnabled(app, account, true)
            manager.reconcile(app)
            assertEquals(next, alarm.activeScheduledMillis)
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 11, 1))
            manager.lockedOverride = true
            manager.reconcile(app)
            assertNotNull(retry())
            manager.onSignedOut(app)
            assertNull(retry())
            assertNull(alarm.activeScheduledMillis)
            assertTrue(notifier.active.isEmpty())
            manager.handleBroadcast(app, RETRY_REMINDERS, null, null)
            assertNull(retry())
            manager.lockedOverride = false
            manager.handleBroadcast(app, RETRY_REMINDERS, null, null)
            assertTrue(notifier.active.isEmpty())
            assertNull(store.data.first()[PlannerReminderPrefs.armedReminders])
        } finally {
            resetAll()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Test fun adaptiveRecoverySkipsFutureOnlyAndExpiredAndCancelsOnPermanentInvalidation() = runBlocking {
        PortalSyncEnvironment.configureTestEnvironment(dbName, fixedClock(2026, 12, 15, 8, 0)) {
            error("No network expected")
        }
        resetAll()
        val manager = PlannerReminderManager
        val alarm = SpyAlarmPort()
        val notifier = SpyNotifierPort()
        manager.alarmPortOverride = alarm
        manager.notifierPortOverride = notifier
        manager.statusOverride = SystemNotificationStatus(true, true, true)
        val account = "0123456789abcdef0123456789abcdef"
        val profile = Profile("portal-$account-4", "Example", 4)
        val store = PortalSyncEnvironment.preferences(app)
        val repo = DashboardModel.sharedRepository(app)
        fun retry() = PendingIntent.getBroadcast(app, 0,
            Intent(app, PlannerReminderReceiver::class.java).setAction(RETRY_REMINDERS),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        try {
            manager.accountOverride = { account }
            manager.lockedOverride = false
            repo.savePortalBatch(AcademicBatch(profile, listOf(CourseSnapshot(Course(
                courseKey(profile.id, "CS301"), profile.id, "CS301", "OS", CourseType.THEORY)))),
                fixedClock(2026, 12, 15, 8, 0).millis())
            store.edit {
                it[PlannerReminderPrefs.activeAccountId] = account
                it[PlannerReminderPrefs.activeProfile] = profile.id
                it[PlannerReminderPrefs.enabledForAccount(account)] = true
            }
            val future = PlanItem(profile.id, "fut-only", PlanKind.EXAM, "Future", "2026-12-15", 600)
            repo.savePlan(profile.id, future)
            manager.reconcile(app)
            assertEquals(fixedClock(2026, 12, 15, 10, 0).millis(), alarm.activeScheduledMillis)

            // Locked with ONLY a future armed reminder (no overdue, no delivered, no active) -> no wasted retry alarm.
            manager.lockedOverride = true
            manager.reconcile(app)
            assertNull("Future-only locked state must not schedule retry polling", retry())
            assertEquals(fixedClock(2026, 12, 15, 10, 0).millis(), alarm.activeScheduledMillis)

            // Advance 1 minute past trigger while locked -> overdue exists -> retry scheduled & attempt advances.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 10, 1))
            manager.reconcile(app)
            assertNotNull("Overdue locked reminder must schedule bounded retry", retry())
            val afterFirstAttempt = PlannerRecovery.savedAttempt(app)
            assertEquals(1, afterFirstAttempt)

            // Non-RETRY broadcast carrying attempt=0 and scheduleIfAbsent must NOT reset backoff.
            PlannerRecovery.scheduleIfAbsent(app, 0)
            assertEquals(afterFirstAttempt, PlannerRecovery.savedAttempt(app))
            manager.handleBroadcast(app, Intent.ACTION_DATE_CHANGED, null, null, attempt = 0)
            assertEquals("An unrelated broadcast must preserve the earlier alarm and budget",
                afterFirstAttempt, PlannerRecovery.savedAttempt(app))
            assertEquals(0, PlannerRecovery.completedAttempts(app))
            PlannerRecovery.scheduleIfAbsent(app, afterFirstAttempt, consumed = true)
            assertEquals(1, PlannerRecovery.completedAttempts(app))
            assertEquals(afterFirstAttempt, PlannerRecovery.savedAttempt(app))
            manager.handleBroadcast(app, RETRY_REMINDERS, null, null, attempt = afterFirstAttempt)
            assertEquals(afterFirstAttempt + 1, PlannerRecovery.savedAttempt(app))

            // Full rollback suspends the unconsumed step. Restoring time must reuse it.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 9, 0))
            manager.reconcile(app)
            assertEquals(afterFirstAttempt, PlannerRecovery.completedAttempts(app))
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 10, 1))
            manager.reconcile(app)
            assertEquals(afterFirstAttempt + 1, PlannerRecovery.savedAttempt(app))

            // Advance past 24h cutoff with no future items -> expired -> retry cancelled cleanly.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 16, 10, 5))
            manager.reconcile(app)
            assertNull("Expired-only locked reminder must stop retrying", retry())

            // Dismissed historical deliveredReminders (empty active notifications, no overdue) must not poll.
            PortalSyncEnvironment.setTestClock(fixedClock(2026, 12, 15, 10, 1))
            notifier.active.clear()
            store.edit {
                it[PlannerReminderPrefs.deliveredReminders] = setOf(future.toReminderToken()!!.encode())
                it.remove(PlannerReminderPrefs.armedReminders)
            }
            manager.reconcile(app)
            assertNull("Dismissed historical reminders must not trigger locked retries", retry())

            // Permanent AEADBadTagException cancels recovery immediately and resets backoff.
            manager.lockedOverride = false
            manager.accountOverride = { throw javax.crypto.AEADBadTagException("invalid") }
            manager.reconcile(app)
            assertNull("Permanent credential failure must cancel recovery", retry())
            assertEquals(0, PlannerRecovery.savedAttempt(app))
        } finally {
            resetAll()
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
