package dev.msritian.portal

import android.content.Context
import androidx.core.content.edit
import dev.msritian.portal.PortalBridgePolicy.FailureReason

internal const val AUTO_INTERVAL = 12 * 3_600_000L

internal enum class SyncOutcome(val label: String) {
    SAVED("Saved"), INTERRUPTED("Interrupted"), FAILED("Sync failed"),
    NETWORK("Connection or server issue"), LIMITED("Rate limited"), DENIED("Access restricted");

    fun delaySeconds(streak: Int, retryAfter: Int = 0): Int = maxOf(retryAfter, when (this) {
        SAVED -> 900
        INTERRUPTED, FAILED -> 300
        NETWORK -> when (streak) { 1 -> 1800; 2 -> 3600; else -> 7200 }
        LIMITED, DENIED -> if (streak > 1) 7200 else 3600
    })

    companion object {
        fun failure(reason: FailureReason, http: Int) = when (reason) {
            FailureReason.ACCESS_DENIED -> DENIED
            FailureReason.RATE_LIMITED -> LIMITED
            FailureReason.REDIRECT_OR_NETWORK, FailureReason.TIMEOUT, FailureReason.LOAD_ERROR,
            FailureReason.OFFLINE -> NETWORK
            else -> if (http in 500..599) NETWORK else FAILED
        }
    }
}

internal data class SyncLimit(
    val at: Long = 0,
    val outcome: SyncOutcome = SyncOutcome.FAILED,
    val seconds: Int = 300,
    val streak: Int = 0,
    val review: Boolean = false,
) {
    fun remaining(now: Long): Int {
        if (at <= 0 || now < at) return 0
        return ((seconds * 1000L - (now - at) + 999).coerceAtLeast(0) / 1000).toInt()
    }

    fun next(now: Long, result: SyncOutcome, retryAfter: Int = 0): SyncLimit {
        val restricted = result == SyncOutcome.DENIED || result == SyncOutcome.LIMITED
        val count = when {
            result == SyncOutcome.SAVED -> 0
            result == SyncOutcome.INTERRUPTED -> if (now - at in 0..86_400_000L) streak else 0
            now - at in 0..86_400_000L -> (streak + 1).coerceAtMost(3)
            else -> 1
        }
        return SyncLimit(now, result, maxOf(remaining(now), result.delaySeconds(count, retryAfter)), count,
            restricted || (review && result != SyncOutcome.SAVED))
    }
}

// Separate from successful import timestamps. Existing five-minute failure entries remain readable.
internal object FailedSync {
    private fun store(context: Context) = context.getSharedPreferences("failed_sync", Context.MODE_PRIVATE)

    fun read(context: Context, account: String): SyncLimit = with(store(context)) {
        SyncLimit(getLong(account, 0), SyncOutcome.entries.firstOrNull { it.name == getString("kind:$account", null) } ?: SyncOutcome.FAILED,
            getInt("delay:$account", 300), getInt("count:$account", 0), getBoolean("review:$account", false))
    }

    @Synchronized fun record(context: Context, accountId: String, result: SyncOutcome = SyncOutcome.FAILED,
                             retryAfter: Int = 0): SyncLimit {
        val limit = read(context, accountId).next(PortalSyncEnvironment.clock().millis(), result, retryAfter)
        store(context).edit {
            putLong(accountId, limit.at)
            putString("kind:$accountId", result.name)
            putInt("delay:$accountId", limit.seconds)
            putInt("count:$accountId", limit.streak)
            putBoolean("review:$accountId", limit.review)
        }
        return limit
    }

    fun waitSeconds(context: Context, accountId: String, now: Long): Int {
        val limit = read(context, accountId)
        return if (limit.outcome == SyncOutcome.SAVED) 0 else limit.remaining(now)
    }
}

internal fun cooldownText(context: Context, account: String, wait: Int): String {
    val limit = FailedSync.read(context, account)
    val reason = if (limit.remaining(PortalSyncEnvironment.clock().millis()) > 0) limit.outcome.label else "Recently synced"
    return "$reason · " + context.getString(dev.msritian.R.string.sync_cooldown, wait / 60, wait % 60)
}
