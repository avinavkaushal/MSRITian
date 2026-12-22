package dev.msritian.portal

import android.os.Binder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.msritian.R
import dev.msritian.ui.ActionHapticKind
import dev.msritian.ui.ActionHaptics

internal enum class PillStage(val label: Int) {
    SIGNING_IN(R.string.sync_pill_signing_in),
    FETCHING(R.string.sync_pill_fetching),
    CIE(R.string.sync_pill_cie),
    SAVING(R.string.sync_pill_saving),
    UPDATED(R.string.sync_pill_updated),
}

internal fun pillStage(stage: SyncStage, fetchKind: String, needsInput: Boolean): PillStage? {
    if (needsInput) return null
    return when (stage) {
        SyncStage.SIGNING_IN, SyncStage.VERIFYING_ACCOUNT -> PillStage.SIGNING_IN
        SyncStage.READING -> if (fetchKind == "CIE") PillStage.CIE else PillStage.FETCHING
        SyncStage.SAVING -> PillStage.SAVING
        SyncStage.BROWSER, SyncStage.FAILED, SyncStage.CANCELLED -> null
    }
}

// A per-launch, same-process handle. No portal data crosses the window boundary.
// After process death the handle cannot resolve locally, so the full UI stays visible.
internal class RefreshHandle : Binder() {
    var stage by mutableStateOf<PillStage?>(null)
    val completion = RefreshCompletion()
    var dashboardBack: (() -> Unit)? = null
    var cancel: (() -> Unit)? = null
    companion object { const val KEY = "refresh_handle" }
}

internal class PortalRefreshActivity : PortalSyncActivity()

internal class RefreshCompletion {
    private var delivered = false

    fun success(feedback: ActionHaptics, onUpdated: () -> Unit) {
        if (delivered) return
        delivered = true
        onUpdated()
        feedback.trigger(ActionHapticKind.SYNC_SUCCESS)
    }
}
