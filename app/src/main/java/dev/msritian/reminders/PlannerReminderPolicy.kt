package dev.msritian.reminders

import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.isPortal
import java.time.LocalDate
import java.time.ZoneId

internal const val MAX_REMINDER_DELIVERY_LAG_MS: Long = 24L * 60L * 60L * 1_000L
private val PLAN_DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")
private val SCOPED_PORTAL_PROFILE_REGEX = Regex("^portal-([a-f0-9]{32})-([1-9]|1[0-2])$")

internal data class ReminderToken(
    val profileId: String,
    val itemId: String,
    val date: String,
    val minute: Int,
) {
    fun encode(): String = listOf(
        encodeSegment(profileId),
        encodeSegment(itemId),
        date,
        minute.toString(),
    ).joinToString("|")

    companion object {
        fun decode(raw: String): ReminderToken? {
            val parts = raw.split('|')
            if (parts.size != 4) return null
            val profileId = decodeSegment(parts[0]) ?: return null
            val itemId = decodeSegment(parts[1]) ?: return null
            val date = parts[2]
            val minute = parts[3].toIntOrNull() ?: return null
            if (profileId.isBlank() || itemId.isBlank()) return null
            if (parsePlanDateOrNull(date) == null || minute !in 0..1439) return null
            return ReminderToken(profileId = profileId, itemId = itemId, date = date, minute = minute)
        }
    }
}

private fun encodeSegment(value: String): String =
    value.replace("%", "%25").replace("|", "%7C")

private fun decodeSegment(value: String): String? {
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        if (ch == '%') {
            if (i + 2 >= value.length) return null
            when (value.substring(i, i + 3)) {
                "%25" -> out.append('%')
                "%7C", "%7c" -> out.append('|')
                else -> return null
            }
            i += 3
        } else {
            out.append(ch)
            i++
        }
    }
    return out.toString()
}

internal fun parsePlanDateOrNull(raw: String): LocalDate? {
    if (!PLAN_DATE_REGEX.matches(raw)) return null
    return runCatching { LocalDate.parse(raw) }.getOrNull()
}

internal fun Profile.belongsToPortalAccount(accountId: String?): Boolean {
    if (demo || !isPortal || accountId == null) return false
    return SCOPED_PORTAL_PROFILE_REGEX.matchEntire(id)?.groupValues?.get(1) == accountId
}

internal fun PlanItem.toReminderToken(): ReminderToken? {
    if (completed || source == dev.msritian.data.EntrySource.PORTAL) return null
    val m = minute ?: return null
    if (m !in 0..1439) return null
    if (parsePlanDateOrNull(date) == null) return null
    return ReminderToken(profileId = profileId, itemId = id, date = date, minute = m)
}

internal fun computeReminderTriggerMillis(date: LocalDate, minute: Int, zoneId: ZoneId): Long? {
    if (minute !in 0..1439) return null
    return date.atTime(minute / 60, minute % 60).atZone(zoneId).toInstant().toEpochMilli()
}

internal fun notificationTagForPlan(profileId: String, itemId: String): String =
    "planner:${encodeSegment(profileId)}:${encodeSegment(itemId)}"

internal fun formatPrivateNotificationDetails(
    kind: PlanKind,
    courseCode: String?,
    minute: Int,
): String = listOfNotNull(
    kind.label,
    courseCode?.trim()?.takeIf { it.isNotEmpty() },
    formatTimeMinute(minute),
).joinToString(" · ")

internal data class DuePlannerReminder(
    val item: PlanItem,
    val token: ReminderToken,
    val triggerAtMillis: Long,
    val notificationTag: String,
)

internal data class ReminderReconcileResult(
    val nextArmed: Set<String>,
    val nextDelivered: Set<String>,
    val dueReminders: List<DuePlannerReminder>,
    val nextAlarmTriggerMillis: Long?,
    val scheduledCount: Int,
    val validNotificationTags: Set<String>,
)

private data class CandidatePlanReminder(
    val item: PlanItem,
    val token: ReminderToken,
    val encodedToken: String,
    val triggerAtMillis: Long,
)

/**
 * Pure state machine reconciling timed Planner entries against armed/delivered tracking tokens.
 *
 * - Untimed entries (`minute == null`) and completed entries remain strictly in-app.
 * - Entries whose scheduled time is already `<= nowMillis` when first evaluated are never
 *   retroactively armed or notified.
 * - Previously armed entries whose scheduled time elapsed within [MAX_REMINDER_DELIVERY_LAG_MS]
 *   (e.g., due to Doze batching, reboot, or time/timezone advance) fire once.
 */
