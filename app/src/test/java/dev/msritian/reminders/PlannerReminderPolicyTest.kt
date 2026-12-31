package dev.msritian.reminders

import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PlannerReminderPolicyTest {
    private val accountA = "0123456789abcdef0123456789abcdef"
    private val accountB = "fedcba9876543210fedcba9876543210"
    private val profileA4 = Profile("portal-$accountA-4", "Mira Example", 4)
    private val profileB4 = Profile("portal-$accountB-4", "Other Student", 4)
    private val zoneIst = ZoneId.of("Asia/Kolkata")

    private fun timedPlan(
        id: String = "plan-1",
        profileId: String = profileA4.id,
        kind: PlanKind = PlanKind.EXAM,
        title: String = "OS Quiz",
        date: String = "2026-12-15",
        minute: Int? = 540,
        courseId: String? = "${profileId}:CS301",
        completed: Boolean = false,
    ) = PlanItem(
        profileId = profileId,
        id = id,
        kind = kind,
        title = title,
        date = date,
        minute = minute,
        courseId = courseId,
        completed = completed,
    )

    private fun istMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zoneIst).toInstant().toEpochMilli()

    @Test
    fun reminderTokenEncodesEscapesAndRejectsMalformedInputs() {
        val token = ReminderToken(profileA4.id, "id|with%chars", "2026-12-31", 1439)
        val encoded = token.encode()
        assertEquals(token, ReminderToken.decode(encoded))
        assertNull(ReminderToken.decode("only|two"))
        assertNull(ReminderToken.decode("${profileA4.id}|p1|2026-02-30|540"))
        assertNull(ReminderToken.decode("${profileA4.id}|p1|2026-12-15|1440"))
        assertNull(ReminderToken.decode("${profileA4.id}|p1|2026-12-15|-1"))
        assertNull(ReminderToken.decode("${profileA4.id}|%2|2026-12-15|540"))
    }

    @Test
    fun untimedCompletedAndInvalidItemsAreExcludedFromTokens() {
        assertNull(timedPlan(minute = null).toReminderToken())
        assertNull(timedPlan(completed = true).toReminderToken())
        assertNull(timedPlan(minute = -1).toReminderToken())
        assertNull(timedPlan(minute = 1440).toReminderToken())
        assertNull(timedPlan(date = "2026-02-29").toReminderToken())
        assertNotNull(timedPlan(kind = PlanKind.DEADLINE, minute = 0).toReminderToken())
        assertNotNull(timedPlan(kind = PlanKind.HOLIDAY, minute = 1439).toReminderToken())
    }

    @Test
    fun privateNotificationDetailsFormatCleanlyWithoutSensitiveData() {
        assertEquals("Exam · CS301 · 09:00", formatPrivateNotificationDetails(PlanKind.EXAM, "CS301", 540))
        assertEquals("Deadline · 23:59", formatPrivateNotificationDetails(PlanKind.DEADLINE, null, 1439))
        assertEquals("Study · 08:05", formatPrivateNotificationDetails(PlanKind.STUDY, "   ", 485))
    }

    @Test
    fun optOutAndDeniedPermissionNeverScheduleOrNotify() {
        val futurePlan = timedPlan(date = "2026-12-15", minute = 600)
        val now = istMillis(2026, 12, 15, 9, 0)

        val disabledResult = reconcilePlannerReminders(
            enabled = false,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(futurePlan),
            previousArmed = setOf(futurePlan.toReminderToken()!!.encode()),
            previousDelivered = setOf(futurePlan.toReminderToken()!!.encode()),
            nowMillis = now,
            zoneId = zoneIst,
        )
        assertTrue(disabledResult.nextArmed.isEmpty())
        assertTrue(disabledResult.nextDelivered.isEmpty())
        assertTrue(disabledResult.dueReminders.isEmpty())
        assertNull(disabledResult.nextAlarmTriggerMillis)
        assertEquals(0, disabledResult.scheduledCount)
        assertTrue(disabledResult.validNotificationTags.isEmpty())

        val token = futurePlan.toReminderToken()!!.encode()
        val deniedResult = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = false,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(futurePlan),
            previousArmed = setOf(token),
            previousDelivered = setOf(token),
            nowMillis = now,
            zoneId = zoneIst,
        )
        assertTrue(deniedResult.nextArmed.isEmpty())
        assertEquals(setOf(token), deniedResult.nextDelivered)
        assertTrue(deniedResult.dueReminders.isEmpty())
        assertNull(deniedResult.nextAlarmTriggerMillis)
        assertTrue(deniedResult.validNotificationTags.isEmpty())
    }

    @Test
    fun untimedAndAlreadyPastItemsStayInAppAndDoNotFireRetroactively() {
        val now = istMillis(2026, 12, 15, 10, 0)
        val untimed = timedPlan(id = "untimed", date = "2026-12-15", minute = null)
        val pastItem = timedPlan(id = "past", date = "2026-12-15", minute = 540) // 09:00
        val exactNow = timedPlan(id = "now", date = "2026-12-15", minute = 600) // 10:00
        val futureItem = timedPlan(id = "future", date = "2026-12-15", minute = 660) // 11:00

        val result = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(untimed, pastItem, exactNow, futureItem),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = now,
            zoneId = zoneIst,
        )

        assertEquals(setOf(futureItem.toReminderToken()!!.encode()), result.nextArmed)
        assertTrue(result.dueReminders.isEmpty())
        assertEquals(istMillis(2026, 12, 15, 11, 0), result.nextAlarmTriggerMillis)
        assertEquals(1, result.scheduledCount)
    }

    @Test
    fun schedulesEarliestTriggersOnTimePreventsReplayAndHandlesRescheduleCompletionDeletion() {
        val t1000 = istMillis(2026, 12, 15, 10, 0)
        val t1100 = istMillis(2026, 12, 15, 11, 0)
        val t1200 = istMillis(2026, 12, 15, 12, 0)

        val item1 = timedPlan(id = "p1", date = "2026-12-15", minute = 660) // 11:00
        val item2 = timedPlan(id = "p2", date = "2026-12-15", minute = 720) // 12:00

        val armedAt10 = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(item2, item1),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = t1000,
            zoneId = zoneIst,
        )
        assertEquals(2, armedAt10.scheduledCount)
        assertEquals(t1100, armedAt10.nextAlarmTriggerMillis)

        // Fire item1 at 11:00:05
        val firedAt11 = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(item1, item2),
            previousArmed = armedAt10.nextArmed,
            previousDelivered = armedAt10.nextDelivered,
            nowMillis = t1100 + 5_000L,
            zoneId = zoneIst,
        )
        assertEquals(listOf("p1"), firedAt11.dueReminders.map { it.item.id })
        assertEquals(t1200, firedAt11.nextAlarmTriggerMillis)
        assertEquals(1, firedAt11.scheduledCount)
        assertTrue(notificationTagForPlan(profileA4.id, "p1") in firedAt11.validNotificationTags)

        // Replay 1 second later must not duplicate notification
        val replayAt11 = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(item1, item2),
            previousArmed = firedAt11.nextArmed,
            previousDelivered = firedAt11.nextDelivered,
            nowMillis = t1100 + 6_000L,
            zoneId = zoneIst,
        )
        assertTrue(replayAt11.dueReminders.isEmpty())

        // Reschedule delivered item1 to 13:00 (future) -> arms item1 again and drops old delivered tag
        val rescheduledItem1 = item1.copy(minute = 780) // 13:00
        val afterReschedule = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(rescheduledItem1, item2),
            previousArmed = replayAt11.nextArmed,
            previousDelivered = replayAt11.nextDelivered,
            nowMillis = t1100 + 10_000L,
            zoneId = zoneIst,
        )
        assertEquals(2, afterReschedule.scheduledCount)
        assertEquals(t1200, afterReschedule.nextAlarmTriggerMillis)
        assertFalse(notificationTagForPlan(profileA4.id, "p1") in afterReschedule.validNotificationTags)

        // Complete item2 -> removes item2 from armed, schedules 13:00 for item1
        val afterComplete = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(rescheduledItem1, item2.copy(completed = true)),
            previousArmed = afterReschedule.nextArmed,
            previousDelivered = afterReschedule.nextDelivered,
            nowMillis = t1100 + 20_000L,
            zoneId = zoneIst,
        )
        assertEquals(1, afterComplete.scheduledCount)
        assertEquals(istMillis(2026, 12, 15, 13, 0), afterComplete.nextAlarmTriggerMillis)

        // Edit item1 to untimed -> cancels remaining alarm
        val afterUntimed = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(rescheduledItem1.copy(minute = null)),
            previousArmed = afterComplete.nextArmed,
            previousDelivered = afterComplete.nextDelivered,
            nowMillis = t1100 + 30_000L,
            zoneId = zoneIst,
        )
        assertEquals(0, afterUntimed.scheduledCount)
        assertNull(afterUntimed.nextAlarmTriggerMillis)
    }

    @Test
    fun enforcesAccountIsolationAndSignOut() {
        val now = istMillis(2026, 12, 15, 9, 0)
        val planB = timedPlan(id = "pb", profileId = profileB4.id, date = "2026-12-15", minute = 660)
        val demoProfile = Profile(DEMO_PROFILE, "Asha Rao", 3, demo = true)
        val demoPlan = timedPlan(id = "pd", profileId = demoProfile.id, date = "2026-12-15", minute = 660)

        // Account A active cannot schedule Account B or demo plans
        val isolated = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(planB, demoPlan),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = now,
            zoneId = zoneIst,
        )
        assertEquals(0, isolated.scheduledCount)
        assertNull(isolated.nextAlarmTriggerMillis)

        // Mismatched profile passed for account A is rejected
        val mismatch = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileB4,
            plans = listOf(planB),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = now,
            zoneId = zoneIst,
        )
        assertEquals(0, mismatch.scheduledCount)
        assertTrue(mismatch.validNotificationTags.isEmpty())

        // Signed out (accountId = null) clears everything
        val signedOut = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = null,
            activeProfile = profileA4,
            plans = listOf(timedPlan(date = "2026-12-15", minute = 660)),
            previousArmed = setOf(timedPlan(date = "2026-12-15", minute = 660).toReminderToken()!!.encode()),
            previousDelivered = emptySet(),
            nowMillis = now,
            zoneId = zoneIst,
        )
        assertTrue(signedOut.nextArmed.isEmpty())
        assertTrue(signedOut.validNotificationTags.isEmpty())
        assertNull(signedOut.nextAlarmTriggerMillis)
    }

    @Test
    fun handlesRebootLagWindowStalenessAndTimezoneChanges() {
        // Year boundary item at 2027-01-01 00:15 IST armed at 2026-12-31 23:00 IST
        val yearEndItem = timedPlan(id = "ny", date = "2027-01-01", minute = 15)
        val tArm = istMillis(2026, 12, 31, 23, 0)
        val armed = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(yearEndItem),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = tArm,
            zoneId = zoneIst,
        )
        assertEquals(1, armed.scheduledCount)
        assertEquals(istMillis(2027, 1, 1, 0, 15), armed.nextAlarmTriggerMillis)

        // Device off across midnight, boots 2 hours late -> still within 24h lag -> delivers once
        val bootLate = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(yearEndItem),
            previousArmed = armed.nextArmed,
            previousDelivered = armed.nextDelivered,
            nowMillis = istMillis(2027, 1, 1, 2, 15),
            zoneId = zoneIst,
        )
        assertEquals(listOf("ny"), bootLate.dueReminders.map { it.item.id })

        // Turning clock backwards 3 hours after delivery must not fire again
        val clockBack = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(yearEndItem),
            previousArmed = bootLate.nextArmed,
            previousDelivered = bootLate.nextDelivered,
            nowMillis = istMillis(2026, 12, 31, 23, 30),
            zoneId = zoneIst,
        )
        assertTrue(clockBack.dueReminders.isEmpty())
        assertEquals(0, clockBack.scheduledCount)

        // Stale armed item > 24h old is dropped without spamming
        val staleDropped = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(yearEndItem),
            previousArmed = armed.nextArmed,
            previousDelivered = armed.nextDelivered,
            nowMillis = istMillis(2027, 1, 2, 1, 0), // 24h45m after 00:15
            zoneId = zoneIst,
        )
        assertTrue(staleDropped.dueReminders.isEmpty())
        assertTrue(staleDropped.nextArmed.isEmpty())

        // Timezone shift: 2026-12-15 10:00 in Tokyo (UTC+9) = 01:00 UTC vs 04:30 UTC in IST (UTC+5:30)
        val zoneTokyo = ZoneId.of("Asia/Tokyo")
        val item10 = timedPlan(id = "tz", date = "2026-12-15", minute = 600)
        val istTrigger = computeReminderTriggerMillis(LocalDate.of(2026, 12, 15), 600, zoneIst)!!
        val tokyoTrigger = computeReminderTriggerMillis(LocalDate.of(2026, 12, 15), 600, zoneTokyo)!!
        assertEquals(3 * 3600_000L + 30 * 60_000L, istTrigger - tokyoTrigger)
        assertEquals("2026-12-15T10:00", Instant.ofEpochMilli(tokyoTrigger).atZone(zoneTokyo).toLocalDateTime().toString())
        val armedIst = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(item10),
            previousArmed = emptySet(),
            previousDelivered = emptySet(),
            nowMillis = istMillis(2026, 12, 15, 0, 30),
            zoneId = zoneIst,
        )
        assertEquals(istTrigger, armedIst.nextAlarmTriggerMillis)
        val shiftedEast = reconcilePlannerReminders(
            enabled = true,
            permissionGranted = true,
            accountId = accountA,
            activeProfile = profileA4,
            plans = listOf(item10),
            previousArmed = armedIst.nextArmed,
            previousDelivered = armedIst.nextDelivered,
            nowMillis = tokyoTrigger + 60_000L,
            zoneId = zoneTokyo,
        )
        assertEquals(listOf("tz"), shiftedEast.dueReminders.map { it.item.id })
    }

    @Test fun failedCredentialReadMustNotRunSignedOutReconciliation() {
        val plans = listOf(timedPlan(), timedPlan("later", minute = 700), timedPlan("earlier", minute = 480))
        val armed = plans.take(2).map { it.toReminderToken()!!.encode() }.toSet()
        val delivered = setOf(plans.last().toReminderToken()!!.encode())
        var tracking = armed to delivered
        withReminderAccount(reminderAccount(accountA, false) { throw java.io.IOException() }) { account ->
            val result = reconcilePlannerReminders(true, true, account, profileA4, plans, armed, delivered,
                istMillis(2026, 12, 15, 9, 1), zoneIst)
            tracking = result.nextArmed to result.nextDelivered
        }
        assertEquals(armed to delivered, tracking)
    }

    @Test fun accountGateNeverReadsLockedKeysAndSeparatesAbsenceFromFailure() {
        assertEquals(ReminderAccount.Locked, reminderAccount(accountA, true) { throw AssertionError() })
        assertEquals(ReminderAccount.SignedOut, reminderAccount(accountA, false) { null })
        assertEquals(ReminderAccount.Mismatch, reminderAccount(accountA, false) { accountB })
        assertEquals(ReminderAccount.MissingMetadata, reminderAccount(null, false) { accountA })
        assertEquals(ReminderAccount.Invalid, reminderAccount(accountA, false) { throw javax.crypto.AEADBadTagException() })
        repeat(3) {
            assertEquals(ReminderAccount.Unavailable, reminderAccount(accountA, false) { throw java.io.IOException() })
        }
        assertEquals(ReminderAccount.Available(accountA), reminderAccount(accountA, false) { accountA })
        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java) {
            reminderAccount(accountA, false) { throw java.util.concurrent.CancellationException() }
        }
    }

    @Test fun boundedRecoveryPreservesTheNextFutureTrigger() {
        val delays = (0..100).mapNotNull(::recoveryDelayMillis)
        assertEquals(MAX_RECOVERY_ATTEMPTS, delays.size)
        assertEquals(98, delays.size)
        assertEquals(listOf(1L, 5L, 5L, 15L), delays.take(4).map { it / 60000 })
        assertEquals(1_436L * 60_000L, delays.sum())
        assertTrue(delays.sum() < MAX_REMINDER_DELIVERY_LAG_MS)
        assertEquals(delays.sorted(), delays)
        assertEquals(15L * 60_000L, delays.maxOrNull())
        assertNull(recoveryDelayMillis(-1))
        assertNull(recoveryDelayMillis(MAX_RECOVERY_ATTEMPTS))
        val armed = setOf("bad", timedPlan().toReminderToken()!!.encode(),
            timedPlan("next", minute = 600).toReminderToken()!!.encode())
        assertEquals(istMillis(2026, 12, 15, 10, 0),
            nextTrackedAlarm(armed, istMillis(2026, 12, 15, 9, 1), zoneIst))
    }

    @Test fun adaptiveRecoveryCoversExtendedLocksClampsToDeadlineAndStopsWithoutWork() {
        val due0900 = timedPlan("due-1", date = "2026-12-15", minute = 540)
        val due1000 = timedPlan("due-2", date = "2026-12-15", minute = 600)
        val future1200 = timedPlan("fut-1", date = "2026-12-15", minute = 720)
        val t0900 = istMillis(2026, 12, 15, 9, 0)
        val armedDue = setOf(due0900.toReminderToken()!!.encode())

        // Verify simulated lock durations across 5m..23h stay bounded at <= 30m and eligible.
        var elapsedMs = 0L
        var attempt = 0
        val checkpointsMinutes = listOf(5L, 15L, 30L, 60L, 180L, 360L, 480L, 720L, 1080L, 1380L)
        val seenCheckpoints = mutableSetOf<Long>()
        while (attempt < MAX_RECOVERY_ATTEMPTS + 5) {
            val now = t0900 + elapsedMs
            val delay = adaptiveRecoveryDelayMillis(attempt, armedDue, now, zoneIst, keepWithoutOverdue = false)
                ?: break
            assertTrue("Delay must be <= 15 min: $delay", delay <= 15L * 60_000L)
            assertTrue("Delay must be >= 1 min: $delay", delay >= 60_000L)
            // Confirm reminder would still be delivered if unlocked at this tick.
            val check = reconcilePlannerReminders(true, true, accountA, profileA4, listOf(due0900),
                armedDue, emptySet(), now, zoneIst)
            assertEquals(listOf("due-1"), check.dueReminders.map { it.item.id })
            for (cp in checkpointsMinutes) {
                if (elapsedMs >= cp * 60_000L) seenCheckpoints += cp
            }
            elapsedMs += delay
            attempt++
        }
        assertEquals(checkpointsMinutes.toSet(), seenCheckpoints)
        assertTrue("Total elapsed must stay strictly within 24h window: $elapsedMs", elapsedMs < MAX_REMINDER_DELIVERY_LAG_MS)

        // Near 24h cutoff: 12 min left clamps 15m base delay to 11m (1m safety margin).
        val t12MinLeft = t0900 + MAX_REMINDER_DELIVERY_LAG_MS - 12L * 60_000L
        assertEquals(
            11L * 60_000L,
            adaptiveRecoveryDelayMillis(10, armedDue, t12MinLeft, zoneIst, keepWithoutOverdue = false),
        )
        // 2 min left clamps to 1m.
        val t2MinLeft = t0900 + MAX_REMINDER_DELIVERY_LAG_MS - 2L * 60_000L
        assertEquals(
            60_000L,
            adaptiveRecoveryDelayMillis(10, armedDue, t2MinLeft, zoneIst, keepWithoutOverdue = false),
        )
        // < 2 min left, at exact cutoff, and past cutoff return null (strictly preserves 1m margin before 24h cutoff).
        assertNull(adaptiveRecoveryDelayMillis(10, armedDue, t0900 + MAX_REMINDER_DELIVERY_LAG_MS - 90_000L, zoneIst, false))
        assertNull(adaptiveRecoveryDelayMillis(10, armedDue, t0900 + MAX_REMINDER_DELIVERY_LAG_MS - 30_000L, zoneIst, false))
        assertNull(adaptiveRecoveryDelayMillis(10, armedDue, t0900 + MAX_REMINDER_DELIVERY_LAG_MS, zoneIst, false))
        assertNull(adaptiveRecoveryDelayMillis(10, armedDue, t0900 + MAX_REMINDER_DELIVERY_LAG_MS + 1L, zoneIst, false))

        // After one item expires, the next eligible deadline still gets retries.
        val mixedOverdue = setOf(due0900.toReminderToken()!!.encode(), due1000.toReminderToken()!!.encode())
        val afterDue1Expires = t0900 + MAX_REMINDER_DELIVERY_LAG_MS + 10L * 60_000L
        assertEquals(
            15L * 60_000L,
            adaptiveRecoveryDelayMillis(10, mixedOverdue, afterDue1Expires, zoneIst, keepWithoutOverdue = false),
        )

        // Future-only armed reminder with keepWithoutOverdue=false schedules zero wasted retries.
        val futureOnly = setOf(future1200.toReminderToken()!!.encode())
        assertNull(adaptiveRecoveryDelayMillis(0, futureOnly, t0900, zoneIst, keepWithoutOverdue = false))
        // Transient unlocked/cleanup failure (keepWithoutOverdue=true) still keeps bounded retry.
        assertEquals(60_000L, adaptiveRecoveryDelayMillis(0, futureOnly, t0900, zoneIst, keepWithoutOverdue = true))
        // Future reminder alongside overdue keeps retrying until overdue expires.
        val futureAndOverdue = futureOnly + armedDue
        assertEquals(
            5L * 60_000L,
            adaptiveRecoveryDelayMillis(2, futureAndOverdue, t0900 + 6L * 60_000L, zoneIst, keepWithoutOverdue = false),
        )
        // Exhaustion still returns null even with keepWithoutOverdue=true.
        assertNull(adaptiveRecoveryDelayMillis(MAX_RECOVERY_ATTEMPTS, armedDue, t0900 + 60_000L, zoneIst, true))

        // Timezone shift moving due0900 into Tokyo past expires cleanly and stops retries once > 24h.
        val zoneTokyo = ZoneId.of("Asia/Tokyo")
        val tokyoTrigger = computeReminderTriggerMillis(LocalDate.of(2026, 12, 15), 540, zoneTokyo)!!
        assertEquals(
            11L * 60_000L,
            adaptiveRecoveryDelayMillis(10, armedDue, tokyoTrigger + MAX_REMINDER_DELIVERY_LAG_MS - 12L * 60_000L, zoneTokyo, false),
        )
        assertNull(adaptiveRecoveryDelayMillis(10, armedDue, tokyoTrigger + MAX_REMINDER_DELIVERY_LAG_MS + 1_000L, zoneTokyo, false))
    }

    @Test fun simultaneousDueRecoveryUsesLatestPlansAndNeverReplaysAfterClockRollback() {
        val plans = (1..5).map { timedPlan("item-$it") }
        val armed = plans.map { it.toReminderToken()!!.encode() }.toSet()
        val current = listOf(plans[0], plans[1].copy(title = "Changed"), plans[2].copy(completed = true),
            plans[3].copy(minute = 720))
        val now = istMillis(2026, 12, 15, 9, 1)
        val recovered = reconcilePlannerReminders(true, true, accountA, profileA4, current, armed, emptySet(), now, zoneIst)
        assertEquals(current.take(2), recovered.dueReminders.map { it.item })
        assertEquals(setOf(current.last().toReminderToken()!!.encode()), recovered.nextArmed)
        for (time in listOf(now, now - 120000, now + 60000)) {
            val next = reconcilePlannerReminders(true, true, accountA, profileA4, current,
                recovered.nextArmed, recovered.nextDelivered, time, zoneIst)
            assertTrue(next.dueReminders.isEmpty())
            assertEquals(recovered.nextDelivered, next.nextDelivered)
        }
        for (delta in listOf(0L, 1L)) {
            val late = reconcilePlannerReminders(true, true, accountA, profileA4, plans, armed,
                emptySet(), now - 60000 + MAX_REMINDER_DELIVERY_LAG_MS + delta, zoneIst)
            assertEquals(if (delta == 0L) 5 else 0, late.dueReminders.size)
        }
    }

    @Test fun recoveryProtectsEarlierDeadlinesAndRenewsOnlyForNewOccurrences() {
        val first = istMillis(2026, 12, 15, 9, 0)
        val second = first + 3600000L
        val tokens = setOf(timedPlan().toReminderToken()!!.encode(),
            timedPlan("second", minute = 600).toReminderToken()!!.encode())
        val now = first + MAX_REMINDER_DELIVERY_LAG_MS - 5 * 60000L
        assertEquals(4 * 60000L, adaptiveRecoveryDelayMillis(10, tokens, now, zoneIst, false))
        val slot = requireNotNull(newestDueSlot(tokens, now, zoneIst))
        val west = ZoneId.of("America/Los_Angeles")
        assertEquals(slot, newestDueSlot(tokens, now, west))
        val earlier = requireNotNull(newestDueSlot(tokens, first, zoneIst))
        assertTrue(earlier < slot)
        assertEquals(10, recoveryAttempt(10, 0, slot, earlier))
        assertEquals(10, recoveryAttempt(10, 0, slot, slot))
        assertEquals(0, recoveryAttempt(MAX_RECOVERY_ATTEMPTS, 0, earlier, slot))
        assertEquals(0, recoveryAttempt(50, 50, first, second))
        assertEquals(50, recoveryAttempt(50, 0, second, second))
        assertTrue(keepPendingRetry(3000, 1000, 3000))
        assertFalse(keepPendingRetry(3000, 1000, 1000))
        assertTrue(keepPendingRetry(3000, 3000, 1000))
        assertTrue(keepPendingRetry(3000, 4000, 1000))
        assertFalse(keepPendingRetry(0, 4000, 1000))
    }
}
