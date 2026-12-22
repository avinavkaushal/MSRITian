package dev.msritian.portal

import dev.msritian.BuildConfig
import dev.msritian.portal.PortalBridgePolicy.FailureReason

// Portal fields are untrusted. Never include raw messages, URLs, course codes or account data.
internal fun syncErrorDetails(
    reason: FailureReason,
    stage: SyncStage,
    current: Int,
    total: Int,
    sourceCode: String?,
    sourceStage: String?,
    androidVersion: String,
): String = buildString {
    val code = when (sourceCode) {
        "ATT_COLUMNS", "ATT_INDEX", "ATT_STATUS", "ATT_DATE", "ATT_TIME", "ATT_TIME_ORDER",
        "ATT_DUPLICATE", "ATT_HEADER", "ATT_NO_TABLE", "ATT_EMPTY", "ATT_LIMIT",
        "ATT_CONTENT_TYPE", "ATT_SIZE" -> sourceCode
        "HTTP_ERROR", "INCOMPLETE_DATA" -> sourceCode
        else -> reason.name
    }
    val location = when (sourceStage) {
        "Dashboard", "Attendance", "CIE", "Timetable", "Events" -> sourceStage
        else -> stage.name
    }
    appendLine("Error: $code")
    appendLine("Stage: $location")
    val progress = if (total in 1..PortalBridgePolicy.MAX_BATCH_COURSES && current in 0..total) {
        "$current/$total"
    } else "unavailable"
    appendLine("Course progress: $progress")
    append("MSRITian ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android $androidVersion")
}