internal fun reconcilePlannerReminders(
    enabled: Boolean,
    permissionGranted: Boolean,
    accountId: String?,
    activeProfile: Profile?,
    plans: List<PlanItem>,
    previousArmed: Set<String>,
    previousDelivered: Set<String>,
    nowMillis: Long,
    zoneId: ZoneId,
): ReminderReconcileResult {
    val validProfile = activeProfile?.takeIf { it.belongsToPortalAccount(accountId) }
    if (accountId == null || validProfile == null) {
        return ReminderReconcileResult(
            nextArmed = emptySet(),
            nextDelivered = emptySet(),
            dueReminders = emptyList(),
            nextAlarmTriggerMillis = null,
            scheduledCount = 0,
            validNotificationTags = emptySet(),
        )
    }

    val candidates = plans.mapNotNull { item ->
        if (item.profileId != validProfile.id) return@mapNotNull null
        val token = item.toReminderToken() ?: return@mapNotNull null
        val localDate = parsePlanDateOrNull(token.date) ?: return@mapNotNull null
        val triggerAtMillis = computeReminderTriggerMillis(localDate, token.minute, zoneId)
            ?: return@mapNotNull null
        CandidatePlanReminder(
            item = item,
            token = token,
            encodedToken = token.encode(),
            triggerAtMillis = triggerAtMillis,
        )
    }.sortedWith(
        compareBy<CandidatePlanReminder> { it.triggerAtMillis }
            .thenBy { it.item.date }
            .thenBy { it.item.minute }
            .thenBy { it.item.id },
    )

    val candidateTokens = candidates.mapTo(HashSet(candidates.size)) { it.encodedToken }
    val retainedDelivered = previousDelivered.filterTo(LinkedHashSet()) { it in candidateTokens }

    if (!enabled) {
        return ReminderReconcileResult(
            nextArmed = emptySet(),
            nextDelivered = emptySet(),
            dueReminders = emptyList(),
            nextAlarmTriggerMillis = null,
            scheduledCount = 0,
            validNotificationTags = emptySet(),
        )
    }

    if (!permissionGranted) {
        return ReminderReconcileResult(
            nextArmed = emptySet(),
            nextDelivered = retainedDelivered,
            dueReminders = emptyList(),
            nextAlarmTriggerMillis = null,
            scheduledCount = 0,
            validNotificationTags = emptySet(),
        )
    }

    val nextArmed = LinkedHashSet<String>()
    val nextDelivered = LinkedHashSet(retainedDelivered)
    val dueReminders = mutableListOf<DuePlannerReminder>()
    var nextAlarmTriggerMillis: Long? = null

    for (candidate in candidates) {
        val encoded = candidate.encodedToken
        val triggerAt = candidate.triggerAtMillis
        if (triggerAt > nowMillis) {
            if (encoded !in nextDelivered) {
                nextArmed += encoded
                if (nextAlarmTriggerMillis == null || triggerAt < nextAlarmTriggerMillis) {
                    nextAlarmTriggerMillis = triggerAt
                }
            }
        } else {
            val wasArmed = encoded in previousArmed
            val notDelivered = encoded !in nextDelivered
            val withinLag = (nowMillis - triggerAt) in 0L..MAX_REMINDER_DELIVERY_LAG_MS
            if (wasArmed && notDelivered && withinLag) {
                nextDelivered += encoded
                dueReminders += DuePlannerReminder(
                    item = candidate.item,
                    token = candidate.token,
                    triggerAtMillis = triggerAt,
                    notificationTag = notificationTagForPlan(candidate.item.profileId, candidate.item.id),
                )
            }
        }
    }

    val validNotificationTags = candidates
        .filter { it.encodedToken in nextDelivered }
        .mapTo(LinkedHashSet()) { notificationTagForPlan(it.item.profileId, it.item.id) }

    return ReminderReconcileResult(
        nextArmed = nextArmed,
        nextDelivered = nextDelivered,
        dueReminders = dueReminders,
        nextAlarmTriggerMillis = nextAlarmTriggerMillis,
        scheduledCount = nextArmed.size,
        validNotificationTags = validNotificationTags,
    )
}

internal sealed interface ReminderAccount {
    data class Available(val id: String) : ReminderAccount
    data object Locked : ReminderAccount
    data object Unavailable : ReminderAccount
    data object MissingMetadata : ReminderAccount
    data object SignedOut : ReminderAccount
    data object Mismatch : ReminderAccount
    data object Invalid : ReminderAccount
}

