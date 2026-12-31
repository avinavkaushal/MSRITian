package dev.msritian.portal

import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs
import dev.msritian.diagnostics.RequestTrace
import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.SecondaryButton
import dev.msritian.ui.TertiaryButton
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Icon
import dev.msritian.ui.MsritianTheme
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.msritian.R
import dev.msritian.openPortal
import dev.msritian.data.SemesterConflictException
import dev.msritian.data.UnresolvedSemesterException
import dev.msritian.portal.PortalBridgePolicy.CheckResult
import dev.msritian.portal.PortalBridgePolicy.FailureReason
import dev.msritian.portal.PortalBridgePolicy.RosterEntry
import dev.msritian.portal.PortalBridgePolicy.SessionTarget
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.DashboardTheme
import kotlinx.coroutines.CancellationException
import dev.msritian.data.PortalSectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.time.LocalDate

/**
 * Nonexported private GeckoView portal sync Activity.
 * Opens directly to the official portal (or an isolated debug-test loopback target),
 * waits for manual verification, imports the roster and commits
 * one atomic transaction to the shared AcademicRepository before returning to Dashboard.
 */
open class PortalSyncActivity : ComponentActivity() {
    private class CapturedAccountSnapshot(
        val login: PortalAccount,
    ) {
        val id get() = login.id
        val usn get() = login.usn
        val dob get() = login.dob
    }

    private sealed interface SaveOutcome {
        data class Success(val profileId: String, val semester: Int, val partial: Int, val historySaved: Boolean) : SaveOutcome
        data object AccountChanged : SaveOutcome
        data object AccountUnavailable : SaveOutcome
        data object SemesterUnresolved : SaveOutcome
        data object SemesterConflict : SaveOutcome
        data object ValidationFailure : SaveOutcome
    }

    private data class UiState(
        val syncStage: SyncStage = SyncStage.BROWSER,
        val starting: Boolean = false,
        val pageLoading: Boolean = false,
        val pageProgress: Int = 0,
        val autofillApplied: Boolean = false,
        val secondaryAvailable: Boolean = false,
        val statusText: String = "",
        val statusIsError: Boolean = false,
        val statusIsWarning: Boolean = false,
        val roster: List<RosterEntry> = emptyList(),
        val portReady: Boolean = false,
        val reading: Boolean = false,
        val progressCurrent: Int = 0,
        val progressTotal: Int = 0,
        val currentCourseIndex: Int = 0,
        val currentCourseCode: String = "",
        val currentCourseName: String = "",
        val currentFetchKind: String = "",
        val progressText: String = "",
        val failedClosed: Boolean = false,
        val failureReason: FailureReason? = null,
        val errorDetails: String = "",
        val recoveryText: String = "",
        val saving: Boolean = false,
        val unresolvedPreview: PortalPreview? = null,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val totalTimeoutRunnable = Runnable { onReadTimedOut() }
    private val stepStallTimeoutRunnable = Runnable { onReadTimedOut() }

    private var refresh: RefreshHandle? = null
    private var floating by mutableStateOf(false)
    private val backgroundSync = SyncNotice { cancelActiveRead() }
    private var state by mutableStateOf(UiState())
    private var uiState: UiState
        get() = state
        set(value) {
            // Protect the window synchronously before any transition away from the error.
            if (state.failedClosed && value !== state) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            state = value
            if (!isFinishing && !isDestroyed) {
                backgroundSync.update(application, value.syncStage, value.progressCurrent, value.progressTotal,
                    value.currentFetchKind)
            }
            if (!floating) return
            // Startup precedes the decision to attempt automatic sign-in.
            if (value.syncStage == SyncStage.BROWSER && value.starting && refresh?.stage == null) return
            val stage = pillStage(value.syncStage, value.currentFetchKind, value.unresolvedPreview != null)
            if (stage == null) revealRefresh() else refresh?.stage = stage
        }

    private fun setFloatingWindow(hidden: Boolean) {
        floating = hidden
        // Pass taps through, but keep a focused window for system Back. Making the
        // top activity non-focusable caused no-focused-window ANRs on Android 14.
        val inputFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        // A zero-alpha window is invisible to InputDispatcher even when focusable.
        window.decorView.alpha = if (hidden) 0f else 1f
        window.attributes = window.attributes.apply {
            this.flags = if (hidden) this.flags or inputFlags else this.flags and inputFlags.inv()
        }
        window.decorView.importantForAccessibility = if (hidden)
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }

    // Once interaction is required, keep this same session visible through recovery.
    private fun revealRefresh() {
        if (!floating) return
        refresh?.stage = null
        setFloatingWindow(false)
    }
    private val signInTimeout = Runnable { onSignInTimedOut() }
    private var signInTimeoutDeadlineMs = 0L
    private var darkTheme: Boolean = false

    private lateinit var geckoView: GeckoView
    private lateinit var reviewContainer: ComposeView

    private var sessionTarget: SessionTarget = PortalBridgePolicy.LivePortalTarget
    private var sessionTargetActive: Boolean = false
    private var cacheLookup: kotlinx.coroutines.Deferred<SectionCache>? = null
    private var capturedAccount: CapturedAccountSnapshot? = null
    private var trustedStudentName: String? = null
    private var identityConfirmed = false

    private var runtime: GeckoRuntime? = null
    private var session: GeckoSession? = null
    private var promptHandler: GeckoPromptHandler? = null
    private var registeredExtension: WebExtension? = null
    private var activePort: WebExtension.Port? = null

    private var sessionGeneration = 0L
    private var extensionAttached = false
    private var consumedInitialLoad = false
    private var initialLocationReached = false
    private var lastLocationUrl: String? = null
    private var lastPageStartUrl: String? = null
    private var canGoBackInSession = false

    // Never persisted, saved to instance state, or retried after a submission.
    private var verification by mutableStateOf<SecondaryVerification?>(null)
    private var autofillSentForCurrentPort = false
    private var autoReadStartedForCurrentPort = false
    private var ocrAttemptedForSession = false
    private var ocrRejectedOrAbstained = false
    private var ocrInProgress = false
    private var secondarySignInStartedForSession = false
    private var ocrJob: Job? = null
    private var verifyingAccount = false
    private var pendingVerifyId = 0L

    private var readingInProgress = false
    private var pendingReadId = 0L
    private var nextReadId = 1L
    private var pendingReadRoster: List<RosterEntry> = emptyList()
    private var lastProgressCurrent = 0
    private var browserFailedClosed = false
    private var deferredFailure: FailureReason? = null
    private var tearingDown = false
    private var pendingStartRunnable: Runnable? = null

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (floating) {
                refresh?.dashboardBack?.invoke()
                return
            }
            handlePortalBack()
        }
    }

    private fun handlePortalBack() {
        when {
            uiState.saving -> Unit
            uiState.syncStage == SyncStage.SIGNING_IN || verifyingAccount || readingInProgress -> cancelActiveRead()
            uiState.syncStage == SyncStage.CANCELLED -> closeToDashboard()
            !uiState.failedClosed && canGoBackInSession -> session?.goBack()
            else -> closeToDashboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dev.msritian.history.AcademicChangeManager.attachContext(application)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        darkTheme = intent.getBooleanExtra(EXTRA_DARK, systemDark)

        val barStyle = if (darkTheme) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        onBackPressedDispatcher.addCallback(this, backCallback)

        if (this is PortalRefreshActivity) {
            refresh = intent.extras?.getBinder(RefreshHandle.KEY) as? RefreshHandle
            refresh?.let {
                it.cancel = {
                    if (floating && !uiState.saving) closeToDashboard()
                }
                setFloatingWindow(true)
            }
        }
        buildLayout()
        startBrowserSession()
    }

    override fun finish() {
        backgroundSync.close(application)
        teardownBrowserSession()
        super.finish()
    }

    private fun closeToDashboard() {
        if (uiState.saving) return
        setResult(RESULT_CANCELED)
        finish()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runtime?.configurationChanged(newConfig)
    }

    private fun buildLayout() {
        val accent = PortalSyncEnvironment.cachedAccent(this) ?: dev.msritian.ui.AccentColor.DEFAULT
        val topControls = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val dark = if (intent.hasExtra(EXTRA_DARK)) darkTheme else isSystemInDarkTheme()
                DashboardTheme(dark, accent) {
                    val feedback = dev.msritian.ui.rememberActionHaptics()
                    val stage = uiState.syncStage
                    androidx.compose.runtime.LaunchedEffect(stage) {
                        if (stage == SyncStage.FAILED || stage == SyncStage.CANCELLED)
                            feedback.trigger(dev.msritian.ui.ActionHapticKind.SYNC_ERROR)
                    }
                    BrowserHeaderAndControls(uiState)
                }
            }
        }

        geckoView = GeckoView(this).apply {
            // A SurfaceView can render outside the transparent decor. Composite the
            // refresh browser with its parent from the first frame through verification.
            if (floating) setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
            id = R.id.portal_gecko_view
            setAutofillEnabled(false)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        reviewContainer = ComposeView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val dark = if (intent.hasExtra(EXTRA_DARK)) darkTheme else isSystemInDarkTheme()
                DashboardTheme(dark, accent) {
                    when {
                        floating -> Unit
                        uiState.syncStage == SyncStage.SIGNING_IN ||
                            uiState.syncStage == SyncStage.VERIFYING_ACCOUNT ||
                            uiState.syncStage == SyncStage.READING ||
                            uiState.syncStage == SyncStage.SAVING -> {
                            PortalStageScreen(
                                stage = uiState.syncStage,
                                courseCount = uiState.roster.size,
                                currentCourseIndex = uiState.currentCourseIndex,
                                currentCourseCode = uiState.currentCourseCode,
                                currentCourseName = uiState.currentCourseName,
                                currentFetchKind = uiState.currentFetchKind,
                                progressCurrent = uiState.progressCurrent,
                                progressTotal = uiState.progressTotal,
                                onCancel = ::cancelActiveRead,
                            )
                        }
                        uiState.syncStage == SyncStage.CANCELLED -> {
                            PortalCancelledScreen(
                                onRestart = ::startBrowserSession,
                                onClose = ::closeToDashboard,
                            )
                        }
                        uiState.unresolvedPreview != null -> {
                            uiState.unresolvedPreview?.let { preview ->
                                ConfirmSemesterScreen(preview)
                            }
                        }
                        uiState.failedClosed -> {
                            PortalFailureScreen(
                                state = uiState,
                                onRestart = ::startBrowserSession,
                                onClose = ::closeToDashboard,
                            )
                        }
                    }
                }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            addView(
                topControls,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            // Cover the live view without detaching or pausing Gecko during sign-in.
            addView(android.widget.FrameLayout(this@PortalSyncActivity).apply {
                addView(geckoView, -1, -1)
                addView(reviewContainer, -1, -1)
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.ime(),
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        if (this is PortalRefreshActivity) root.setBackgroundColor(
            dev.msritian.ui.msritianMaterialColorScheme(darkTheme, accent).background.toArgb()
        )
        setContentView(root)
    }

    @Composable
    private fun BrowserHeaderAndControls(state: UiState) {
        val c = MaterialTheme.colorScheme
        val inStageOverlay = state.syncStage == SyncStage.SIGNING_IN ||
            state.syncStage == SyncStage.VERIFYING_ACCOUNT ||
            state.syncStage == SyncStage.READING ||
            state.syncStage == SyncStage.SAVING ||
            state.syncStage == SyncStage.CANCELLED
        Surface(color = c.background) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.portal_sync_title),
                            style = MsritianTheme.typography.title2,
                            color = MsritianTheme.colors.textPrimary,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (!inStageOverlay &&
                            !state.failedClosed &&
                            !state.starting &&
                            !state.pageLoading &&
                            !state.reading &&
                            state.statusText.isNotEmpty() &&
                            !state.statusIsError &&
                            !state.statusIsWarning
                        ) {
                            Text(
                                text = state.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TertiaryButton(
                        onClick = ::closeToDashboard,
                        enabled = !state.saving,
                    ) {
                        Text(stringResource(R.string.portal_sync_close))
                    }
                }

                if (!inStageOverlay && !state.failedClosed &&
                    state.statusIsWarning && state.statusText.isNotEmpty()
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = c.surfaceVariant,
                        contentColor = c.onSurfaceVariant,
                    ) {
                        Text(
                            text = state.statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }

                if ((state.autofillApplied || state.secondaryAvailable) && !inStageOverlay && !state.failedClosed) {
                    VerificationAction()
                }
                val showLoadingStatus = !state.reading && (state.starting || state.pageLoading)
                if (!inStageOverlay && !state.failedClosed && showLoadingStatus) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(c.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = state.statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!state.starting && state.pageLoading && state.pageProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { (state.pageProgress / 100f).coerceIn(0f, 1f) },
                                drawStopIndicator = {},
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
                HorizontalDivider(color = c.outlineVariant)
            }
        }
    }

    @Composable
    private fun VerificationAction() {
        var editing by remember { mutableStateOf(false) }
        TertiaryButton(onClick = {
            if (verification == null) editing = true else verification = null
        }) {
            Text(if (verification == null) "Set up secondary verification" else "Cancel automatic verification")
        }
        if (!editing) return
        val choices = listOf("Father’s mobile", "Mother’s mobile", "ABC ID")
        var selected by remember { mutableStateOf(0) }
        var digits by remember { mutableStateOf("") }
        dev.msritian.ui.AppAlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Secondary verification") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Submit once for this sync. The four digits aren’t saved.")
                    choices.forEachIndexed { index, label ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (selected != index) digits = ""
                            selected = index
                        }, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected == index, onClick = null,
                                modifier = Modifier.padding(12.dp))
                            Text(label)
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        colors = dev.msritian.ui.MsritianInputDefaults.colors(),
                        value = digits,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) digits = it },
                        label = { Text("Last four digits") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                        ),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                }
            },
            confirmButton = {
                TertiaryButton(enabled = digits.length == 4, onClick = {
                    verification = SecondaryVerification(listOf("father", "mother", "abc")[selected], digits)
                    // The page may have announced readiness before the student opted in.
                    if (uiState.secondaryAvailable) {
                        activePort?.postMessage(JSONObject().put("type", "secondaryProbe"))
                    }
                    editing = false
                }) { Text(if (uiState.secondaryAvailable) "Submit in 5 seconds" else "Submit after login") }
            },
            dismissButton = { TertiaryButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }

    @Composable
    private fun ConfirmSemesterScreen(preview: PortalPreview) {
        var selected by remember(preview) { mutableStateOf<Int?>(null) }
        val colors = MaterialTheme.colorScheme
        Column(
            modifier = Modifier.fillMaxSize().background(colors.background)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Confirm your semester", style = MaterialTheme.typography.headlineSmall,
                color = colors.onBackground, modifier = Modifier.semantics { heading() })
            Text("Your courses loaded, but the semester could not be confirmed. Check the semester on your portal timetable before saving.",
                color = colors.onBackground)
            Text(preview.courses.joinToString(" · ") { it.course.code },
                style = MaterialTheme.typography.bodyMedium, color = colors.onBackground)
            for (row in (1..12).chunked(3)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { number ->
                        androidx.compose.material3.FilterChip(
                            selected = selected == number,
                            onClick = { selected = number },
                            label = { Text("Sem $number") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        )
                    }
                }
            }
            PrimaryButton(
                enabled = selected != null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val term = selected
                    if (term != null && uiState.unresolvedPreview === preview) {
                        autoSaveCompleteBatch(preview.copy(suggestedSemester = term))
                    }
                },
            ) {
                Text(selected?.let { "Save to semester $it" } ?: "Select a semester")
            }
            SecondaryButton(onClick = ::closeToDashboard, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel without saving")
            }
        }
    }

    @Composable
    private fun PortalFailureScreen(
        state: UiState,
        onRestart: () -> Unit,
        onClose: () -> Unit,
    ) {
        val c = MaterialTheme.colorScheme
        // The semester picker also uses FAILED. Only this composable can allow capture,
        // after a frame containing the sanitized error has replaced the private portal.
        androidx.compose.runtime.DisposableEffect(state) {
            val observer = reviewContainer.viewTreeObserver
            val committed = Runnable {
                if (!isFinishing && !isDestroyed && uiState === state &&
                    state.unresolvedPreview == null && geckoView.visibility == View.GONE
                ) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            observer.registerFrameCommitCallback(committed)
            reviewContainer.invalidate()
            onDispose {
                if (observer.isAlive) observer.unregisterFrameCommitCallback(committed)
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        val allowRestart = state.failureReason?.let(PortalBridgePolicy::allowsManualRestart) == true
        val restartLabel = when (state.failureReason) {
            FailureReason.VERIFICATION_REQUIRED,
            FailureReason.ACCOUNT_MISMATCH,
            FailureReason.ACCOUNT_UNCONFIRMED -> stringResource(R.string.portal_sync_action_sign_in_again)
            FailureReason.SESSION_CRASHED,
            FailureReason.SEMESTER_CONFLICT,
            FailureReason.UNEXPECTED_PAYLOAD,
            FailureReason.BLOCKED_NAVIGATION,
            FailureReason.BLOCKED_WINDOW,
            FailureReason.BLOCKED_DOWNLOAD -> stringResource(R.string.portal_sync_action_restart)
            else -> stringResource(R.string.portal_sync_action_try_again)
        }

        val colors = MsritianTheme.colors
        val type = MsritianTheme.typography
        Column(Modifier.fillMaxSize().background(c.background).padding(horizontal = 20.dp)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.size(88.dp).background(colors.errorContainer, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.sync_error_symbol), style = type.largeTitle, color = colors.error)
                }
                Text(state.statusText, style = type.title1, color = colors.textPrimary, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (state.recoveryText.isNotEmpty()) {
                    Text(state.recoveryText, style = type.body, color = colors.textSecondary, textAlign = TextAlign.Center)
                }
                if (state.failureReason.recordsUnchanged()) {
                    Row(Modifier.background(colors.control, RoundedCornerShape(24.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_sheet_check), null, Modifier.size(16.dp), tint = colors.textSecondary)
                        Text(stringResource(R.string.sync_unchanged), style = type.caption, color = colors.textSecondary)
                    }
                }
                Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.sync_details), Modifier.weight(1f), style = type.body, color = colors.textPrimary)
                    TertiaryButton(
                        onClick = {
                            val copied = runCatching {
                                getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(
                                    android.content.ClipData.newPlainText("MSRITian", state.errorDetails),
                                )
                            }.isSuccess
                            if (!copied || android.os.Build.VERSION.SDK_INT < 33) {
                                android.widget.Toast.makeText(
                                    this@PortalSyncActivity,
                                    if (copied) R.string.portal_error_copied else R.string.portal_copy_failed,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    ) { Text(stringResource(R.string.portal_copy_error)) }
                }

                if (state.failureReason == FailureReason.SECURITY_ERROR) {
                    var browserUnavailable by remember { mutableStateOf(false) }
                    SecondaryButton(
                        onClick = { browserUnavailable = !openPortal() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    ) {
                        Text(stringResource(R.string.portal_continue_browser))
                    }
                    if (browserUnavailable) {
                        Text(stringResource(R.string.browser_needed), color = c.error)
                    }
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                PrimaryButton(
                    onClick = if (allowRestart) onRestart else onClose,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) {
                    Text(if (allowRestart) restartLabel else stringResource(R.string.portal_sync_return_dashboard))
                }
                if (allowRestart) TertiaryButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.portal_sync_return_dashboard))
                }
            }
        }
    }

    private fun startBrowserSession() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        teardownBrowserSession()
        diagnostics = if (AppLogs.enabled(this)) SyncDiagnostics() else null
        val gen = ++sessionGeneration
        browserFailedClosed = false
        deferredFailure = null
        capturedAccount = null
        trustedStudentName = null
        identityConfirmed = false
        autofillSentForCurrentPort = false
        autoReadStartedForCurrentPort = false
        ocrAttemptedForSession = false
        ocrRejectedOrAbstained = false
        secondarySignInStartedForSession = false
        cancelOcrJob()
        clearSignInTimeout()
        clearReadState()
        consumedInitialLoad = false
        initialLocationReached = false
        lastLocationUrl = null
        lastPageStartUrl = null
        extensionAttached = false
        canGoBackInSession = false
        updateContentVisibility(showReviewOrFailure = false)
        uiState = UiState(
            syncStage = SyncStage.BROWSER,
            starting = true,
            statusText = getString(R.string.portal_sync_starting),
        )

        val priorClear = pendingClearData
        if (priorClear == null) {
            openBrowserSession(gen)
            return
        }

        // A slow clear must never wipe cookies midway through the next sign-in.
        fun completeWait(success: Boolean) {
            if (isFinishing || isDestroyed || sessionGeneration != gen || pendingStartRunnable == null) return
            pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingStartRunnable = null
            if (success) openBrowserSession(gen) else failClosed(FailureReason.SESSION_CRASHED)
        }
        val timeout = Runnable { completeWait(false) }
        pendingStartRunnable = timeout
        mainHandler.postDelayed(timeout, CLEAR_DATA_WAIT_TIMEOUT_MS)
        priorClear.accept(
            { runOnMainThread {
                if (pendingClearData === priorClear) pendingClearData = null
                completeWait(true)
            } },
            { runOnMainThread {
                if (pendingClearData === priorClear) pendingClearData = null
                completeWait(false)
            } },
        )
    }

    private fun openBrowserSession(gen: Long) {
        if (isFinishing || isDestroyed || sessionGeneration != gen) return
        lifecycleScope.launch {
            val accountOutcome = withContext(Dispatchers.IO) {
                runCatching {
                    PortalAccountStore(applicationContext).forSync()
                }
            }
            if (isFinishing || isDestroyed || tearingDown || browserFailedClosed || sessionGeneration != gen) {
                return@launch
            }
            if (accountOutcome.isFailure) {
                failClosed(FailureReason.ACCOUNT_UNAVAILABLE)
                return@launch
            }
            val account = accountOutcome.getOrNull()
            if (account == null) {
                failClosed(FailureReason.ACCOUNT_UNAVAILABLE)
                return@launch
            }
            val target = PortalSyncEnvironment.createSessionTarget()
            if (target is PortalBridgePolicy.LivePortalTarget) {
                val wait = FailedSync.waitSeconds(application, account.id, PortalSyncEnvironment.clock().millis())
                if (wait > 0) {
                    diagnostics?.let { AppLogs.event(application, AppEvent.SYNC_COOLDOWN, wait * 1000L) }
                    diagnostics = null
                    android.widget.Toast.makeText(application, cooldownText(application, account.id, wait),
                        android.widget.Toast.LENGTH_SHORT).show()
                    closeToDashboard()
                    return@launch
                }
            }
            sessionTarget = target
            sessionTargetActive = true
            capturedAccount = CapturedAccountSnapshot(account)
            verification = account.verification.takeIf { target is PortalBridgePolicy.LivePortalTarget }
            if (target is PortalBridgePolicy.LivePortalTarget) {
                lifecycleScope.launch {
                    runCatching {
                        PortalSyncEnvironment.securityCodeRecognizer(applicationContext).warmUp()
                    }
                }
            }
            if (target.hidePortalDuringAutoSignIn) {
                showSignIn(SIGN_IN_PAGE_LOAD_TIMEOUT_MS)
            }
            if (!target.hidePortalDuringAutoSignIn) revealRefresh()
            launchGeckoSession(gen, target)
        }
    }

    private fun launchGeckoSession(gen: Long, target: SessionTarget) {
        if (isFinishing || isDestroyed || tearingDown || browserFailedClosed || sessionGeneration != gen) return
        val geckoRuntime = getOrCreateRuntime(applicationContext)
        runtime = geckoRuntime
        geckoRuntime.settings.setAllowInsecureConnections(target.allowInsecureConnections)

        val newSession = GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(true)
                .build(),
        )
        session = newSession
        if (!newSession.settings.usePrivateMode) {
            failClosed(FailureReason.NOT_PRIVATE_SESSION)
            return
        }

        configureSessionDelegates(newSession, gen)
        diagnostics?.mark(SyncMark.SESSION_OPEN)
        newSession.open(geckoRuntime)
        geckoView.setSession(newSession)

        preparePrivateExtension(geckoRuntime, newSession, gen)
    }

    private fun preparePrivateExtension(
        geckoRuntime: GeckoRuntime,
        activeSession: GeckoSession,
        gen: Long,
    ) {
        geckoRuntime.webExtensionController.ensureBuiltIn(
            PortalBridgePolicy.EXTENSION_ASSET_URI,
            PortalBridgePolicy.EXTENSION_ID,
        ).accept(
            { installed ->
                runOnMainThread {
                    if (isFinishing || isDestroyed || tearingDown || browserFailedClosed ||
                        sessionGeneration != gen || session !== activeSession
                    ) {
                        return@runOnMainThread
                    }
                    if (installed == null) {
                        failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                        return@runOnMainThread
                    }
                    uiState = uiState.copy(
                        starting = true,
                        statusText = getString(R.string.portal_sync_preparing),
                    )
                    if (installed.id == PortalBridgePolicy.EXTENSION_ID &&
                        installed.isBuiltIn &&
                        installed.metaData.allowedInPrivateBrowsing &&
                        installed.metaData.enabled
                    ) {
                        attachExtensionAndLoad(activeSession, installed, gen)
                        return@runOnMainThread
                    }
                    geckoRuntime.webExtensionController
                        .setAllowedInPrivateBrowsing(installed, true)
                        .accept(
                            { permitted ->
                                runOnMainThread {
                                    if (isFinishing || isDestroyed || tearingDown || browserFailedClosed ||
                                        sessionGeneration != gen || session !== activeSession
                                    ) {
                                        return@runOnMainThread
                                    }
                                    if (permitted == null ||
                                        permitted.id != PortalBridgePolicy.EXTENSION_ID ||
                                        !permitted.isBuiltIn ||
                                        !permitted.metaData.allowedInPrivateBrowsing ||
                                        !permitted.metaData.enabled
                                    ) {
                                        failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                                        return@runOnMainThread
                                    }
                                    attachExtensionAndLoad(activeSession, permitted, gen)
                                }
                            },
                            {
                                runOnMainThread {
                                    if (!isFinishing && !isDestroyed && !tearingDown && !browserFailedClosed &&
                                        sessionGeneration == gen && session === activeSession
                                    ) {
                                        failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                                    }
                                }
                            },
                        )
                }
            },
            {
                runOnMainThread {
                    if (!isFinishing && !isDestroyed && !tearingDown && !browserFailedClosed &&
                        sessionGeneration == gen && session === activeSession
                    ) {
                        failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                    }
                }
            },
        )
    }

    private fun attachExtensionAndLoad(
        activeSession: GeckoSession,
        extension: WebExtension,
        gen: Long,
    ) {
        if (isFinishing || isDestroyed || tearingDown || browserFailedClosed ||
            sessionGeneration != gen || session !== activeSession
        ) {
            return
        }
        registeredExtension = extension
        extensionAttached = true
        val delegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender,
            ): GeckoResult<Any>? {
                runOnMainThread {
                    if (!isFinishing && !isDestroyed && !tearingDown && !browserFailedClosed &&
                        sessionGeneration == gen && session === activeSession
                    ) {
                        handleValidatedExtensionMessage(
                            nativeApp = nativeApp,
                            message = message,
                            sender = sender,
                            fromPort = null,
                        )
                    }
                }
                return null
            }

            override fun onConnect(port: WebExtension.Port) {
                runOnMainThread {
                    if (!isFinishing && !isDestroyed && !tearingDown && !browserFailedClosed &&
                        sessionGeneration == gen && session === activeSession
                    ) {
                        handleNativePortConnect(port, activeSession, gen)
                    } else {
                        port.disconnect()
                    }
                }
            }
        }
        activeSession.webExtensionController.setMessageDelegate(
            extension,
            delegate,
            PortalBridgePolicy.NATIVE_APP_NAME,
        )
        uiState = uiState.copy(
            starting = false,
            pageLoading = true,
            pageProgress = 0,
            statusText = if (uiState.syncStage == SyncStage.SIGNING_IN) {
                uiState.statusText
            } else {
                getString(R.string.portal_sync_loading_page)
            },
            statusIsError = false,
            statusIsWarning = false,
        )
        attemptStart = SystemClock.elapsedRealtime()
        trace = null
        if (sessionTarget is PortalBridgePolicy.LivePortalTarget) {
            liveAttempt = capturedAccount?.id
            liveAttempt?.let { FailedSync.record(application, it, SyncOutcome.INTERRUPTED) }
        }
        diagnostics?.mark(SyncMark.NAVIGATE)
        activeSession.loadUri(sessionTarget.initialUrl)
    }

    private fun handleNativePortConnect(
        port: WebExtension.Port,
        activeSession: GeckoSession,
        gen: Long,
    ) {
        if (session !== activeSession || sessionGeneration != gen || browserFailedClosed ||
            tearingDown || isFinishing || isDestroyed
        ) {
            port.disconnect()
            return
        }
        val sender = port.sender
        val senderMeta = sender.webExtension.metaData
        val check = PortalBridgePolicy.validateSender(
            sessionTarget = sessionTarget,
            nativeApp = port.name,
            sessionPrivateMode = activeSession.settings.usePrivateMode,
            senderSameSession = sender.session === activeSession,
            senderSessionPrivateMode = sender.session?.settings?.usePrivateMode == true,
            senderExtensionId = sender.webExtension.id,
            senderExtensionBuiltIn = sender.webExtension.isBuiltIn,
            senderExtensionPrivateAllowed = senderMeta.allowedInPrivateBrowsing,
            senderExtensionEnabled = senderMeta.enabled,
            senderEnvironmentType = sender.environmentType,
            senderIsTopLevel = sender.isTopLevel,
            senderUrl = sender.url,
            payloadInIncognitoContext = true,
            payloadIsTopWindow = true,
        )
        if (check is CheckResult.Fail) {
            port.disconnect()
            failClosed(check.reason)
            return
        }
        if (readingInProgress || verifyingAccount) {
            clearReadState()
        }
        autofillSentForCurrentPort = false
        autoReadStartedForCurrentPort = false
        val previousPort = activePort
        if (previousPort != null) diagnostics?.mark(SyncMark.PORT_REPLACED)
        activePort = port
        previousPort?.disconnect()
        port.setDelegate(object : WebExtension.PortDelegate {
            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                runOnMainThread {
                    if (!isFinishing && !isDestroyed && !tearingDown && !browserFailedClosed &&
                        sessionGeneration == gen && session === activeSession && activePort === port
                    ) {
                        handleValidatedExtensionMessage(
                            nativeApp = port.name,
                            message = message,
                            sender = port.sender,
                            fromPort = port,
                        )
                    }
                }
            }

            override fun onDisconnect(disconnected: WebExtension.Port) {
                runOnMainThread {
                    if (activePort === disconnected) {
                        activePort = null
                        val currentSessionValid = session === activeSession &&
                            sessionGeneration == gen &&
                            !browserFailedClosed &&
                            !tearingDown &&
                            !isFinishing &&
                            !isDestroyed
                        if (!currentSessionValid) {
                            return@runOnMainThread
                        }
                        if (readingInProgress || verifyingAccount) {
                            diagnostics?.mark(SyncMark.PORT_DISCONNECTED)
                            clearReadState()
                            failClosed(FailureReason.REDIRECT_OR_NETWORK)
                        } else if (!uiState.pageLoading && uiState.syncStage == SyncStage.BROWSER) {
                            uiState = uiState.copy(
                                roster = emptyList(),
                                portReady = false,
                                statusText = when {
                                    uiState.statusIsError || uiState.statusIsWarning -> uiState.statusText
                                    uiState.autofillApplied -> getString(R.string.portal_sync_autofill_ready)
                                    else -> getString(R.string.portal_sync_waiting)
                                },
                                statusIsWarning = false,
                            )
                        } else {
                            uiState = uiState.copy(portReady = false)
                        }
                    }
                }
            }
        })
        uiState = uiState.copy(portReady = true)
        if (PortalBridgePolicy.isLiveAutofillAllowed(
                sessionTarget = sessionTarget,
                senderUrl = sender.url,
                hasAccount = capturedAccount != null,
            ) &&
            (uiState.syncStage == SyncStage.BROWSER || uiState.syncStage == SyncStage.SIGNING_IN)
        ) {
            port.postMessage(JSONObject().put("type", "autofillProbe"))
        }
    }

    private fun handleValidatedExtensionMessage(
        nativeApp: String,
        message: Any,
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port?,
    ) {
        val activeSession = session ?: return
        val json = message as? JSONObject ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val envelopeKeys = json.keys().asSequence().toList()
        if (PortalBridgePolicy.hasDisallowedEnvelopeKey(envelopeKeys)) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val senderMeta = sender.webExtension.metaData
        val senderCheck = PortalBridgePolicy.validateSender(
            sessionTarget = sessionTarget,
            nativeApp = nativeApp,
            sessionPrivateMode = activeSession.settings.usePrivateMode,
            senderSameSession = sender.session === activeSession,
            senderSessionPrivateMode = sender.session?.settings?.usePrivateMode == true,
            senderExtensionId = sender.webExtension.id,
            senderExtensionBuiltIn = sender.webExtension.isBuiltIn,
            senderExtensionPrivateAllowed = senderMeta.allowedInPrivateBrowsing,
            senderExtensionEnabled = senderMeta.enabled,
            senderEnvironmentType = sender.environmentType,
            senderIsTopLevel = sender.isTopLevel,
            senderUrl = sender.url,
            payloadInIncognitoContext = json.opt("inIncognitoContext") as? Boolean,
            payloadIsTopWindow = json.opt("isTopWindow") as? Boolean,
        )
        if (senderCheck is CheckResult.Fail) {
            failClosed(senderCheck.reason)
            return
        }

        val type = json.optString("type")
        if (fromPort != null) {
            when (type) {
                "loginFormReady" -> handleLoginFormReady(sender, fromPort)
                "loginSubmitted" -> {
                    if (fromPort === activePort && uiState.autofillApplied &&
                        PortalBridgePolicy.isLiveAutofillAllowed(sessionTarget, sender.url, capturedAccount != null)
                    ) onLoginSubmittedTransition()
                }
                "secondaryReady" -> {
                    if (fromPort !== activePort || browserFailedClosed || readingInProgress || verifyingAccount ||
                        (uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
                        uiState.roster.isNotEmpty() ||
                        !PortalBridgePolicy.isLiveAutofillAllowed(sessionTarget, sender.url, capturedAccount != null)
                    ) return
                    handleSecondaryReadyState(fromPort, sessionGeneration)
                }
                "loginFilled" -> handleLoginFilled(json, sender, fromPort)
                "securityCodeReady" -> handleSecurityCodeReady(json, sender, fromPort)
                "securityCodeUnavailable" -> handleSecurityCodeUnavailable(sender, fromPort)
                "roster" -> handleRosterMessage(json)
                "accountVerified" -> handleAccountVerified(json, fromPort)
                "readProgress" -> handleReadProgressMessage(json)
                "readError" -> handleReadErrorMessage(json)
                "semesterPayload" -> handleSemesterPayloadMessage(json)
                "readCancelled" -> Unit
                else -> failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            }
        } else {
            when (type) {
                "contextError" -> failClosed(FailureReason.NOT_INCOGNITO_CONTEXT)
                "pageNotice", "readError" ->
                    failClosed(PortalBridgePolicy.mapReadErrorCode(json.optString("code")), source = json)
                else -> failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            }
        }
    }

    private fun handleLoginFormReady(
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port,
    ) {
        if (fromPort !== activePort || browserFailedClosed || readingInProgress || verifyingAccount ||
            (uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
            uiState.roster.isNotEmpty()
        ) {
            return
        }
        if (autofillSentForCurrentPort) return
        val account = capturedAccount ?: return
        if (!PortalBridgePolicy.isLiveAutofillAllowed(sessionTarget, sender.url, hasAccount = true)) {
            return
        }
        if (uiState.syncStage == SyncStage.SIGNING_IN) {
            if (ocrAttemptedForSession) {
                applyLoginFormRejectedFallback()
            } else {
                scheduleSignInTimeout(SIGN_IN_OCR_SUBMIT_TIMEOUT_MS)
            }
        } else if (ocrAttemptedForSession) {
            ocrRejectedOrAbstained = true
        }
        diagnostics?.mark(SyncMark.LOGIN_FORM)
        autofillSentForCurrentPort = true
        fromPort.postMessage(
            JSONObject()
                .put("type", "fillLogin")
                .put("usn", account.usn)
                .put("dob", account.dob.toString()),
        )
    }

    private fun handleLoginFilled(
        json: JSONObject,
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port,
    ) {
        if (fromPort !== activePort || browserFailedClosed) return
        if (!PortalBridgePolicy.isLiveAutofillAllowed(
                sessionTarget = sessionTarget,
                senderUrl = sender.url,
                hasAccount = capturedAccount != null,
            )
        ) {
            return
        }
        val activeStage = uiState.syncStage == SyncStage.BROWSER || uiState.syncStage == SyncStage.SIGNING_IN
        if (json.opt("filled") as? Boolean == true &&
            activeStage &&
            uiState.roster.isEmpty() &&
            !readingInProgress &&
            !verifyingAccount &&
            !uiState.statusIsError &&
            !uiState.statusIsWarning
        ) {
            if (!ocrAttemptedForSession) {
                ocrAttemptedForSession = true
                if (uiState.syncStage == SyncStage.SIGNING_IN) {
                    scheduleSignInTimeout(SIGN_IN_OCR_SUBMIT_TIMEOUT_MS)
                }
                uiState = uiState.copy(
                    autofillApplied = true,
                    statusText = if (uiState.syncStage == SyncStage.SIGNING_IN) {
                        uiState.statusText
                    } else {
                        getString(R.string.portal_sync_reading_security_code)
                    },
                )
                fromPort.postMessage(JSONObject().put("type", "securityCodeProbe"))
            } else {
                uiState = uiState.copy(
                    autofillApplied = true,
                    statusText = if (uiState.syncStage == SyncStage.SIGNING_IN) {
                        uiState.statusText
                    } else {
                        getString(
                            if (ocrRejectedOrAbstained) R.string.portal_sync_ocr_fallback
                            else R.string.portal_sync_autofill_ready,
                        )
                    },
                )
                fromPort.postMessage(JSONObject().put("type", "securityCodeAbstained"))
            }
        } else if (json.opt("filled") as? Boolean != true && uiState.syncStage == SyncStage.SIGNING_IN) {
            revealPortalForManualEntry(
                clearVerification = false,
                statusTextValue = getString(R.string.portal_sync_waiting),
            )
        }
    }

    private fun handleSecurityCodeUnavailable(
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port,
    ) {
        if (fromPort !== activePort || browserFailedClosed) return
        if (!PortalBridgePolicy.isLiveAutofillAllowed(sessionTarget, sender.url, capturedAccount != null)) {
            return
        }
        applySecurityCodeUnavailableFallback()
    }

    private fun handleSecurityCodeReady(
        json: JSONObject,
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port,
    ) {
        if (fromPort !== activePort || browserFailedClosed || readingInProgress || verifyingAccount ||
            (uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
            uiState.roster.isNotEmpty()
        ) {
            return
        }
        if (!PortalBridgePolicy.isLiveAutofillAllowed(sessionTarget, sender.url, capturedAccount != null)) {
            return
        }
        val image = json.opt("image") as? String
        val mime = json.opt("mime") as? String
        val keys = json.keys().asSequence().toList()
        if (!PortalBridgePolicy.isValidSecurityCodeImagePayload(keys, image, mime)) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val validImage = image ?: return
        val validMime = mime ?: return
        if (ocrInProgress || ocrRejectedOrAbstained) return

        val gen = sessionGeneration
        ocrInProgress = true
        ocrJob?.cancel()
        if (uiState.syncStage == SyncStage.SIGNING_IN) {
            scheduleSignInTimeout(SIGN_IN_OCR_SUBMIT_TIMEOUT_MS)
        } else {
            uiState = uiState.copy(
                statusText = getString(R.string.portal_sync_reading_security_code),
            )
        }
        ocrJob = lifecycleScope.launch {
            val recognized = withTimeoutOrNull(OCR_RECOGNIZE_TIMEOUT_MS) {
                runCatching {
                    PortalSyncEnvironment.securityCodeRecognizer(applicationContext)
                        .recognize(validImage, validMime)
                }.getOrNull()
            }
            if (isFinishing || isDestroyed || tearingDown || browserFailedClosed ||
                sessionGeneration != gen || activePort !== fromPort ||
                readingInProgress || verifyingAccount || ocrRejectedOrAbstained ||
                uiState.roster.isNotEmpty() ||
                !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            ) {
                ocrInProgress = false
                return@launch
            }
            ocrInProgress = false
            applyOcrRecognitionOutcome(recognized, fromPort)
        }
    }

    private fun onLoginSubmittedTransition() {
        diagnostics?.mark(SyncMark.LOGIN_SUBMITTED)
        if (verification != null || uiState.syncStage == SyncStage.SIGNING_IN) {
            showSignIn(SIGN_IN_FALLBACK_TIMEOUT_MS)
        }
    }

    private fun handleSecondaryReadyState(
        fromPort: WebExtension.Port?,
        gen: Long,
    ) {
        val pending = verification
        diagnostics?.mark(SyncMark.SECONDARY_READY)
        uiState = uiState.copy(secondaryAvailable = true)
        if (pending == null) {
            if (uiState.syncStage == SyncStage.SIGNING_IN) {
                revealPortalForManualEntry(
                    clearVerification = true,
                    statusTextValue = getString(R.string.portal_sync_secondary_fallback),
                )
            } else if (!uiState.statusIsError && !uiState.statusIsWarning) {
                uiState = uiState.copy(
                    statusText = getString(R.string.portal_sync_secondary_fallback),
                )
            }
            return
        }
        secondarySignInStartedForSession = true
        showSignIn(SIGN_IN_FALLBACK_TIMEOUT_MS)
        if (fromPort == null) return
        lifecycleScope.launch {
            kotlinx.coroutines.delay(3_000)
            if (verification !== pending || gen != sessionGeneration ||
                fromPort !== activePort || browserFailedClosed || tearingDown ||
                isFinishing || isDestroyed || !uiState.secondaryAvailable ||
                (uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
                readingInProgress || verifyingAccount ||
                uiState.roster.isNotEmpty() || !lifecycle.currentState.isAtLeast(
                    androidx.lifecycle.Lifecycle.State.RESUMED,
                )
            ) {
                return@launch
            }
            verification = null
            uiState = uiState.copy(secondaryAvailable = false)
            diagnostics?.mark(SyncMark.SECONDARY_SUBMIT)
            fromPort.postMessage(
                JSONObject().put("type", "verifyOnce")
                    .put("method", pending.method)
                    .put("digits", pending.digits),
            )
        }
    }

    private fun applyLoginFormRejectedFallback() {
        ocrRejectedOrAbstained = true
        revealPortalForManualEntry(
            clearVerification = false,
            statusTextValue = getString(R.string.portal_sync_ocr_fallback),
        )
    }

    private fun applySecurityCodeUnavailableFallback() {
        ocrRejectedOrAbstained = true
        ocrInProgress = false
        if (uiState.syncStage == SyncStage.SIGNING_IN) {
            revealPortalForManualEntry(
                clearVerification = false,
                statusTextValue = getString(R.string.portal_sync_autofill_ready),
            )
        } else if (uiState.syncStage == SyncStage.BROWSER &&
            uiState.roster.isEmpty() &&
            !readingInProgress &&
            !verifyingAccount &&
            !uiState.statusIsError &&
            !uiState.statusIsWarning
        ) {
            uiState = uiState.copy(
                statusText = getString(R.string.portal_sync_autofill_ready),
            )
        }
    }

    private fun applyOcrRecognitionOutcome(
        recognized: String?,
        fromPort: WebExtension.Port?,
    ) {
        if (recognized != null && PortalBridgePolicy.isValidSecurityCode(recognized)) {
            if (uiState.syncStage == SyncStage.SIGNING_IN || verification != null) {
                showSignIn(SIGN_IN_OCR_SUBMIT_TIMEOUT_MS)
            } else if (!uiState.statusIsError && !uiState.statusIsWarning) {
                uiState = uiState.copy(
                    statusText = getString(R.string.portal_sync_ocr_submitting),
                )
            }
            fromPort?.postMessage(
                JSONObject()
                    .put("type", "submitSecurityCode")
                    .put("code", recognized),
            )
        } else {
            ocrRejectedOrAbstained = true
            revealPortalForManualEntry(
                clearVerification = false,
                statusTextValue = getString(R.string.portal_sync_ocr_fallback),
            )
            fromPort?.postMessage(JSONObject().put("type", "securityCodeAbstained"))
        }
    }

    private fun handleRosterMessage(json: JSONObject) {
        verification = null
        if (uiState.syncStage == SyncStage.SAVING ||
            uiState.syncStage == SyncStage.CANCELLED ||
            uiState.failedClosed
        ) {
            return
        }
        if (json.has("incomplete") && json.opt("incomplete") !is Boolean) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        if (json.has("studentName") &&
            json.opt("studentName") != null &&
            json.opt("studentName") !== JSONObject.NULL &&
            json.opt("studentName") !is String
        ) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val list = json.optJSONArray("courses") ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val entries = ArrayList<RosterEntry>(list.length())
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: run {
                failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                return
            }
            val keys = item.keys().asSequence().toList()
            if (PortalBridgePolicy.hasDisallowedEnvelopeKey(keys)) {
                failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                return
            }
            val code = item.optString("code", "")
            val name = item.optString("name", "")
            val percent = item.optDouble("percent", Double.NaN)
            entries.add(RosterEntry(code, name, percent))
        }
        val semester = json.optInt("semester", 0)
        val missingLabel = json.opt("missingSemesterLabel") == true
        val validation = PortalBridgePolicy.validateRosterEntries(entries, semester)
        if (validation is CheckResult.Fail) {
            failClosed(validation.reason)
            return
        }

        val incomplete = json.optBoolean("incomplete", false)
        if (incomplete || !PortalBridgePolicy.canReadSemester(entries, incomplete, semester)) {
            failClosed(
                reason = FailureReason.UNEXPECTED_PAYLOAD,
                recoveryRes = R.string.portal_recover_incomplete_roster,
            )
            return
        }

        val account = capturedAccount ?: run {
            failClosed(FailureReason.ACCOUNT_UNAVAILABLE)
            return
        }

        // A repeated roster must not replace the name tied to an ongoing verification.
        if (autoReadStartedForCurrentPort || verifyingAccount || readingInProgress) {
            return
        }
        identityConfirmed = false
        trustedStudentName = PortalBridgePolicy.sanitizeTrustedStudentName(json.opt("studentName") as? String)
        diagnostics?.mark(SyncMark.ROSTER)
        autoReadStartedForCurrentPort = true
        uiState = uiState.copy(
            starting = false,
            pageLoading = false,
            pageProgress = 100,
            autofillApplied = false,
            secondaryAvailable = false,
            roster = entries,
            portReady = activePort != null,
            statusText = getString(R.string.portal_sync_stage_starting_read),
            statusIsError = false,
            statusIsWarning = false,
        )
        val log = diagnostics
        log?.lookup()
        cacheLookup = lifecycleScope.async(Dispatchers.IO) {
            try {
                SectionCache.load(application, account.id, semester, entries.map { it.code }, log, missingLabel)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                log?.miss(CacheMiss.LOOKUP_ERROR)
                SectionCache()
            }.also { log?.mark(SyncMark.CACHE_READY) }
        }
        diagnostics?.mark(SyncMark.VERIFY)
        beginAccountVerification(account)
    }

    private fun beginAccountVerification(account: CapturedAccountSnapshot) {
        if (verifyingAccount || readingInProgress || browserFailedClosed || uiState.saving) return
        val port = activePort ?: return
        val verifyId = nextReadId++
        verifyingAccount = true
        pendingVerifyId = verifyId
        val salt = PortalBridgePolicy.generateVerificationSalt()
        val expectedDigest = PortalBridgePolicy.accountVerificationDigest(salt, account.usn)
        updateContentVisibility(showReviewOrFailure = true)
        uiState = uiState.copy(
            syncStage = SyncStage.VERIFYING_ACCOUNT,
            statusText = getString(R.string.portal_sync_stage_verifying_account),
            statusIsError = false,
            statusIsWarning = false,
        )
        clearReadTimers()
        mainHandler.postDelayed(totalTimeoutRunnable, PortalBridgePolicy.READ_TIMEOUT_MS)
        port.postMessage(
            JSONObject()
                .put("type", "verifyAccount")
                .put("readId", verifyId)
                .put("salt", salt)
                .put("expectedDigest", expectedDigest),
        )
    }

    private fun handleAccountVerified(json: JSONObject, fromPort: WebExtension.Port) {
        if (fromPort !== activePort || !verifyingAccount) return
        val msgReadId = json.optLong("readId", -1L)
        if (msgReadId != pendingVerifyId) return
        clearReadTimers()
        verifyingAccount = false
        pendingVerifyId = 0L

        when (json.optString("status", "")) {
            "MISMATCH" -> {
                identityConfirmed = false
                trustedStudentName = null
                failClosed(FailureReason.ACCOUNT_MISMATCH)
            }
            "UNKNOWN" -> {
                identityConfirmed = false
                trustedStudentName = null
                failClosed(FailureReason.ACCOUNT_UNCONFIRMED)
            }
            "MATCH" -> {
                diagnostics?.mark(SyncMark.VERIFIED)
                identityConfirmed = true
                if (PortalBridgePolicy.canReadSemester(uiState.roster, incomplete = false, semester = 0)) {
                    triggerSemesterRead()
                } else {
                    failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                }
            }
            else -> failClosed(FailureReason.UNEXPECTED_PAYLOAD)
        }
    }

    private fun handleReadProgressMessage(json: JSONObject) {
        if (!readingInProgress) {
            return
        }
        val msgReadId = json.optLong("readId", -1L)
        if (msgReadId != pendingReadId) {
            return
        }
        val current = json.optInt("current", -1)
        val total = json.optInt("total", -1)
        val code = json.optString("code", "")
        val stage = json.optString("stage", "")
        if (total != pendingReadRoster.size || current < lastProgressCurrent) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val stepsTotal = total * 2 + 3
        if (stage in setOf("Timetable", "Events")) {
            if (current != total || code.isNotEmpty()) {
                failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                return
            }
            diagnostics?.mark(SyncMark.OPTIONAL)
            lastProgressCurrent = total
            mainHandler.removeCallbacks(stepStallTimeoutRunnable)
            mainHandler.postDelayed(stepStallTimeoutRunnable, PortalBridgePolicy.STEP_STALL_TIMEOUT_MS)

            val stepProgress = if (stage == "Timetable") total * 2 + 1 else total * 2 + 2
            val text = getString(
                if (stage == "Timetable") {
                    R.string.portal_sync_stage_fetching_timetable
                } else {
                    R.string.portal_sync_stage_fetching_events
                },
            )
            uiState = uiState.copy(
                progressCurrent = stepProgress,
                progressTotal = stepsTotal,
                currentCourseIndex = total,
                currentCourseCode = "",
                currentCourseName = "",
                currentFetchKind = stage,
                progressText = text,
                statusText = text,
                statusIsError = false,
                statusIsWarning = false,
            )
            return
        }
        if (current !in 1..total ||
            pendingReadRoster.getOrNull(current - 1)?.code != code ||
            stage !in setOf("Attendance", "CIE")
        ) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val courseEntry = pendingReadRoster.getOrNull(current - 1) ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        diagnostics?.course(current, total)
        lastProgressCurrent = current
        mainHandler.removeCallbacks(stepStallTimeoutRunnable)
        mainHandler.postDelayed(stepStallTimeoutRunnable, PortalBridgePolicy.STEP_STALL_TIMEOUT_MS)

        val stepProgress = ((current - 1) * 2 + if (stage == "CIE") 2 else 1).coerceIn(1, total * 2)
        val text = getString(R.string.portal_sync_progress_semester, current, total, code, stage)
        uiState = uiState.copy(
            progressCurrent = stepProgress,
            progressTotal = stepsTotal,
            currentCourseIndex = current,
            currentCourseCode = code,
            currentCourseName = courseEntry.name,
            currentFetchKind = stage,
            progressText = text,
            statusText = text,
            statusIsError = false,
            statusIsWarning = false,
        )
    }

    @Volatile private var diagnostics: SyncDiagnostics? = null
    private var attemptStart = 0L
    private var trace: RequestTrace? = null
    private var liveAttempt: String? = null
    private var confirmedAbsent = emptySet<String>()
    private var degradedRead = false
    private var retryAfterSeconds = 0

    private fun finishAttempt(result: SyncOutcome, failure: FailureReason? = null,
                              saved: Boolean = false, partial: Boolean = false, warning: String? = null) {
        if (attemptStart == 0L) {
            // Setup can fail before navigation. Logging must never start a cooldown.
            diagnostics?.let { AppLogs.setupEnded(this, intent.getBooleanExtra("automatic_sync", false), failure, it) }
            diagnostics = null
            return
        }
        val duration = SystemClock.elapsedRealtime() - attemptStart
        attemptStart = 0L
        val limit = liveAttempt?.let { FailedSync.record(application, it, result, retryAfterSeconds) }
            ?: SyncLimit(outcome = result, seconds = 0)
        liveAttempt = null
        if (AppLogs.enabled(this)) AppLogs.sync(this, intent.getBooleanExtra("automatic_sync", false),
            duration, limit, trace, failure, saved, partial, retryAfterSeconds, warning, diagnostics)
        diagnostics = null
        retryAfterSeconds = 0
        degradedRead = false
    }

    private fun handleReadErrorMessage(json: JSONObject) {
        val reason = PortalBridgePolicy.mapReadErrorCode(json.optString("code"))
        val hasReadId = json.has("readId")
        val msgReadId = json.optLong("readId", -1L)
        val isFatalPortalStop = reason == FailureReason.ACCESS_DENIED ||
            reason == FailureReason.RATE_LIMITED ||
            reason == FailureReason.VERIFICATION_REQUIRED

        if (!isFatalPortalStop) {
            if (!readingInProgress && !verifyingAccount) return
            if (hasReadId) {
                val matchesRead = readingInProgress && msgReadId == pendingReadId
                val matchesVerify = verifyingAccount && msgReadId == pendingVerifyId
                if (!matchesRead && !matchesVerify) return
            }
        }
        clearReadState()
        failClosed(reason, source = json)
    }

    private fun handleSemesterPayloadMessage(json: JSONObject) {
        val msgReadId = json.optLong("readId", -1L)
        if (!readingInProgress || msgReadId != pendingReadId) {
            if (msgReadId in 1 until nextReadId) return
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        trace = RequestTrace.from(json)
        diagnostics?.mark(SyncMark.PAYLOAD)
        val requestedRoster = pendingReadRoster
        clearReadState()

        val preview = parseValidatedPreview(
            encoded = json.opt("payload"),
            maxChars = PortalBridgePolicy.MAX_BATCH_PAYLOAD_CHARS,
            expectedCount = requestedRoster.size,
        ) ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val returnedRoster = preview.courses.map {
            RosterEntry(
                code = it.course.code,
                name = it.course.name,
                percent = it.course.reportedPercent ?: Double.NaN,
            )
        }
        if (PortalBridgePolicy.verifyBatchCoursesMatchRoster(requestedRoster, returnedRoster) is CheckResult.Fail) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        if (capturedAccount == null || !identityConfirmed) {
            failClosed(FailureReason.ACCOUNT_UNCONFIRMED)
            return
        }

        confirmedAbsent = json.optJSONArray("absent")?.let { list ->
            (0 until minOf(3, list.length())).mapNotNull { i ->
                list.optString(i).takeIf { it in setOf("Timetable", "Events", "Exam History") }
            }.toSet()
        }.orEmpty()
        degradedRead = json.optBoolean("degraded") || preview.warning?.let {
            it.endsWith("(NETWORK)") || it.endsWith("(TIMEOUT)")
        } == true
        retryAfterSeconds = json.optInt("retryAfter").coerceAtLeast(0)
        autoSaveCompleteBatch(preview)
    }

    private fun parseValidatedPreview(
        encoded: Any?,
        maxChars: Int,
        expectedCount: Int,
    ): PortalPreview? {
        val str = encoded as? String ?: return null
        if (str.length !in 1..maxChars) return null
        val payload = runCatching { JSONObject(str) }.getOrNull() ?: return null
        if (PortalBridgePolicy.hasDisallowedEnvelopeKey(payload.keys().asSequence().toList())) {
            return null
        }
        val expected = payload.optInt("expected", -1)
        val coursesArr = payload.optJSONArray("courses")
        if (expected != expectedCount || coursesArr == null || coursesArr.length() != expectedCount) {
            return null
        }
        for (i in 0 until coursesArr.length()) {
            val obj = coursesArr.optJSONObject(i) ?: return null
            if (PortalBridgePolicy.hasDisallowedEnvelopeKey(obj.keys().asSequence().toList())) {
                return null
            }
        }
        val clock = PortalSyncEnvironment.clock()
        val preview = try {
            parsePreview(
                obj = payload,
                now = clock.millis(),
                preserveFutureSlots = true,
                today = LocalDate.now(clock),
            )
        } catch (_: ImportFailure) {
            return null
        } catch (_: Exception) {
            return null
        }
        if (preview.courses.size != expectedCount) return null
        return preview
    }

    private fun triggerSemesterRead() {
        if (readingInProgress || verifyingAccount || browserFailedClosed || uiState.saving) return
        val port = activePort ?: return
        val rosterSnapshot = uiState.roster.toList()
        if (!PortalBridgePolicy.canReadSemester(rosterSnapshot, incomplete = false, semester = 0)) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val readId = nextReadId++
        readingInProgress = true
        pendingReadId = readId
        pendingReadRoster = rosterSnapshot
        lastProgressCurrent = 0
        val startingText = resources.getQuantityString(
            R.plurals.portal_sync_reading_semester_starting,
            rosterSnapshot.size,
            rosterSnapshot.size,
        )
        updateContentVisibility(showReviewOrFailure = true)
        uiState = uiState.copy(
            syncStage = SyncStage.READING,
            reading = true,
            progressCurrent = 0,
            progressTotal = rosterSnapshot.size * 2 + 3,
            currentCourseIndex = 0,
            currentCourseCode = "",
            currentCourseName = "",
            currentFetchKind = "",
            progressText = startingText,
            statusText = startingText,
            statusIsError = false,
            statusIsWarning = false,
        )

        clearReadTimers()
        mainHandler.postDelayed(
            totalTimeoutRunnable,
            PortalBridgePolicy.semesterReadTimeoutMs(rosterSnapshot.size),
        )
        mainHandler.postDelayed(stepStallTimeoutRunnable, PortalBridgePolicy.STEP_STALL_TIMEOUT_MS)

        diagnostics?.mark(SyncMark.READ_START)
        port.postMessage(
            JSONObject()
                .put("type", "readSemester")
                .put("readId", readId)
                .put("includeSchedule", true)
                .put("diagnostics", AppLogs.enabled(this))
                .put("pairCourseReads", true)
                .put("pairScheduleReads", true)
                .put("pairTimetableWeeks", true)
                .put("codes", JSONArray(rosterSnapshot.map { it.code })),
        )

        // Send only reuse flags while courses load. Never wait for disk to start a read.
        val lookup = cacheLookup ?: return
        val log = diagnostics
        lifecycleScope.launch {
            val flags = lookup.await()
            if (flags == SectionCache() || activePort !== port || pendingReadId != readId ||
                !readingInProgress || !identityConfirmed) {
                log?.mark(SyncMark.CACHE_UNUSED)
                return@launch
            }
            log?.mark(SyncMark.CACHE_SENT)
            port.postMessage(JSONObject().put("type", "sectionCache").put("readId", readId)
                .put("cache", flags.flags()))
        }
    }

    private fun cancelActiveRead() {
        val wasSigningIn = uiState.syncStage == SyncStage.SIGNING_IN
        if ((!wasSigningIn && !readingInProgress && !verifyingAccount) ||
            browserFailedClosed ||
            uiState.saving
        ) {
            return
        }
        diagnostics?.mark(SyncMark.CANCELLED)
        finishAttempt(SyncOutcome.INTERRUPTED)
        val cancelledId = pendingReadId
        val wasReading = readingInProgress
        clearSignInTimeout()
        verification = null
        secondarySignInStartedForSession = false
        clearReadState()
        if (wasSigningIn) {
            teardownBrowserSession()
        } else if (wasReading) {
            activePort?.postMessage(
                JSONObject()
                    .put("type", "cancelRead")
                    .put("readId", cancelledId),
            )
        }
        updateContentVisibility(showReviewOrFailure = true)
        uiState = uiState.copy(
            syncStage = SyncStage.CANCELLED,
            reading = false,
            progressCurrent = 0,
            progressTotal = 0,
            currentCourseIndex = 0,
            currentCourseCode = "",
            currentCourseName = "",
            currentFetchKind = "",
            progressText = "",
            statusText = getString(R.string.portal_sync_cancelled),
            statusIsError = false,
            statusIsWarning = false,
        )
    }

    private fun onReadTimedOut() {
        if (!readingInProgress && !verifyingAccount) return
        clearReadState()
        failClosed(FailureReason.TIMEOUT)
    }

    private fun clearReadTimers() {
        mainHandler.removeCallbacks(totalTimeoutRunnable)
        mainHandler.removeCallbacks(stepStallTimeoutRunnable)
    }

    private fun cancelOcrJob() {
        ocrJob?.cancel()
        ocrJob = null
        ocrInProgress = false
    }

    private fun clearReadState() {
        clearReadTimers()
        cancelOcrJob()
        verifyingAccount = false
        pendingVerifyId = 0L
        readingInProgress = false
        pendingReadId = 0L
        pendingReadRoster = emptyList()
        lastProgressCurrent = 0
    }

    private fun autoSaveCompleteBatch(preview: PortalPreview) {
        if (uiState.saving) return
        updateContentVisibility(showReviewOrFailure = true)
        uiState = uiState.copy(
            syncStage = SyncStage.SAVING,
            unresolvedPreview = null,
            starting = false,
            pageLoading = false,
            pageProgress = 100,
            reading = false,
            progressCurrent = uiState.progressTotal,
            saving = true,
            statusText = getString(R.string.portal_sync_stage_saving),
        )
        val verifiedName = trustedStudentName
        diagnostics?.parsed(preview, confirmedAbsent)
        diagnostics?.mark(SyncMark.SAVE_START)
        lifecycleScope.launch {
            val outcome = commitBatchWithAccountCheck(preview, verifiedName)
            if (isFinishing || isDestroyed) return@launch
            when (outcome) {
                is SaveOutcome.Success -> {
                    val restriction = deferredFailure?.takeIf {
                        it == FailureReason.ACCESS_DENIED || it == FailureReason.RATE_LIMITED
                    }
                    val result = when {
                        restriction != null -> SyncOutcome.failure(restriction, 0)
                        degradedRead -> SyncOutcome.NETWORK
                        else -> SyncOutcome.SAVED
                    }
                    diagnostics?.mark(SyncMark.SAVED)
                    val sectionWarning = listOfNotNull(preview.warning, "Exam History".takeUnless { outcome.historySaved })
                        .joinToString(", ").ifEmpty { null }
                    finishAttempt(result, restriction, saved = true,
                        partial = outcome.partial > 0 || sectionWarning != null, warning = sectionWarning)
                    if (outcome.partial > 0) {
                        android.widget.Toast.makeText(applicationContext,
                            "${preview.courses.size - outcome.partial} of ${preview.courses.size} courses fully updated. Check Academics for details.",
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                    sectionWarning?.let { warning ->
                        android.widget.Toast.makeText(applicationContext,
                            "Courses saved. Couldn’t refresh $warning. Previous data kept where available.",
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                    finishWithSyncedResult(preview.courses.size, outcome.semester, outcome.profileId)
                }
                SaveOutcome.AccountUnavailable -> {
                    uiState = uiState.copy(saving = false)
                    if (!browserFailedClosed) {
                        failClosed(FailureReason.ACCOUNT_UNAVAILABLE)
                    } else {
                        showFailureScreen(FailureReason.ACCOUNT_UNAVAILABLE)
                    }
                }
                SaveOutcome.AccountChanged -> {
                    uiState = uiState.copy(saving = false)
                    if (!browserFailedClosed) {
                        failClosed(FailureReason.ACCOUNT_CHANGED)
                    } else {
                        showFailureScreen(FailureReason.ACCOUNT_CHANGED)
                    }
                }
                SaveOutcome.SemesterUnresolved -> {
                    uiState = uiState.copy(saving = false)
                    if (browserFailedClosed) {
                        showFailureScreen(deferredFailure ?: FailureReason.SEMESTER_UNRESOLVED)
                    } else {
                        // Disconnect before waiting for input. Keep only the verified batch in
                        // activity memory. Confirmation runs the account and Room checks again.
                        failClosed(FailureReason.SEMESTER_UNRESOLVED)
                        trustedStudentName = verifiedName
                        uiState = uiState.copy(unresolvedPreview = preview)
                    }
                }
                SaveOutcome.SemesterConflict -> {
                    uiState = uiState.copy(saving = false)
                    if (!browserFailedClosed) {
                        failClosed(FailureReason.SEMESTER_CONFLICT)
                    } else {
                        showFailureScreen(FailureReason.SEMESTER_CONFLICT)
                    }
                }
                SaveOutcome.ValidationFailure -> {
                    uiState = uiState.copy(saving = false)
                    if (!browserFailedClosed) {
                        failClosed(FailureReason.UNEXPECTED_PAYLOAD, recoveryRes = R.string.portal_sync_save_error_generic)
                    } else {
                        showFailureScreen(FailureReason.UNEXPECTED_PAYLOAD, recoveryRes = R.string.portal_sync_save_error_generic)
                    }
                }
            }
        }
    }

    private suspend fun commitBatchWithAccountCheck(
        preview: PortalPreview,
        verifiedName: String?,
    ): SaveOutcome = withContext(Dispatchers.IO) {
        val app = application
        val currentOutcome = runCatching { PortalAccountStore(app).forSync() }
        if (currentOutcome.isFailure) {
            return@withContext SaveOutcome.AccountUnavailable
        }
        val current = currentOutcome.getOrNull()
        val captured = capturedAccount ?: return@withContext SaveOutcome.AccountUnavailable
        val sameAccount = PortalBridgePolicy.isSameAccount(
            capturedId = captured.id,
            capturedUsn = captured.usn,
            capturedDob = captured.dob,
            currentId = current?.id,
            currentUsn = current?.usn,
            currentDob = current?.dob,
        )
        if (!sameAccount || !identityConfirmed || !captured.login.sameLogin(current)) {
            return@withContext SaveOutcome.AccountChanged
        }
        try {
            val repo = DashboardModel.sharedRepository(app)
            val incomingCodes = preview.courses.map { it.course.code }.toSet()
            val conflictMsg = if (preview.semesterConflict) {
                preview.conflictMessage ?: getString(R.string.portal_fail_semester_conflict)
            } else {
                null
            }
            val savedBatch = repo.resolveAndSavePortalSemester(
                accountId = captured.id,
                detectedSemester = preview.suggestedSemester,
                readAt = preview.readAt,
                incomingCodes = incomingCodes,
                allowFutureSlots = true,
                timetableImport = preview.timetable.takeUnless { it.status == PortalSectionStatus.UNAVAILABLE },
                eventsImport = preview.events.takeUnless { it.status == PortalSectionStatus.UNAVAILABLE },
                semesterConflictMessage = conflictMsg,
            ) { resolvedSemester ->
                preview.batch(
                    semester = resolvedSemester,
                    accountId = captured.id,
                    studentName = verifiedName,
                )
            }
            val historySaved = saveHistoryAfterCommit {
                preview.examHistory?.let { history ->
                    dev.msritian.credits.CreditsGpaStore.saveExamHistory(app, savedBatch.profile.id, history)
                }
            }
            if (!PortalAccountStore(app).completeSync(captured.login)) {
                return@withContext SaveOutcome.AccountChanged
            }
            DashboardModel.recordPortalSync(
                context = app,
                accountId = captured.id,
                profileId = savedBatch.profile.id,
                syncedAt = PortalSyncEnvironment.clock().millis(),
            )
            // Reuse hints are expendable and must never turn a committed import into a failure.
            runCatching { SectionCache.remember(app, savedBatch.profile.id, preview, confirmedAbsent) }
                .onSuccess { diagnostics?.mark(SyncMark.CACHE_RECORDED) }
                .onFailure { diagnostics?.mark(SyncMark.CACHE_WRITE_FAILED) }
            SaveOutcome.Success(savedBatch.profile.id, savedBatch.profile.semester,
                savedBatch.courses.count { it.course.attendanceIssue != null || it.course.marksStale }, historySaved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SemesterConflictException) {
            SaveOutcome.SemesterConflict
        } catch (_: UnresolvedSemesterException) {
            SaveOutcome.SemesterUnresolved
        } catch (_: Throwable) {
            SaveOutcome.ValidationFailure
        }
    }

    private fun finishWithSyncedResult(count: Int, semester: Int, profileId: String) {
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(EXTRA_SYNCED_COUNT, count)
                .putExtra(EXTRA_SYNCED_SEMESTER, semester)
                .putExtra(EXTRA_SYNCED_PROFILE_ID, profileId),
        )
        finish()
    }

    private fun showSignIn(timeoutMs: Long = SIGN_IN_FALLBACK_TIMEOUT_MS) {
        if ((uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
            browserFailedClosed || tearingDown || isFinishing || isDestroyed
        ) {
            return
        }
        window.insetsController?.hide(WindowInsets.Type.ime())
        geckoView.clearFocus()
        geckoView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        geckoView.visibility = View.VISIBLE
        reviewContainer.visibility = View.VISIBLE
        uiState = uiState.copy(
            syncStage = SyncStage.SIGNING_IN,
            statusText = getString(R.string.portal_sync_stage_signing_in),
            statusIsError = false,
            statusIsWarning = false,
        )
        scheduleSignInTimeout(timeoutMs)
    }

    private fun scheduleSignInTimeout(timeoutMs: Long) {
        signInTimeoutDeadlineMs = SystemClock.elapsedRealtime() + timeoutMs
        mainHandler.removeCallbacks(signInTimeout)
        mainHandler.postDelayed(signInTimeout, timeoutMs)
    }

    private fun capSignInTimeout(maxRemainingMs: Long) {
        if (uiState.syncStage != SyncStage.SIGNING_IN) return
        val cappedDeadline = SystemClock.elapsedRealtime() + maxRemainingMs
        if (signInTimeoutDeadlineMs <= 0L || cappedDeadline < signInTimeoutDeadlineMs) {
            scheduleSignInTimeout(maxRemainingMs)
        }
    }

    private fun clearSignInTimeout() {
        signInTimeoutDeadlineMs = 0L
        mainHandler.removeCallbacks(signInTimeout)
    }

    private fun revealPortalForManualEntry(
        clearVerification: Boolean,
        statusTextValue: String? = null,
    ) {
        diagnostics?.mark(SyncMark.MANUAL_ENTRY)
        cancelOcrJob()
        if (clearVerification) {
            verification = null
            secondarySignInStartedForSession = false
        }
        updateContentVisibility(false)
        if (statusTextValue != null &&
            uiState.syncStage == SyncStage.BROWSER &&
            !uiState.statusIsError &&
            !uiState.statusIsWarning
        ) {
            uiState = uiState.copy(statusText = statusTextValue)
        }
    }

    private fun onSignInTimedOut() {
        if (uiState.syncStage != SyncStage.SIGNING_IN) return
        ocrRejectedOrAbstained = true
        val statusOverride = when {
            uiState.secondaryAvailable || secondarySignInStartedForSession ->
                getString(R.string.portal_sync_secondary_fallback)
            uiState.autofillApplied -> getString(R.string.portal_sync_ocr_fallback)
            else -> null
        }
        revealPortalForManualEntry(
            clearVerification = secondarySignInStartedForSession || uiState.secondaryAvailable,
            statusTextValue = statusOverride,
        )
    }

    private fun showPortalManually() {
        if (uiState.syncStage != SyncStage.SIGNING_IN) return
        ocrRejectedOrAbstained = true
        revealPortalForManualEntry(clearVerification = true)
    }

    override fun onPause() {
        showPortalManually()
        super.onPause()
    }

    private fun updateContentVisibility(showReviewOrFailure: Boolean) {
        clearSignInTimeout()
        geckoView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        geckoView.visibility = if (showReviewOrFailure) View.GONE else View.VISIBLE
        reviewContainer.visibility = if (showReviewOrFailure) View.VISIBLE else View.GONE
        if (!showReviewOrFailure && uiState.syncStage == SyncStage.SIGNING_IN) {
            uiState = uiState.copy(
                syncStage = SyncStage.BROWSER,
                statusText = when {
                    uiState.statusIsError || uiState.statusIsWarning -> uiState.statusText
                    uiState.secondaryAvailable -> getString(R.string.portal_sync_secondary_fallback)
                    uiState.autofillApplied -> getString(R.string.portal_sync_autofill_ready)
                    else -> getString(R.string.portal_sync_waiting)
                },
            )
        }
    }

    private fun configureSessionDelegates(targetSession: GeckoSession, gen: Long) {
        fun isCurrentSession(s: GeckoSession): Boolean =
            s === session && sessionGeneration == gen && !browserFailedClosed &&
                !tearingDown && !isFinishing && !isDestroyed

        targetSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                if (session === this@PortalSyncActivity.session &&
                    sessionGeneration == gen &&
                    !tearingDown
                ) {
                    canGoBackInSession = canGoBack
                }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (!isCurrentSession(session)) {
                    return GeckoResult.deny()
                }
                val allowed = sessionTarget.isAllowedTopLevelLoad(
                    candidateUri = request.uri,
                    target = request.target,
                    isRedirect = request.isRedirect,
                    isDirectNavigation = request.isDirectNavigation,
                    consumedInitialLoad = consumedInitialLoad,
                )
                if (!allowed) {
                    failClosed(FailureReason.BLOCKED_NAVIGATION)
                    return GeckoResult.deny()
                }
                if (request.isRedirect) diagnostics?.mark(SyncMark.REDIRECT)
                consumedInitialLoad = true
                return GeckoResult.allow()
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (!isCurrentSession(session)) {
                    return GeckoResult.deny()
                }
                // Deny only the frame. The verified top-level page still owns the sync port.
                return if (sessionTarget.isAllowedSubframeLoad(request.uri)) {
                    GeckoResult.allow()
                } else {
                    GeckoResult.deny()
                }
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                if (isCurrentSession(session)) {
                    failClosed(FailureReason.BLOCKED_WINDOW)
                }
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                if (isCurrentSession(session)) {
                    diagnostics?.mark(SyncMark.loadError(error))
                    failClosed(PortalBridgePolicy.mapLoadError(error.code, error.category))
                }
                return GeckoResult.fromValue(null)
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (!isCurrentSession(session)) {
                    return
                }
                if (url != lastLocationUrl) {
                    lastLocationUrl = url
                    if (verifyingAccount || readingInProgress) {
                        clearReadState()
                        failClosed(FailureReason.REDIRECT_OR_NETWORK)
                        return
                    }
                    clearRosterUi()
                }
                if (!sessionTarget.isAllowedLocation(url, initialLocationReached)) {
                    failClosed(FailureReason.BLOCKED_NAVIGATION)
                    return
                }
                if (url != null && url != "about:blank") {
                    initialLocationReached = true
                }
            }
        }

        targetSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (!isCurrentSession(session)) return
                if (!extensionAttached || url == "about:blank") return
                diagnostics?.mark(SyncMark.PAGE_START)
                lastPageStartUrl = url
                if (!readingInProgress &&
                    !verifyingAccount &&
                    !uiState.saving &&
                    (uiState.syncStage == SyncStage.BROWSER || uiState.syncStage == SyncStage.SIGNING_IN)
                ) {
                    trustedStudentName = null
                    uiState = uiState.copy(
                        starting = false,
                        pageLoading = true,
                        pageProgress = 0,
                        autofillApplied = false,
                        secondaryAvailable = false,
                        roster = emptyList(),
                        portReady = false,
                        statusText = if (uiState.syncStage == SyncStage.BROWSER) {
                            getString(R.string.portal_sync_loading_page)
                        } else {
                            uiState.statusText
                        },
                        statusIsError = false,
                        statusIsWarning = false,
                    )
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (!isCurrentSession(session)) return
                if (!extensionAttached ||
                    !uiState.pageLoading ||
                    readingInProgress ||
                    verifyingAccount ||
                    uiState.saving ||
                    (uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN)
                ) {
                    return
                }
                val bounded = progress.coerceIn(0, 100)
                val text = if (bounded in 1..99) {
                    getString(R.string.portal_sync_loading_page_percent, bounded)
                } else {
                    getString(R.string.portal_sync_loading_page)
                }
                uiState = uiState.copy(
                    pageProgress = bounded,
                    statusText = if (uiState.syncStage == SyncStage.BROWSER) text else uiState.statusText,
                )
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (!isCurrentSession(session)) return
                if (extensionAttached && lastPageStartUrl != null) {
                    diagnostics?.mark(if (success) SyncMark.PAGE_READY else SyncMark.PAGE_FAILED)
                }
                if (!success) {
                    failClosed(FailureReason.PAGE_STOPPED)
                    return
                }
                val realLoadFinished = extensionAttached && (
                    initialLocationReached ||
                        lastPageStartUrl != null ||
                        (lastLocationUrl != null && lastLocationUrl != "about:blank")
                    )
                if (!realLoadFinished) return
                if ((uiState.syncStage != SyncStage.BROWSER && uiState.syncStage != SyncStage.SIGNING_IN) ||
                    readingInProgress ||
                    verifyingAccount ||
                    uiState.saving
                ) {
                    return
                }
                val waitingText = if (uiState.syncStage == SyncStage.BROWSER &&
                    uiState.roster.isEmpty() &&
                    !uiState.statusIsError &&
                    !uiState.statusIsWarning
                ) {
                    when {
                        ocrInProgress -> uiState.statusText
                        uiState.secondaryAvailable -> uiState.statusText.takeIf { it.isNotEmpty() }
                            ?: getString(R.string.portal_sync_secondary_fallback)
                        uiState.autofillApplied -> uiState.statusText.takeIf { it.isNotEmpty() }
                            ?: getString(R.string.portal_sync_autofill_ready)
                        else -> getString(R.string.portal_sync_waiting)
                    }
                } else {
                    uiState.statusText
                }
                uiState = uiState.copy(
                    starting = false,
                    pageLoading = false,
                    pageProgress = 100,
                    statusText = waitingText,
                )
                if (uiState.syncStage == SyncStage.SIGNING_IN &&
                    !ocrInProgress &&
                    !autofillSentForCurrentPort &&
                    !uiState.autofillApplied &&
                    !uiState.secondaryAvailable &&
                    uiState.roster.isEmpty()
                ) {
                    capSignInTimeout(SIGN_IN_SETTLED_UNRECOGNIZED_TIMEOUT_MS)
                }
            }
        }

        targetSession.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                if (isCurrentSession(session)) {
                    failClosed(FailureReason.BLOCKED_DOWNLOAD)
                }
            }

            override fun onCrash(session: GeckoSession) {
                if (isCurrentSession(session)) {
                    failClosed(FailureReason.SESSION_CRASHED)
                }
            }

            override fun onKill(session: GeckoSession) {
                if (isCurrentSession(session)) {
                    failClosed(FailureReason.SESSION_CRASHED)
                }
            }
        }

        targetSession.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                callback.reject()
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int> {
                return GeckoResult.fromValue(
                    GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                )
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                callback.reject()
            }
        }

        val handler = GeckoPromptHandler(this, ::revealRefresh)
        promptHandler = handler
        targetSession.promptDelegate = handler
    }

    private fun failClosed(reason: FailureReason, recoveryRes: Int = failureRecoveryRes(reason), source: JSONObject? = null) {
        verification = null
        if (browserFailedClosed) return
        browserFailedClosed = true
        clearReadState()
        if (sessionTargetActive) {
            sessionTargetActive = false
            sessionTarget.onSessionClosed()
        }
        clearExtensionChannel()
        val portToClose = activePort
        activePort = null
        portToClose?.disconnect()
        session?.let { s ->
            if (s.isOpen) s.stop()
        }
        if (uiState.saving) {
            retryAfterSeconds = maxOf(retryAfterSeconds, source?.optInt("retryAfter") ?: 0)
            deferredFailure = reason
            updateContentVisibility(showReviewOrFailure = true)
            uiState = uiState.copy(
                starting = false,
                pageLoading = false,
                portReady = false,
            )
            return
        }
        showFailureScreen(reason, recoveryRes, source)
    }

    private fun showFailureScreen(reason: FailureReason, recoveryRes: Int = failureRecoveryRes(reason), source: JSONObject? = null) {
        retryAfterSeconds = maxOf(retryAfterSeconds, source?.optInt("retryAfter") ?: 0)
        if (source != null) trace = RequestTrace.from(source) ?: trace
        // A verified semester awaiting local selection can still commit without another read.
        diagnostics?.mark(if (reason == FailureReason.SEMESTER_UNRESOLVED) SyncMark.SEMESTER_SELECTION else SyncMark.FAILED)
        if (reason != FailureReason.SEMESTER_UNRESOLVED) {
            val cause = deferredFailure?.takeIf {
                it == FailureReason.ACCESS_DENIED || it == FailureReason.RATE_LIMITED
            } ?: reason
            finishAttempt(SyncOutcome.failure(cause, source?.optInt("http") ?: 0), cause)
        }
        deferredFailure = null
        trustedStudentName = null
        updateContentVisibility(showReviewOrFailure = true)
        uiState = UiState(
            syncStage = SyncStage.FAILED,
            failedClosed = true,
            failureReason = reason,
            errorDetails = syncErrorDetails(
                reason, uiState.syncStage, uiState.currentCourseIndex, uiState.roster.size,
                source?.optString("code"), source?.optString("stage"), android.os.Build.VERSION.RELEASE, source?.optString("detail"),
            ),
            statusText = getString(failureStringRes(reason)),
            statusIsError = true,
            recoveryText = getString(recoveryRes),
        )
    }

    private fun clearRosterUi() {
        clearReadState()
        trustedStudentName = null
        autofillSentForCurrentPort = false
        autoReadStartedForCurrentPort = false
        val portToClose = activePort
        activePort = null
        portToClose?.disconnect()
        if (!browserFailedClosed &&
            uiState.syncStage != SyncStage.SIGNING_IN &&
            uiState.syncStage != SyncStage.SAVING &&
            uiState.syncStage != SyncStage.CANCELLED
        ) {
            uiState = uiState.copy(
                syncStage = SyncStage.BROWSER,
                autofillApplied = false,
                secondaryAvailable = false,
                roster = emptyList(),
                portReady = false,
                reading = false,
                progressCurrent = 0,
                progressTotal = 0,
                currentCourseIndex = 0,
                currentCourseCode = "",
                currentCourseName = "",
                currentFetchKind = "",
                progressText = "",
            )
        } else if (!browserFailedClosed && uiState.syncStage == SyncStage.SIGNING_IN) {
            uiState = uiState.copy(
                autofillApplied = false,
                secondaryAvailable = false,
                roster = emptyList(),
                portReady = false,
            )
        }
    }

    private fun clearExtensionChannel() {
        val portToClose = activePort
        activePort = null
        portToClose?.disconnect()
        val ext = registeredExtension ?: return
        registeredExtension = null
        session?.webExtensionController?.setMessageDelegate(
            ext,
            null,
            PortalBridgePolicy.NATIVE_APP_NAME,
        )
    }

    private fun teardownBrowserSession() {
        clearSignInTimeout()
        verification = null
        secondarySignInStartedForSession = false
        tearingDown = true
        sessionGeneration++
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        clearReadState()
        capturedAccount = null
        trustedStudentName = null
        autofillSentForCurrentPort = false
        autoReadStartedForCurrentPort = false
        ocrAttemptedForSession = false
        ocrRejectedOrAbstained = false
        secondarySignInStartedForSession = false
        cancelOcrJob()
        lastLocationUrl = null
        lastPageStartUrl = null
        extensionAttached = false
        if (sessionTargetActive) {
            sessionTargetActive = false
            sessionTarget.onSessionClosed()
        }
        clearExtensionChannel()
        promptHandler?.dismissActiveDialog()
        promptHandler = null
        if (::geckoView.isInitialized) {
            geckoView.releaseSession()
        }
        val activeSession = session
        session = null
        activeSession?.let { s ->
            s.navigationDelegate = null
            s.progressDelegate = null
            s.contentDelegate = null
            s.permissionDelegate = null
            s.promptDelegate = null
            if (s.isOpen) {
                s.stop()
                s.close()
            }
        }
        if (activeSession != null) {
            pendingClearData = runtime?.storageController?.clearData(
                StorageController.ClearFlags.COOKIES or
                    StorageController.ClearFlags.ALL_CACHES or
                    StorageController.ClearFlags.DOM_STORAGES or
                    StorageController.ClearFlags.AUTH_SESSIONS,
            )
        }
        tearingDown = false
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            runOnUiThread(action)
        }
    }

    private fun failureStringRes(reason: FailureReason): Int = when (reason) {
        FailureReason.NOT_PRIVATE_SESSION -> R.string.portal_fail_private_session
        FailureReason.EXTENSION_INSTALL_FAILED -> R.string.portal_fail_extension_install
        FailureReason.PRIVATE_PERMISSION_DENIED -> R.string.portal_fail_private_permission
        FailureReason.NOT_INCOGNITO_CONTEXT -> R.string.portal_fail_not_incognito_context
        FailureReason.UNTRUSTED_SENDER -> R.string.portal_fail_untrusted_sender
        FailureReason.UNEXPECTED_PAYLOAD -> R.string.portal_fail_unexpected_payload
        FailureReason.BLOCKED_NAVIGATION -> R.string.portal_fail_blocked_navigation
        FailureReason.BLOCKED_WINDOW -> R.string.portal_fail_blocked_window
        FailureReason.BLOCKED_DOWNLOAD -> R.string.portal_fail_blocked_download
        FailureReason.LOAD_ERROR -> R.string.portal_fail_load_error
        FailureReason.SECURITY_ERROR -> R.string.portal_fail_security_error
        FailureReason.OFFLINE -> R.string.portal_fail_offline
        FailureReason.PAGE_STOPPED -> R.string.portal_fail_page_stopped
        FailureReason.SESSION_CRASHED -> R.string.portal_fail_session_crashed
        FailureReason.ACCESS_DENIED -> R.string.portal_fail_access_denied
        FailureReason.RATE_LIMITED -> R.string.portal_fail_rate_limited
        FailureReason.REDIRECT_OR_NETWORK -> R.string.portal_fail_redirect_or_network
        FailureReason.VERIFICATION_REQUIRED -> R.string.portal_fail_verification_required
        FailureReason.ACCOUNT_MISMATCH -> R.string.portal_fail_account_mismatch
        FailureReason.ACCOUNT_UNCONFIRMED -> R.string.portal_fail_account_unconfirmed
        FailureReason.ACCOUNT_CHANGED -> R.string.portal_fail_account_changed
        FailureReason.ACCOUNT_UNAVAILABLE -> R.string.portal_fail_account_unavailable
        FailureReason.SEMESTER_UNRESOLVED -> R.string.portal_fail_semester_unresolved
        FailureReason.SEMESTER_CONFLICT -> R.string.portal_fail_semester_conflict
        FailureReason.TIMEOUT -> R.string.portal_fail_timeout
    }

    private fun failureRecoveryRes(reason: FailureReason): Int = when (reason) {
        FailureReason.NOT_PRIVATE_SESSION -> R.string.portal_recover_private_session
        FailureReason.EXTENSION_INSTALL_FAILED -> R.string.portal_recover_extension_install
        FailureReason.PRIVATE_PERMISSION_DENIED -> R.string.portal_recover_private_permission
        FailureReason.NOT_INCOGNITO_CONTEXT -> R.string.portal_recover_not_incognito_context
        FailureReason.UNTRUSTED_SENDER -> R.string.portal_recover_untrusted_sender
        FailureReason.UNEXPECTED_PAYLOAD -> R.string.portal_recover_unexpected_payload
        FailureReason.BLOCKED_NAVIGATION -> R.string.portal_recover_blocked_navigation
        FailureReason.BLOCKED_WINDOW -> R.string.portal_recover_blocked_window
        FailureReason.BLOCKED_DOWNLOAD -> R.string.portal_recover_blocked_download
        FailureReason.LOAD_ERROR -> R.string.portal_recover_load_error
        FailureReason.SECURITY_ERROR -> R.string.portal_recover_security_error
        FailureReason.OFFLINE -> R.string.portal_recover_offline
        FailureReason.PAGE_STOPPED -> R.string.portal_recover_page_stopped
        FailureReason.SESSION_CRASHED -> R.string.portal_recover_session_crashed
        FailureReason.ACCESS_DENIED -> R.string.portal_recover_access_denied
        FailureReason.RATE_LIMITED -> R.string.portal_recover_rate_limited
        FailureReason.REDIRECT_OR_NETWORK -> R.string.portal_recover_redirect_or_network
        FailureReason.VERIFICATION_REQUIRED -> R.string.portal_recover_verification_required
        FailureReason.ACCOUNT_MISMATCH -> R.string.portal_recover_account_mismatch
        FailureReason.ACCOUNT_UNCONFIRMED -> R.string.portal_recover_account_unconfirmed
        FailureReason.ACCOUNT_CHANGED -> R.string.portal_recover_account_changed
        FailureReason.ACCOUNT_UNAVAILABLE -> R.string.portal_recover_account_unavailable
        FailureReason.SEMESTER_UNRESOLVED -> R.string.portal_recover_semester_unresolved
        FailureReason.SEMESTER_CONFLICT -> R.string.portal_recover_semester_conflict
        FailureReason.TIMEOUT -> R.string.portal_recover_timeout
    }

    override fun onDestroy() {
        diagnostics?.mark(SyncMark.DESTROYED)
        finishAttempt(SyncOutcome.INTERRUPTED)
        backgroundSync.close(application)
        refresh?.cancel = null
        backCallback.remove()
        teardownBrowserSession()
        super.onDestroy()
    }

    internal fun currentRuntimeSettingsForTest(): GeckoRuntimeSettings? = runtime?.settings
    internal fun isPortReadyForTest(): Boolean = uiState.portReady
    internal fun currentStatusTextForTest(): String = uiState.statusText
    internal fun currentSyncStageForTest(): SyncStage = uiState.syncStage
    internal fun isGeckoViewVisibleForTest(): Boolean = geckoView.visibility == View.VISIBLE
    internal fun isStageOverlayVisibleForTest(): Boolean = reviewContainer.visibility == View.VISIBLE
    internal fun hasSavedVerificationForTest(): Boolean = verification != null
    internal fun showProgressForTest(stage: SyncStage, fetchKind: String = "") {
        require(stage == SyncStage.READING || stage == SyncStage.SAVING)
        uiState = uiState.copy(syncStage = stage, currentFetchKind = fetchKind)
    }

    internal fun triggerSignInForTest(timeoutMs: Long = SIGN_IN_FALLBACK_TIMEOUT_MS) {
        verification = SecondaryVerification("father", "1234")
        showSignIn(timeoutMs)
    }

    internal fun triggerOcrAttemptFallbackForTest(rejectedByPortal: Boolean = false) {
        ocrAttemptedForSession = true
        uiState = uiState.copy(autofillApplied = true)
        if (rejectedByPortal) {
            applyLoginFormRejectedFallback()
        } else {
            applyOcrRecognitionOutcome(recognized = null, fromPort = null)
        }
    }

    internal fun triggerSecurityCodeUnavailableForTest() {
        ocrAttemptedForSession = true
        uiState = uiState.copy(autofillApplied = true)
        applySecurityCodeUnavailableFallback()
    }

    internal fun triggerOcrRecognitionForTest(recognized: String?) {
        ocrAttemptedForSession = true
        uiState = uiState.copy(autofillApplied = true)
        applyOcrRecognitionOutcome(recognized = recognized, fromPort = null)
    }

    internal fun triggerSecondaryReadyForTest(clearVerification: Boolean = false) {
        if (clearVerification) verification = null
        handleSecondaryReadyState(fromPort = null, gen = sessionGeneration)
    }

    companion object {
        const val EXTRA_DARK = "dark"
        const val EXTRA_SYNCED_COUNT = "synced_count"
        const val EXTRA_SYNCED_SEMESTER = "synced_semester"
        const val EXTRA_SYNCED_PROFILE_ID = "synced_profile_id"
        private const val CLEAR_DATA_WAIT_TIMEOUT_MS = 8_000L
        private const val SIGN_IN_PAGE_LOAD_TIMEOUT_MS = 25_000L
        private const val SIGN_IN_SETTLED_UNRECOGNIZED_TIMEOUT_MS = 4_000L
        private const val SIGN_IN_FALLBACK_TIMEOUT_MS = 15_000L
        private const val SIGN_IN_OCR_SUBMIT_TIMEOUT_MS = 20_000L
        private const val OCR_RECOGNIZE_TIMEOUT_MS = 8_000L

        @Volatile
        private var sharedRuntime: GeckoRuntime? = null

        @Volatile
        private var pendingClearData: GeckoResult<Void>? = null

        // Prepare only the process runtime. A private session and portal navigation
        // still require the normal sync flow and account checks.
        @androidx.annotation.MainThread
        internal fun prewarmRuntime(context: Context) {
            if (sharedRuntime != null) return
            try {
                getOrCreateRuntime(context.applicationContext)
            } catch (_: RuntimeException) {
                // Keep the dashboard usable and leave initialization to sync.
                return
            }
        }

        private fun getOrCreateRuntime(context: Context): GeckoRuntime {
            sharedRuntime?.let { return it }
            return synchronized(this) {
                sharedRuntime ?: GeckoRuntime.create(
                    context,
                    GeckoRuntimeSettings.Builder()
                        .loginAutofillEnabled(false)
                        .consoleOutput(false)
                        .debugLogging(false)
                        .remoteDebuggingEnabled(false)
                        .aboutConfigEnabled(false)
                        .translationsOfferPopup(false)
                        .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY)
                        .build(),
                ).also { sharedRuntime = it }
            }
        }
    }
}


// Restrict reassurance to failures that originate before the semester write.
internal fun FailureReason?.recordsUnchanged() = when (this) {
    FailureReason.NOT_PRIVATE_SESSION, FailureReason.EXTENSION_INSTALL_FAILED,
    FailureReason.PRIVATE_PERMISSION_DENIED, FailureReason.VERIFICATION_REQUIRED,
    FailureReason.ACCOUNT_UNCONFIRMED, FailureReason.ACCOUNT_MISMATCH -> true
    else -> false
}