internal fun reminderAccount(expected: String?, locked: Boolean, read: () -> String?): ReminderAccount {
    if (locked) return ReminderAccount.Locked
    val actual = try {
        read()
    } catch (e: java.util.concurrent.CancellationException) {
        throw e
    } catch (e: Exception) {
        return if (e is javax.crypto.AEADBadTagException ||
            e is android.security.keystore.KeyPermanentlyInvalidatedException
        ) ReminderAccount.Invalid else ReminderAccount.Unavailable
    }
    return when {
        actual == null -> ReminderAccount.SignedOut
        expected.isNullOrBlank() -> ReminderAccount.MissingMetadata
        expected != actual -> ReminderAccount.Mismatch
        else -> ReminderAccount.Available(actual)
    }
}

// Only an authoritative result may reach the destructive policy.
internal inline fun withReminderAccount(state: ReminderAccount, apply: (String?) -> Unit) {
    when (state) {
        is ReminderAccount.Available -> apply(state.id)
        ReminderAccount.SignedOut, ReminderAccount.Mismatch -> apply(null)
        else -> Unit
    }
}

internal const val MAX_RECOVERY_ATTEMPTS: Int = 98
private const val RECOVERY_CAP_MINUTES: Long = 15L
private const val RECOVERY_EXPIRY_MARGIN_MS: Long = 60_000L

// 1, 5, 5, then 95 x 15 min = 98 attempts (1,436 nominal minutes).
internal fun recoveryDelayMillis(attempt: Int): Long? = when {
    attempt < 0 || attempt >= MAX_RECOVERY_ATTEMPTS -> null
    attempt == 0 -> 1L * 60_000L
    attempt <= 2 -> 5L * 60_000L
    else -> RECOVERY_CAP_MINUTES * 60_000L
}

/**
 * Computes the next bounded non-waking recovery delay for [armed] tokens at [nowMillis].
 *
 * - Never exceeds [MAX_RECOVERY_ATTEMPTS] or the base backoff cadence.
 * - When an overdue armed token remains within [MAX_REMINDER_DELIVERY_LAG_MS], clamps the delay
 *   inside the remaining window of the earliest deadline that still allows a retry (1-minute margin before expiry).
 * - Returns `null` when no eligible overdue token remains and [keepWithoutOverdue] is `false`.
 */
internal fun adaptiveRecoveryDelayMillis(
    attempt: Int,
    armed: Set<String>,
    nowMillis: Long,
    zoneId: ZoneId,
    keepWithoutOverdue: Boolean,
): Long? {
    val base = recoveryDelayMillis(attempt) ?: return null
    val remaining = armed.mapNotNull { raw ->
        val token = ReminderToken.decode(raw) ?: return@mapNotNull null
        val triggerAt = computeReminderTriggerMillis(LocalDate.parse(token.date), token.minute, zoneId)
            ?: return@mapNotNull null
        val lag = nowMillis - triggerAt
        if (lag in 0L..MAX_REMINDER_DELIVERY_LAG_MS) MAX_REMINDER_DELIVERY_LAG_MS - lag else null
    }
    if (remaining.isNotEmpty()) {
        val earliest = remaining.filter { it >= 2L * RECOVERY_EXPIRY_MARGIN_MS }.minOrNull() ?: return null
        val clamped = earliest - RECOVERY_EXPIRY_MARGIN_MS
        return minOf(base, clamped)
    }
    return if (keepWithoutOverdue) base else null
}

internal fun nextTrackedAlarm(tokens: Set<String>, now: Long, zone: ZoneId): Long? =
    tokens.mapNotNull { raw ->
        val token = ReminderToken.decode(raw) ?: return@mapNotNull null
        computeReminderTriggerMillis(LocalDate.parse(token.date), token.minute, zone)?.takeIf { it > now }
    }.minOrNull()

// Only a newly due occurrence can renew the bounded budget. Duplicate callbacks cannot.
internal fun newestDueSlot(armed: Set<String>, now: Long, zone: ZoneId): Long? =
    armed.mapNotNull { raw ->
        val token = ReminderToken.decode(raw) ?: return@mapNotNull null
        val date = LocalDate.parse(token.date)
        val trigger = computeReminderTriggerMillis(date, token.minute, zone) ?: return@mapNotNull null
        // Eligibility follows the current zone. The local date/minute ordering does not.
        if (now - trigger in 0L..MAX_REMINDER_DELIVERY_LAG_MS) date.toEpochDay() * 1440 + token.minute else null
    }.maxOrNull()

internal fun recoveryAttempt(saved: Int, received: Int, previousDue: Long?, newestDue: Long?): Int =
    if (newestDue != null && (previousDue == null || newestDue > previousDue)) 0
    else maxOf(saved, received)

internal fun keepPendingRetry(existingAt: Long, now: Long, delay: Long): Boolean =
    existingAt > 0L && existingAt - now <= delay
