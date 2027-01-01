package dev.msritian.ui

import dev.msritian.diagnostics.AppLogs
import dev.msritian.diagnostics.AppEvent

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.msritian.R
import dev.msritian.resources.ArchiveEnrollment
import dev.msritian.updates.UpdateModel
import dev.msritian.updates.UpdateState
import dev.msritian.data.*
import dev.msritian.portal.PillStage
import dev.msritian.portal.RefreshHandle
import dev.msritian.portal.PortalRefreshActivity
import dev.msritian.portal.PortalSyncActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.checkSystemNotificationStatus
import dev.msritian.reminders.openNotificationSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZonedDateTime

@Composable
private fun rememberDashboardClock(syncWait: Int?): ZonedDateTime {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(ZonedDateTime.now(PortalSyncEnvironment.clock()), lifecycle, syncWait) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val clock = PortalSyncEnvironment.clock()
                value = ZonedDateTime.now(clock)
                val nextMinute = 60_000L - Math.floorMod(clock.millis(), 60_000L)
                val cooldown = syncWait?.takeIf { it > 0 }?.times(1_000L)
                delay(minOf(nextMinute, cooldown ?: nextMinute))
            }
        }
    }
    return now
}

internal fun homeGreetingTitle(active: Profile?, accountId: String?, profiles: List<Profile> = emptyList()): String? {
    val name = syncedStudentName(accountId, active, profiles)
    return name?.takeWhile { !it.isWhitespace() }
}

data class PlannerTapRequest(
    val token: Long,
    val profileId: String?,
    val itemId: String?,
    val openAddForm: Boolean = false,
)

data class HomeTapRequest(
    val token: Long,
    val date: LocalDate?,
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dashboard(
    model: DashboardModel,
    systemBars: (Boolean) -> Unit,
    onSecureWindowChanged: (Boolean) -> Unit = {},
    plannerTapRequest: PlannerTapRequest? = null,
    onConsumePlannerTap: () -> Unit = {},
    homeTapRequest: HomeTapRequest? = null,
    onConsumeHomeTap: () -> Unit = {},
) {
    val updates = viewModel<UpdateModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val earlyAppearance by model.appearance.collectAsStateWithLifecycle()
    val earlyAccent by model.accent.collectAsStateWithLifecycle()
    val semesterHistory by model.semesterHistory.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val timetableError by model.timetableError.collectAsStateWithLifecycle()
    val dark = resolveDarkTheme(
        if (state.loaded) state.appearance else earlyAppearance,
        isSystemInDarkTheme(),
    )
    val accent = if (state.loaded) state.accent else earlyAccent
    LaunchedEffect(dark) { systemBars(dark) }

    val context = LocalContext.current
    LaunchedEffect(error, timetableError, state.loadError, state.accountLoadError, updates.state is UpdateState.Failure) {
        if (error != null) AppLogs.event(context, AppEvent.DASHBOARD_ERROR)
        if (timetableError != null) AppLogs.event(context, AppEvent.TIMETABLE_ERROR)
        if (state.loadError) AppLogs.event(context, AppEvent.RECORDS_LOAD_ERROR)
        if (state.accountLoadError) AppLogs.event(context, AppEvent.ACCOUNT_LOAD_ERROR)
        if (updates.state is UpdateState.Failure) AppLogs.event(context, AppEvent.UPDATE_ERROR)
    }
    var profileSyncWait by remember(state.account?.id) { mutableStateOf<Int?>(null) }
    val dashboardClock = rememberDashboardClock(profileSyncWait)
    val currentDate = dashboardClock.toLocalDate()
    val lifecycleOwner = LocalLifecycleOwner.current
    if (!state.accountLoaded || state.accountLoadError) {
        DisposableEffect(context, model) {
            val unlock = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_USER_PRESENT) model.reloadAccount()
                }
            }
            // SystemUI can have a separate UID. Keep this filter limited to protected USER_PRESENT.
            androidx.core.content.ContextCompat.registerReceiver(
                context, unlock, android.content.IntentFilter(Intent.ACTION_USER_PRESENT),
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
            )
            onDispose { context.unregisterReceiver(unlock) }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                model.reloadAccount()
                model.refreshReminderState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var academicsSection by rememberSaveable { mutableStateOf(AcademicsSection.COURSES) }
    val attendancePrefs = remember(context) {
        context.getSharedPreferences("home_display", Context.MODE_PRIVATE)
    }
    var marksMethod by remember(attendancePrefs) {
        val saved = attendancePrefs.getString("marks_method", null)
        mutableStateOf(marksMethodChoices.firstOrNull { it.name == saved })
    }
    var attendanceTarget by remember(attendancePrefs, state.account?.id) {
        mutableIntStateOf(attendancePrefs.getInt("attendance_target", 85).coerceIn(attendanceTargetRange))
    }
    var coursesFilter by rememberSaveable { mutableStateOf(CoursesFilter.ALL) }
    var resourcePage by rememberSaveable(state.account?.id, state.profile?.id) { mutableStateOf<ResourceDestination?>(null) }
    var selectedCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var timetableEditorRequest by remember { mutableStateOf<TimetableEditorRequest?>(null) }
    var showAccountSetup by rememberSaveable { mutableStateOf(false) }
    var editingPortalAccount by rememberSaveable { mutableStateOf(false) }
    var showSemesterSwitcher by rememberSaveable { mutableStateOf(false) }
    var requestedHomeDate by remember { mutableStateOf<Pair<Long, LocalDate>?>(null) }

    val active = state.profile
    // Consume eligibility at presentation. The visible invitation never survives a restart.
    var showOffer by remember(state.account?.id) { mutableStateOf(false) }
    var tourStep by remember(state.account?.id) { mutableStateOf<QuickTourStep?>(null) }
    val batchKey = "lab_batch_${active?.id}"
    var labBatch by remember(batchKey, state.account?.id) { mutableStateOf(attendancePrefs.getString(batchKey, null)) }
    var predictorOpen by rememberSaveable(active?.id, state.account?.id) { mutableStateOf(false) }
    var settingsOpen by rememberSaveable(state.account?.id) { mutableStateOf(false) }
    // Keep the underlying page offsets while a detail or account editor replaces the page.
    val academicsScrolls = key(active?.id, state.account?.id) {
        AcademicsSection.entries.associateWith { section -> key(section) { rememberScrollState() } }
    }
    val profileScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val settingsScroll = key(state.account?.id) { rememberScrollState() }
    val plannerEmptyMotion = remember(active?.id) { PlannerEmptyMotion() }
    var plannerView by rememberSaveable(active?.id) { mutableStateOf(PlannerView.AGENDA) }
    val plannerScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val archiveScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val navigationScope = rememberCoroutineScope()
    val academicsScrollReset = remember(navigationScope, academicsScrolls) { SectionScrollReset(navigationScope) }
    val plannerScrollReset = remember(navigationScope, plannerScroll) { SectionScrollReset(navigationScope) }
    val settingsScrollReset = remember(navigationScope, settingsScroll) { SectionScrollReset(navigationScope) }
    DisposableEffect(academicsScrollReset, plannerScrollReset, settingsScrollReset) {
        onDispose {
            academicsScrollReset.cancel()
            plannerScrollReset.cancel()
            settingsScrollReset.cancel()
        }
    }
    fun changeAcademicsSection(next: AcademicsSection) {
        switchSection(
            current = academicsSection,
            next = next,
            update = { academicsSection = it },
            resetScroll = academicsScrollReset,
            scrollToTop = { academicsScrolls.getValue(next).scrollTo(0) },
        )
    }
    fun changePlannerView(next: PlannerView) {
        switchSection(
            current = plannerView,
            next = next,
            update = { plannerView = it },
            resetScroll = plannerScrollReset,
            shouldReset = { from, to -> from != PlannerView.ARCHIVE && to != PlannerView.ARCHIVE },
            scrollToTop = { plannerScroll.scrollTo(0) },
        )
    }
    fun openSettings() {
        switchSection(
            current = settingsOpen,
            next = true,
            update = { settingsOpen = it },
            resetScroll = settingsScrollReset,
            scrollToTop = { settingsScroll.scrollTo(0) },
        )
    }
    val planSaving by model.planSaving.collectAsStateWithLifecycle()
    val inArchive = tab == Tab.PLANNER && plannerView == PlannerView.ARCHIVE
    val archiveIds = remember(state.plans, inArchive) {
        if (inArchive) state.plans.filter { planDestination(it) == PlannerView.ARCHIVE }.map { it.id }.reversed()
        else emptyList()
    }
    var selected by rememberSaveable(active?.id, inArchive) { mutableStateOf(emptyList<String>()) }
    val selection = remember(selected, active?.id, inArchive) { ArchiveSelection(selected) { selected = it } }
    var confirming by remember(selection) { mutableStateOf(false) }
    var restored by remember(active?.id, tab, plannerView) { mutableStateOf<String?>(null) }
    val showRestored = restored != null && tab == Tab.PLANNER &&
        plannerView != PlannerView.WEEK && selected.isEmpty()
    LaunchedEffect(archiveIds, state.loaded) {
        if (state.loaded) selected = selected.intersect(archiveIds.toSet()).toList()
    }
    LaunchedEffect(restored, showRestored) {
        if (showRestored) {
            delay(2500)
            restored = null
        }
    }
    val archiveScope = rememberCoroutineScope()
    val archiveBusy = busy || planSaving || selection.deleting
    LaunchedEffect(planSaving, error, selection) {
        if (!planSaving && error != null && selection.deleting) {
            selection.exitTime = 0f
            selection.deleting = false
        }
    }
    var addingPlan by rememberSaveable(active?.id) { mutableStateOf(false) }
    LaunchedEffect(tab) {
        if (tab != Tab.ACADEMICS) {
            academicsScrollReset.cancel()
            resourcePage = null
            selectedCourseId = null
            predictorOpen = false
        }
        if (tab != Tab.PROFILE) {
            settingsScrollReset.cancel()
            settingsOpen = false
        }
        if (tab != Tab.PLANNER) {
            plannerScrollReset.cancel()
            addingPlan = false
            plannerView = PlannerView.AGENDA
        }
    }

    LaunchedEffect(state.accountLoaded, state.account?.id) {
        if (state.accountLoaded && state.account == null) {
            timetableEditorRequest = null
            model.clearTimetableError()
            selectedCourseId = null
            focusedPlanId = null
            coursesFilter = CoursesFilter.ALL
            academicsSection = AcademicsSection.COURSES
            showSemesterSwitcher = false
            tab = Tab.HOME
        }
    }

    LaunchedEffect(plannerTapRequest, state.loaded, state.accountLoaded, state.account?.id, state.profile?.id) {
        val request = plannerTapRequest ?: return@LaunchedEffect
        if (!state.loaded || !state.accountLoaded) return@LaunchedEffect
        onConsumePlannerTap()
        val account = state.account
        if (account == null || state.accountLoadError) return@LaunchedEffect
        val reqProfileId = request.profileId
        if (reqProfileId != null && !Profile(reqProfileId, "", 1).belongsToAccount(account.id)) {
            return@LaunchedEffect
        }
        if (reqProfileId != null && state.profile?.id != reqProfileId &&
            state.profiles.any { it.id == reqProfileId && it.belongsToAccount(account.id) }
        ) {
            model.chooseProfile(reqProfileId)
        }
        showAccountSetup = false
        editingPortalAccount = false
        timetableEditorRequest = null
        selectedCourseId = null
        showSemesterSwitcher = false
        settingsOpen = false
        predictorOpen = false
        model.clearError()
        model.clearTimetableError()
        if (request.openAddForm || request.itemId == null) {
            plannerView = PlannerView.AGENDA
        }
        focusedPlanId = request.itemId
        addingPlan = request.openAddForm
        tab = Tab.PLANNER
    }

    LaunchedEffect(homeTapRequest, state.loaded, state.accountLoaded, state.account?.id, state.accountLoadError) {
        val request = homeTapRequest ?: return@LaunchedEffect
        if (!state.loaded || !state.accountLoaded) return@LaunchedEffect
        onConsumeHomeTap()
        showAccountSetup = false
        editingPortalAccount = false
        timetableEditorRequest = null
        selectedCourseId = null
        focusedPlanId = null
        showSemesterSwitcher = false
        settingsOpen = false
        predictorOpen = false
        model.clearError()
        model.clearTimetableError()
        tab = Tab.HOME
        if (request.date != null && state.account != null && !state.accountLoadError) {
            requestedHomeDate = request.token to request.date
        }
    }

    LaunchedEffect(state.account?.id, active?.id) {
        selectedCourseId = null
    }

    LaunchedEffect(state.courses) {
        val currentId = selectedCourseId
        if (currentId != null && state.courses.none { it.course.id == currentId }) {
            selectedCourseId = null
        }
    }

    val showFreshOnboarding = state.loaded &&
        state.accountLoaded &&
        state.account == null &&
        !state.accountLoadError

    val accountScreenMode = when {
        editingPortalAccount -> OnboardingMode.EDIT
        showAccountSetup -> OnboardingMode.SETUP
        showFreshOnboarding -> OnboardingMode.FRESH_INSTALL
        else -> null
    }

    val savedResources = key(state.account?.id) { rememberSavedResourcesUi() }
    val savedOpen = tab == Tab.ACADEMICS && academicsSection == AcademicsSection.RESOURCES &&
        resourcePage == ResourceDestination.SAVED
    LaunchedEffect(savedOpen) {
        if (!savedOpen) {
            savedResources.selected = emptyList()
            savedResources.confirmation = emptySet()
        }
    }

    val destination = when (tab) {
        Tab.PLANNER -> if (inArchive) "archive" else null
        Tab.ACADEMICS -> when {
            academicsSection == AcademicsSection.RESOURCES -> resourcePage?.name
            predictorOpen && state.courses.isNotEmpty() -> "predictor"
            else -> state.courses.firstOrNull { it.course.id == selectedCourseId }?.course?.id
        }
        Tab.PROFILE -> if (settingsOpen) "settings" else null
        else -> null
    }
    val pageMotion = key(tab, active?.id, state.account?.id) {
        rememberPageMotion(
            destination,
            enabled = accountScreenMode == null,
            awaitInitialLayout = tab == Tab.ACADEMICS,
            intercept = when {
                savedOpen && savedResources.selected.isNotEmpty() -> { { savedResources.selected = emptyList() } }
                inArchive && (selection.deleting || selected.isNotEmpty()) -> {
                    { if (!selection.deleting) selection.update(emptyList()) }
                }
                else -> null
            },
        ) {
            when (tab) {
                Tab.ACADEMICS -> { selectedCourseId = null; predictorOpen = false; resourcePage = null }
                Tab.PROFILE -> settingsOpen = false
                Tab.PLANNER -> plannerView = PlannerView.AGENDA
                Tab.HOME -> Unit
            }
        }
    }
    val secureWindow = accountScreenMode != null
    DisposableEffect(secureWindow) {
        onSecureWindowChanged(secureWindow)
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose { onSecureWindowChanged(false) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        model.onNotificationPermissionResult(granted)
    }

    fun handleToggleReminders(enabled: Boolean) {
        if (!enabled) {
            model.dismissReminderDeniedHint()
            model.setPlannerRemindersEnabled(false)
            return
        }
        if (state.account == null) return
        val status = checkSystemNotificationStatus(context)
        when {
            status.canPost -> model.setPlannerRemindersEnabled(true)
            android.os.Build.VERSION.SDK_INT >= 33 && !status.permissionGranted -> {
                val shouldShowRationale = context.findActivity()
                    ?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
                if (!state.plannerReminders.permissionRequested || shouldShowRationale) {
                    model.markNotificationPermissionRequested()
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    model.markReminderPermissionBlockedHint()
                }
            }
            else -> model.setPlannerRemindersEnabled(true)
        }
    }

    fun handleOpenNotificationSettings() {
        model.prepareOpenNotificationSettings()
        openNotificationSettings(context)
    }

    val syncScope = rememberCoroutineScope()
    var pendingWindow by remember { mutableStateOf<Long?>(null) }
    var launchingSync by rememberSaveable { mutableStateOf(false) }
    val profileAccount = state.account?.id?.takeIf {
        tab == Tab.PROFILE && state.lastSyncAt != null && active?.belongsToAccount(it) == true &&
            !state.loadError && !state.accountLoadError
    }
    var refresh by model.refresh
    val profileSyncing = launchingSync || refresh != null
    LaunchedEffect(profileAccount, state.lastSyncAt, profileSyncing, dashboardClock) {
        profileSyncWait = if (profileAccount != null && !profileSyncing) {
            try {
                model.remainingSyncWait(profileAccount, freshLogin = false)
            } catch (_: java.io.IOException) {
                null
            }
        } else null
    }
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    DisposableEffect(refresh, dispatcher) {
        val handle = refresh
        if (handle != null && dispatcher != null) handle.dashboardBack = dispatcher::onBackPressed
        onDispose { handle?.dashboardBack = null }
    }
    val feedback = rememberActionHaptics()
    var cooldownToast by remember { mutableStateOf<Toast?>(null) }
    val syncLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        model.cancelPendingLogin()
        model.reloadAccount()
        launchingSync = false
        showAccountSetup = false
        editingPortalAccount = false
        val handle = refresh
        if (handle != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                handle.completion.success(feedback) { handle.stage = PillStage.UPDATED }
            } else refresh = null
        } else if (result.resultCode == Activity.RESULT_OK) {
            feedback.trigger(ActionHapticKind.SYNC_SUCCESS)
            timetableEditorRequest = null
            model.clearTimetableError()
            selectedCourseId = null
            tab = Tab.HOME
        }
    }

    fun launchPortalSync(accountId: String, inApp: Boolean = false, foregroundWindow: Long? = null, freshLogin: Boolean = false) {
        if (launchingSync) return
        pendingWindow = null
        launchingSync = true
        syncScope.launch {
            var launched = false
            try {
                if (foregroundWindow != null) {
                    val success = state.lastSyncAt ?: return@launch
                    if (!ForegroundSyncWindow.eligible(context, accountId, PortalSyncEnvironment.clock().millis())) return@launch
                    if (!model.claimForegroundSync(accountId, foregroundWindow, success)) return@launch
                }
                val wait = model.remainingSyncWait(accountId, freshLogin)
                if (foregroundWindow != null && (
                    lifecycleOwner.lifecycle.currentState != Lifecycle.State.RESUMED ||
                        !ForegroundSyncWindow.eligible(context, accountId, PortalSyncEnvironment.clock().millis()) ||
                        state.account?.id != accountId || busy ||
                        ForegroundSyncWindow.current(PortalSyncEnvironment.clock()) != foregroundWindow
                    )
                ) return@launch
                if (wait > 0) {
                    AppLogs.event(context, AppEvent.SYNC_COOLDOWN, wait * 1000L)
                    cooldownToast?.cancel()
                    cooldownToast = Toast.makeText(
                        context, dev.msritian.portal.cooldownText(context, accountId, wait),
                        Toast.LENGTH_SHORT,
                    ).also { it.show() }
                    editingPortalAccount = false
                    showAccountSetup = false
                    return@launch
                }
                model.clearError()
                val target = if (inApp) PortalRefreshActivity::class.java else PortalSyncActivity::class.java
                refresh = if (inApp) RefreshHandle() else null
                syncLauncher.launch(Intent(context, target)
                    .putExtra("automatic_sync", foregroundWindow != null)
                    .apply { refresh?.let { putExtras(android.os.Bundle().apply { putBinder(RefreshHandle.KEY, it) }) } }
                    .putExtra(PortalSyncActivity.EXTRA_DARK, dark))
                launched = true
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AppLogs.event(context, AppEvent.SYNC_LAUNCH_ERROR)
                Toast.makeText(context, R.string.sync_start_failed, Toast.LENGTH_SHORT).show()
            } finally {
                if (!launched) {
                    model.cancelPendingLogin()
                    refresh = null
                    launchingSync = false
                }
            }
        }
    }

    fun requestSync(foregroundWindow: Long? = null) {
        if (busy) return
        val account = state.account
        if (account == null) {
            model.clearError()
            if (state.accountLoadError || !state.accountLoaded) model.reloadAccount()
            else showAccountSetup = true
            return
        }
        if (launchingSync) return
        val inApp = state.lastSyncAt != null && active != null
        launchPortalSync(account.id, inApp, foregroundWindow)
    }

    // A start is an opportunity, not a timer. Ignore returns from our own sync activity.
    DisposableEffect(lifecycleOwner, model) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!launchingSync && refresh == null && updates.state == UpdateState.Idle) {
                    pendingWindow = ForegroundSyncWindow.current(PortalSyncEnvironment.clock())
                }
                Lifecycle.Event.ON_STOP -> pendingWindow = null
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val resumed by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(pendingWindow, resumed, state.loaded, state.accountLoaded, active?.id, state.lastSyncAt) {
        val window = pendingWindow ?: return@LaunchedEffect
        if (resumed != Lifecycle.State.RESUMED || !state.loaded || !state.accountLoaded) return@LaunchedEffect
        // Account and Room profile arrive on separate flows during cold start.
        if (state.account != null && (active == null || state.lastSyncAt == null)) return@LaunchedEffect
        pendingWindow = null
        val account = state.account ?: return@LaunchedEffect
        val success = state.lastSyncAt ?: return@LaunchedEffect
        if (success < window && active?.belongsToAccount(account.id) == true &&
            !state.loadError && !state.accountLoadError && accountScreenMode == null &&
            !busy && !launchingSync && refresh == null && tourStep == null && !showOffer
        ) requestSync(foregroundWindow = window)
    }

    BackHandler(
        accountScreenMode == null &&
            tab != Tab.HOME &&
            destination == null,
    ) {
        tab = Tab.HOME
    }

    fun showTourStep(step: QuickTourStep) {
        selectedCourseId = null
        predictorOpen = false
        settingsOpen = step >= QuickTourStep.SYNC
        tourStep = step
        tab = when (step) {
            QuickTourStep.HOME -> Tab.HOME
            QuickTourStep.ATTENDANCE, QuickTourStep.MARKS, QuickTourStep.GPA, QuickTourStep.RESOURCES -> Tab.ACADEMICS
            QuickTourStep.ADD, QuickTourStep.SWIPE, QuickTourStep.ARCHIVE, QuickTourStep.BELL -> Tab.PLANNER
            else -> Tab.PROFILE
        }
        if (step == QuickTourStep.ATTENDANCE) academicsSection = AcademicsSection.COURSES
        if (step == QuickTourStep.GPA || step == QuickTourStep.MARKS) academicsSection = AcademicsSection.MARKS
        if (step == QuickTourStep.RESOURCES) academicsSection = AcademicsSection.RESOURCES
        if (step == QuickTourStep.ADD) plannerView = PlannerView.AGENDA
    }

    @Composable
    fun DashboardBody() {
        val dashboardAccountId = state.account?.id
        val dashboardProfileId = active?.id
        val resourceSelection = rememberResourceSelection(active, dashboardAccountId)
        val resourceLibrary = if (tab == Tab.ACADEMICS && academicsSection == AcademicsSection.RESOURCES) {
            key(dashboardAccountId) { rememberLibrarySession() }
        } else null
        val backdrop = rememberGraphicsLayer()
        val handle = refresh
        val syncStage = handle?.stage
        val home = key(dashboardProfileId, dashboardAccountId, currentDate, tourStep) {
            rememberHomePage(tab, state.accountLoadError, state.loadError, tourStep != null, requestedHomeDate != null)
        }
        val homeScroll = home.scroll
        val dockMotion = remember { DockMotion() }
        val preparing = key(dashboardProfileId, dashboardAccountId) {
            rememberAcademicPreview(tab, academicsSection, destination, tourStep != null,
                state.loadError || state.accountLoadError || accountScreenMode != null,
                academicsScrolls.getValue(academicsSection), state.courses.isNotEmpty(), dockMotion)
        }
        val detailList = key(preparing ?: destination, dashboardProfileId, dashboardAccountId) {
            androidx.compose.foundation.lazy.rememberLazyListState()
        }
        var greetingBottom by remember(homeScroll) { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
        val controls = remember(tab, destination, dashboardProfileId, dashboardAccountId, tourStep) { PageControls() }
        val courseScroll = key(destination, dashboardProfileId, dashboardAccountId) { rememberScrollState() }
        LaunchedEffect(handle, syncStage) {
            if (syncStage == PillStage.UPDATED) {
                delay(900)
                if (refresh === handle) refresh = null
            }
        }
        val editorRequest = timetableEditorRequest
        if (editorRequest != null && active != null) {
            val timetableSaving by model.timetableSaving.collectAsStateWithLifecycle()
            TimetableEditorSheet(
                request = editorRequest,
                profileId = active.id,
                courses = state.courses.map { it.course },
                existingEntries = state.timetable,
                busy = timetableSaving,
                storeError = timetableError,
                onClearError = model::clearTimetableError,
                onDismiss = {
                    model.clearTimetableError()
                    timetableEditorRequest = null
                },
                onSave = { entry ->
                    model.saveTimetableEntry(active.id, entry) {
                        timetableEditorRequest = null
                    }
                },
                onDelete = { entryId ->
                    model.deleteTimetableEntry(active.id, entryId) {
                        timetableEditorRequest = null
                    }
                },
            )
        }

        if (showSemesterSwitcher && semesterHistory.isNotEmpty() && state.account != null) {
            SemesterSwitcherSheet(
                semesterHistory = semesterHistory,
                busy = busy,
                onSwitchSemester = { id -> model.switchSemester(id) },
                onDismiss = { showSemesterSwitcher = false },
            )
        }

        val credits = if (tab == Tab.ACADEMICS && academicsSection == AcademicsSection.MARKS &&
            tourStep == null && !state.loadError) {
            state.courses.firstOrNull()?.course?.profileId?.let { dev.msritian.credits.rememberCreditsView(it) }
        } else null
        val stage = remember(tourStep) { tourStep?.let(::TourStage) }
        val tourScroll = if (stage != null) key(stage, stage.entering && !stage.tool) { rememberScrollState() } else null
        val preview = if (stage == null) state else remember(state.appearance, state.accent, currentDate) {
            tourDashboard(state.appearance, state.accent, currentDate)
        }
        val profileOwnsDock = tab == Tab.PROFILE && stage == null
        val profileBackdrop = rememberGraphicsLayer()
        var profileDockHeight by remember { mutableIntStateOf(0) }
        fun selectDockTab(nextTab: Tab) {
            model.clearError()
            if (tab == Tab.ACADEMICS && nextTab != tab) {
                selectedCourseId = null
                predictorOpen = false
                resourcePage = null
            }
            if (nextTab == tab && tab != Tab.PLANNER && destination != null) pageMotion.back()
            tab = nextTab
        }
        val guide: @Composable () -> Unit = {
            if (stage != null) QuickTourCard(
                step = stage.step, stage = stage, backdrop = if (stage.tool && !stage.entering) null else backdrop,
                onDismiss = { tourStep = null },
                onContinue = {
                    val next = QuickTourStep.entries.getOrNull(stage.step.ordinal + 1)
                    if (next == null) {
                        settingsOpen = false
                        tab = Tab.HOME
                        tourStep = null
                    } else showTourStep(next)
                },
            )
        }
        CompositionLocalProvider(LocalPageControls provides controls,
            LocalHeaderSyncActive provides (syncStage != null),
            LocalActionHaptics provides feedback, LocalTour provides stage, LocalSheetGuide provides guide) {
        val searchDestination = tab == Tab.ACADEMICS && academicsSection == AcademicsSection.RESOURCES &&
            resourcePage in listOf(ResourceDestination.SYLLABUS, ResourceDestination.PAPERS)
        val showResourceSearch = searchDestination && remember(resourcePage, resourceSelection.value) {
            resourcePage?.let { resourceSelection.value.canBrowse(it) } == true
        }
        var resourceQuery by rememberSaveable(resourcePage, resourceSelection.value, dashboardAccountId, dashboardProfileId) { mutableStateOf("") }
        val savedPending by savedResources.removals.state.collectAsStateWithLifecycle()
        val selectedSaved = savedResources.selected
        val savedArchiveSelection = remember(selectedSaved) {
            ArchiveSelection(selectedSaved) { savedResources.selected = it }
        }
        val themeWipe = rememberThemeWipe(
            settingsOpen && stage == null && tab == Tab.PROFILE, dark,
            shortcutBounds = { controls.rightBounds }, save = model::chooseAppearance,
        )
        Scaffold(
            modifier = themeWipe.modifier,
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                if (savedOpen && savedPending.pending.isNotEmpty() && !savedPending.retrying) {
                    val count = savedPending.pending.size
                    GlassActionNotice(backdrop, if (count == 1) "PDF removed" else "$count files removed", "Undo", savedResources::undo)
                }
                if (showRestored) restored?.let { id ->
                    RestoredNotice(backdrop) {
                        restored = null
                        plannerView = PlannerView.AGENDA
                        focusedPlanId = id
                    }
                }
                if (!showRestored && tab == Tab.PLANNER && preview.profile != null && !state.loadError && plannerView != PlannerView.ARCHIVE) {
                    PlannerGlassAddButton(backdrop, plannerView, showEmptyHint = stage == null &&
                        plannerView == PlannerView.AGENDA && state.plans.none { planDestination(it) == PlannerView.AGENDA }) {
                        if (stage != null) return@PlannerGlassAddButton
                        if (plannerView == PlannerView.WEEK) {
                            model.clearTimetableError()
                            timetableEditorRequest = TimetableEditorRequest.Add(currentDate.dayOfWeek.value)
                        } else {
                            model.clearError()
                            addingPlan = true
                        }
                    }
                }
            },
            bottomBar = {
                if (profileOwnsDock) {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
                } else if (searchDestination && !showResourceSearch) {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
                } else if (showResourceSearch) {
                    Box(Modifier.fillMaxWidth().graphicsLayer {
                        val progress = pageMotion.progress
                        translationX = size.width * progress
                        scaleX = 1f - .1f * progress
                        scaleY = scaleX
                        alpha = 1f - progress
                    }) {
                        ResourceSearchDock(backdrop, resourceQuery, { resourceQuery = it },
                            if (resourcePage == ResourceDestination.PAPERS) "Search question papers" else "Search courses")
                    }
                } else if (savedOpen && selectedSaved.isEmpty()) {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
                } else if (tab == Tab.PROFILE && settingsOpen) {
                    Spacer(Modifier.height(0.dp))
                } else if (savedOpen && selectedSaved.isNotEmpty()) {
                    ArchiveBar(backdrop, savedArchiveSelection, savedResources.available, busy = false,
                        tagPrefix = "saved_pdf") { savedResources.confirmation = selectedSaved.toSet() }
                } else if (inArchive && selected.isNotEmpty()) {
                    ArchiveBar(backdrop, selection, archiveIds, archiveBusy, countedDelete = true) {
                        confirming = true
                    }
                } else TabBar(tab, backdrop, motion = dockMotion, onSelect = ::selectDockTab)
            },
        ) { insets ->
            val topInset = insets.calculateTopPadding()
            val topClearance = topInset + headerHeight()
            val topPx = with(LocalDensity.current) { topInset.toPx() }
            val range = with(LocalDensity.current) { 36.dp.toPx() }
            @Composable
            fun PageScrollBody(pageTab: Tab, detail: CourseSnapshot?, showingPredictor: Boolean, showingSettings: Boolean, showingArchive: Boolean) {
                val visiblePlannerView = if (inArchive && !showingArchive) PlannerView.AGENDA else plannerView
                key(pageTab, detail?.course?.id, dashboardProfileId, dashboardAccountId, showingSettings, showingPredictor) {
                    val scroll = when {
                        tourScroll != null -> tourScroll
                        pageTab == Tab.ACADEMICS && detail == null && !showingPredictor ->
                            academicsScrolls.getValue(academicsSection)
                        pageTab == Tab.HOME -> homeScroll
                        showingSettings -> settingsScroll
                        pageTab == Tab.PROFILE -> profileScroll
                        pageTab == Tab.PLANNER -> if (showingArchive) archiveScroll else plannerScroll
                        else -> courseScroll
                    }
                    // Sync floats over Home without changing the greeting or calendar layout.
                    val inlineGreeting = pageTab == Tab.HOME && !state.loadError &&
                        !state.accountLoadError && !(active != null && semesterHistory.size > 1)
                    val swipe = when {
                        pageTab == Tab.ACADEMICS && detail == null && !showingPredictor -> Modifier.sectionSwipe { next ->
                            val sections = AcademicsSection.entries
                            val index = academicsSection.ordinal + if (next) 1 else -1
                            changeAcademicsSection(sections[index.coerceIn(sections.indices)])
                        }
                        pageTab == Tab.PLANNER && visiblePlannerView != PlannerView.ARCHIVE -> Modifier.sectionSwipe { next ->
                            changePlannerView(if (next) PlannerView.WEEK else PlannerView.AGENDA)
                        }
                        else -> Modifier
                    }
                    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }
                    if (stage != null) SettleTour(stage, scroll)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(swipe)
                            .imePadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .then(if (stage == null) Modifier else Modifier.onGloballyPositioned {
                                stage.viewport = it.screenRect()
                            })
                            .verticalScroll(scroll)
                            .padding(top = when {
                                inlineGreeting -> topInset
                                detail != null -> topInset + headerHeight(withSubtitle = true)
                                else -> topClearance
                            })
                            // Scroll content can pass under the glass. The end inset clears the dock.
                            .padding(bottom = when {
                                pageTab == Tab.PROFILE && profileOwnsDock && !showingSettings -> maxOf(insets.calculateBottomPadding(),
                                    with(LocalDensity.current) { profileDockHeight.toDp() })
                                else -> insets.calculateBottomPadding()
                            } + when {
                                stage != null -> 88.dp
                                pageTab == Tab.PLANNER -> 76.dp
                                else -> 0.dp
                            })
                            .padding(start = 20.dp, end = 20.dp, top = when {
                                inlineGreeting -> 8.dp
                                // The header already includes 6 dp below its actions.
                                detail != null -> 8.dp
                                showingSettings || showingArchive || showingPredictor -> 10.dp
                                pageTab == Tab.HOME -> 16.dp
                                else -> 18.dp
                            }, bottom = if (pageTab == Tab.HOME) 16.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (state.loadError) {
                            Text(
                                "Could not open local records. Reopen the app to try again.",
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            when (pageTab) {
                                Tab.HOME -> {
                                    if (state.accountLoadError) {
                                        if (error != null) ErrorText(error.orEmpty())
                                        GroupedCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(
                                                text = stringResource(R.string.profile_locked_subtitle),
                                                style = MsritianTheme.typography.bodySecondary,
                                                color = MsritianTheme.colors.muted,
                                            )
                                            PrimaryButton(
                                                onClick = {
                                                    model.clearError()
                                                    model.reloadAccount()
                                                },
                                                enabled = !busy,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(stringResource(R.string.profile_retry_action))
                                            }
                                            SecondaryButton(
                                                onClick = {
                                                    model.clearError()
                                                    tab = Tab.PROFILE
                                                },
                                                enabled = !busy,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(stringResource(R.string.profile_open_action))
                                            }
                                        }
                                    } else {
                                        if (stage == null && active != null && semesterHistory.size > 1) {
                                            PreviousSemesterBanner(
                                                active = active,
                                                semesterHistory = semesterHistory,
                                                busy = busy,
                                                onSwitchSemester = { id -> model.switchSemester(id) },
                                                onOpenAllSemesters = { showSemesterSwitcher = true },
                                            )
                                        }
                                        HomeScreen(
                                            onReuseChanged = home.onReuseChanged,
                                            onOpenPlanner = {
                                                plannerView = PlannerView.AGENDA
                                                plannerScrollReset.reset { plannerScroll.scrollTo(0) }
                                                tab = Tab.PLANNER
                                            },
                                            greetingModifier = Modifier
                                                .padding(end = if (inlineGreeting) 60.dp else 0.dp)
                                                .onGloballyPositioned { title ->
                                                    // Track just the greeting in unscrolled content coordinates.
                                                    greetingBottom = title.positionInRoot().y + title.size.height +
                                                        scroll.value - topPx
                                                }
                                                .greetingFade(scroll) { greetingBottom },
                                            state = preview,
                                            busy = busy,
                                            error = error,
                                            today = currentDate,
                                            localTime = dashboardClock.toLocalDateTime(),
                                            requestedDate = requestedHomeDate,
                                            onConsumeRequestedDate = { requestedHomeDate = null },
                                            calendarAnchor = Modifier.tourAnchor(QuickTourStep.HOME),
                                            onSyncClick = { requestSync() },
                                            onEditClass = { entry ->
                                                model.clearTimetableError()
                                                timetableEditorRequest = TimetableEditorRequest.Edit(entry)
                                            },
                                            attendanceTarget = attendanceTarget,
                                            labBatch = labBatch,
                                            onOpenBelowTargetCourses = {
                                                model.clearError()
                                                academicsSection = AcademicsSection.COURSES
                                                coursesFilter = CoursesFilter.BELOW_TARGET
                                                academicsScrollReset.reset {
                                                    academicsScrolls.getValue(AcademicsSection.COURSES).scrollTo(0)
                                                }
                                                selectedCourseId = null
                                                tab = Tab.ACADEMICS
                                            },
                                        )
                                    }
                                }
                                Tab.ACADEMICS -> {
                                    if (showingPredictor) {
                                        dev.msritian.credits.CreditsGpaPage(preview.courses, pageMotion::back)
                                    } else if (detail != null && academicsSection == AcademicsSection.MARKS) {
                                        // Course IDs include the profile and semester. Tour selections are temporary.
                                        val methodKey = if (stage == null) "marks_method_${detail.course.id}" else null
                                        var courseMethod by remember(methodKey) {
                                            val saved = methodKey?.let { attendancePrefs.getString(it, null) }
                                            mutableStateOf(marksMethodChoices.firstOrNull { it.name == saved })
                                        }
                                        MarksCourseDetailScreen(
                                            syllabusSemester = if (stage == null) active?.semester else null,
                                            courseMethod = courseMethod,
                                            onCourseMethod = { method ->
                                                courseMethod = method
                                                if (methodKey != null) attendancePrefs.edit {
                                                    if (method == null) remove(methodKey) else putString(methodKey, method.name)
                                                }
                                            },
                                            preferredMethod = if (stage == null) marksMethod else null,
                                            snapshot = detail,
                                            onBack = pageMotion::back,
                                        )
                                    } else if (detail != null) {
                                        CourseDetailScreen(
                                            syllabusSemester = if (stage == null) active?.semester else null,
                                            snapshot = if (stage != null) detail else detail.copy(course = detail.course.copy(threshold = attendanceTarget.toDouble())),
                                            today = currentDate,
                                            onBack = pageMotion::back,
                                        )
                                    } else {
                                        if (stage == null && active != null && semesterHistory.size > 1) {
                                            PreviousSemesterBanner(
                                                active = active,
                                                semesterHistory = semesterHistory,
                                                busy = busy,
                                                onSwitchSemester = { id -> model.switchSemester(id) },
                                                onOpenAllSemesters = { showSemesterSwitcher = true },
                                            )
                                        }
                                        AcademicsOverviewScreen(
                                            sharedHeader = true,
                                            state = preview,
                                            gpaAnchor = Modifier.tourEntry(QuickTourStep.GPA),
                                            busy = busy,
                                            error = error,
                                            section = academicsSection,
                                            filter = if (stage == null) coursesFilter else CoursesFilter.ALL,
                                            homeAttendanceTarget = attendanceTarget,

                                            today = currentDate,
                                            onSectionChange = ::changeAcademicsSection,
                                            onFilterChange = { coursesFilter = it },
                                            onPredict = {
                                                model.clearError()
                                                selectedCourseId = null
                                                predictorOpen = true
                                            },
                                            onSelectCourse = { courseId ->
                                                model.clearError()
                                                selectedCourseId = courseId
                                            },
                                            onSyncClick = { requestSync() },
                                            resources = { selected ->
                                                ResourcesSection(resourceSelection, { resourcePage = it },
                                                    selected && resourcePage == null && stage == null,
                                                    resourceLibrary ?: rememberLibrarySession())
                                            },
                                        )
                                    }
                                }
                                Tab.PLANNER -> {
                                    if (stage == null && active != null && semesterHistory.size > 1 && visiblePlannerView != PlannerView.ARCHIVE) {
                                        PreviousSemesterBanner(
                                            active = active,
                                            semesterHistory = semesterHistory,
                                            busy = busy,
                                            onSwitchSemester = { id -> model.switchSemester(id) },
                                            onOpenAllSemesters = { showSemesterSwitcher = true },
                                        )
                                    }
                                    PlannerScreen(
                                        selection = selection,
                                        emptyBottomClearance = insets.calculateBottomPadding() + 76.dp,
                                        emptyMotion = plannerEmptyMotion,
                                        planSaving = planSaving,
                                        view = visiblePlannerView,
                                        onArchiveBack = pageMotion::back,
                                        onViewChange = ::changePlannerView,
                                        addingPlan = addingPlan,
                                        onAddHandled = { addingPlan = false },
                                        state = preview,
                                        today = currentDate,
                                        busy = busy,
                                        error = error,
                                        onChange = model::changePlan,
                                        onToggleCompleted = { item ->
                                            model.togglePlanCompleted(item) {
                                                if (item.completed) restored = item.id
                                            }
                                        },
                                        clearError = model::clearError,
                                        editClass = {
                                            model.clearTimetableError()
                                            timetableEditorRequest = it
                                        },

                                        focusedPlanId = if (inArchive && !showingArchive) null else focusedPlanId,
                                        onClearFocusedPlan = { focusedPlanId = null },
                                        onToggleReminders = ::handleToggleReminders,
                                        onOpenNotificationSettings = ::handleOpenNotificationSettings,
                                        onDismissReminderHint = model::dismissReminderDeniedHint,
                                    )
                                }
                                Tab.PROFILE -> {
                                    if (showingSettings) {
                                        ProfileSettingsScreen(
                                            state = preview,
                                            semesterHistory = if (stage == null) semesterHistory else emptyList(),
                                            busy = busy || launchingSync,
                                            error = error,
                                            onBack = pageMotion::back,
                                            onAppearance = themeWipe.choose,
                                            onAccent = model::chooseAccent,
                                            onReplayTour = { showTourStep(QuickTourStep.HOME) },
                                            onCheckUpdates = { updates.check(automatic = false) },
                                            onToggleReminders = ::handleToggleReminders,
                                            onOpenNotificationSettings = ::handleOpenNotificationSettings,
                                            onDismissReminderHint = model::dismissReminderDeniedHint,
                                            onExportBackup = model::exportEncryptedBackup,
                                            onRestoreBackup = model::restoreEncryptedBackup,
                                            onExportPdf = model::exportSemesterPdf,
                                            onRetryAccount = {
                                                model.clearError()
                                                model.reloadAccount()
                                            },
                                            onEditLogin = {
                                                model.clearError()
                                                editingPortalAccount = true
                                            },
                                            onSignOut = { model.forgetAccount() },
                                        )
                                    } else {
                                        ProfileScreen(
                                            state = preview,
                                            today = currentDate,
                                            error = error,
                                            onOpenSettings = ::openSettings,
                                            showSyncAgain = profileAccount != null && stage == null,
                                            syncAgainEnabled = profileSyncWait == 0 && !busy && !profileSyncing,
                                            syncing = profileSyncing,
                                            onSyncAgain = { requestSync() },
                                            marksMethod = marksMethod,
                                            onMarksMethod = {
                                                marksMethod = it
                                                attendancePrefs.edit { putString("marks_method", it?.name) }
                                            },
                                            attendanceTarget = attendanceTarget,
                                            labBatch = labBatch,
                                            onTarget = {
                                                attendanceTarget = it
                                                attendancePrefs.edit { putInt("attendance_target", it) }
                                            },
                                            onBatch = {
                                                labBatch = it
                                                attendancePrefs.edit { putString(batchKey, it) }
                                                dev.msritian.widget.HomeWidgetManager.refresh(context)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            key(dashboardProfileId, dashboardAccountId) {
                DashboardTabs(tab, home.retain, stage == null && academicsSection != AcademicsSection.RESOURCES && !state.loadError) { tab, visible ->
                    val motion = if (visible) pageMotion else remember {
                        PageMotion(navigationScope, false, {}, { null })
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().then(
                            if (visible) Modifier else Modifier.clearAndSetSemantics { }.layout { _, bounds ->
                                layout(bounds.maxWidth, bounds.maxHeight) { }
                            }
                        ).drawWithContent {
                            backdrop.record { this@drawWithContent.drawContent() }
                            drawLayer(backdrop)
                        },
                    ) {
                        if (stage != null) {
                            key(if (stage.tool) QuickTourStep.WIDGET else stage.step) {
                                val sample = if (!stage.entering && stage.step in QuickTourStep.ATTENDANCE..QuickTourStep.MARKS) tourCourse else null
                                PageScrollBody(tab, sample, !stage.entering && stage.step == QuickTourStep.GPA,
                                    settingsOpen && !(stage.step == QuickTourStep.SYNC && stage.entering), false)
                            }
                        } else DashboardPageTransition(motion, prepareDetail = visible && preparing != null, parentOverlay = {
                            if (visible && profileOwnsDock) TabBar(tab, profileBackdrop,
                                Modifier.align(Alignment.BottomCenter).onSizeChanged { profileDockHeight = it.height },
                                motion = dockMotion, onSelect = ::selectDockTab)
                        }) { isDetail ->
                            val page = if (isDetail) destination ?: preparing else null
                            val resources = (if (preparing == ResourceDestination.PAPERS.name)
                                ResourceDestination.PAPERS else resourcePage)?.takeIf {
                                isDetail && tab == Tab.ACADEMICS && academicsSection == AcademicsSection.RESOURCES
                            }
                            if (resources != null) {
                                key(resources, dashboardAccountId, dashboardProfileId) {
                                    ResourceDestinationScreen(resources, detailList, resourceSelection,
                                        librarySession = requireNotNull(resourceLibrary), preparing = preparing != null,
                                        offscreen = { motion.progress == 1f && !motion.closing },
                                        topInset = insets.calculateTopPadding(),
                                        bottomInset = insets.calculateBottomPadding(), query = resourceQuery,
                                        saved = savedResources, onBack = pageMotion::back, emptyMotion = plannerEmptyMotion,
                                        enrollment = remember(active, state.courses) {
                                            ArchiveEnrollment.from(active, state.courses.map { it.course })
                                        })
                                }
                                return@DashboardPageTransition
                            }
                            val showingArchive = inArchive && isDetail
                            val showingPredictor = tab == Tab.ACADEMICS && page == "predictor"
                            if (showingPredictor && !state.loadError) {
                                Box(Modifier.fillMaxSize().imePadding()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                                    dev.msritian.credits.CreditsGpaPage(
                                        state.courses, pageMotion::back, detailList,
                                        androidx.compose.foundation.layout.PaddingValues(
                                            start = 20.dp, end = 20.dp, top = topClearance + 10.dp,
                                            bottom = insets.calculateBottomPadding() + 18.dp,
                                        ),
                                        credits = credits,
                                        offscreen = { preparing != null || motion.progress == 1f && !motion.closing },
                                    )
                                }
                                return@DashboardPageTransition
                            }
                            val showingSettings = tab == Tab.PROFILE && page == "settings"
                            val detail = if (tab == Tab.ACADEMICS && page != null) {
                                state.courses.firstOrNull { it.course.id == page }
                            } else null
                            if (detail != null && academicsSection == AcademicsSection.COURSES && !state.loadError) {
                                Box(Modifier.fillMaxSize().imePadding()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                                    CourseDetailScreen(
                                        snapshot = detail.copy(course = detail.course.copy(threshold = attendanceTarget.toDouble())),
                                        today = currentDate, syllabusSemester = active?.semester,
                                        offscreen = { motion.progress == 1f && !motion.closing },
                                        list = detailList,
                                        padding = PaddingValues(start = 20.dp, end = 20.dp, top = topInset + headerHeight(withSubtitle = true) + 8.dp,
                                            bottom = insets.calculateBottomPadding() + 18.dp),
                                        onBack = pageMotion::back,
                                    )
                                }
                                return@DashboardPageTransition
                            }
                            var plannerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(
                                Modifier.fillMaxSize()
                                    .then(if (tab == Tab.PLANNER) Modifier.onPlaced { plannerCoordinates = it } else Modifier)
                                    .then(if (visible && profileOwnsDock && !isDetail) Modifier.drawWithContent {
                                        profileBackdrop.record { this@drawWithContent.drawContent() }
                                        drawLayer(profileBackdrop)
                                    } else Modifier),
                            ) {
                                val rowsScroll = when (tab) {
                                    Tab.ACADEMICS -> academicsScrolls.getValue(academicsSection)
                                    Tab.PLANNER -> if (showingArchive) archiveScroll else plannerScroll
                                    else -> null
                                }
                                CompositionLocalProvider(LocalPlannerPageCoordinates provides { plannerCoordinates },
                                    LocalPageScroll provides rowsScroll) {
                                    PageScrollBody(tab, detail, showingPredictor, showingSettings, showingArchive)
                                }
                            }
                        }
                    }
                }
            }
            // A sibling of the recorded page, outside the keyed tab and both sliding pages.
            key(stage) {
                val parentScroll = tourScroll ?: when (tab) {
                    Tab.HOME -> homeScroll
                    Tab.ACADEMICS -> academicsScrolls.getValue(academicsSection)
                    Tab.PLANNER -> plannerScroll
                    Tab.PROFILE -> profileScroll
                }
                val resource = resourcePage?.takeIf { tab == Tab.ACADEMICS &&
                    academicsSection == AcademicsSection.RESOURCES && destination != null }
                val usesList = resource != null ||
                    (tab == Tab.ACADEMICS && destination != null && !state.loadError &&
                        (destination == "predictor" || academicsSection == AcademicsSection.COURSES))
                val childScroll = tourScroll ?: when (tab) {
                    Tab.PLANNER -> archiveScroll
                    Tab.PROFILE -> settingsScroll
                    else -> courseScroll
                }
                val home = tab == Tab.HOME && !state.accountLoadError && !state.loadError
                val agenda = tab == Tab.PLANNER && plannerView != PlannerView.WEEK && preview.profile != null
                val parentTitle = when {
                    state.loadError -> stringResource(R.string.app_name)
                    tab == Tab.HOME && state.accountLoadError -> stringResource(R.string.profile_locked_title)
                    home -> ""
                    else -> tab.label
                }
                val left = if (agenda && !state.loadError) HeaderAction(HeaderIcon.ARCHIVE,
                    if (controls.archivedAnnouncement) "Archive, item archived" else "Archive", "header_archive") {
                    changePlannerView(PlannerView.ARCHIVE)
                } else null
                val right = when {
                    state.loadError -> null
                    home || tab == Tab.ACADEMICS -> HeaderAction(HeaderIcon.SYNC,
                        stringResource(R.string.portal_sync_action),
                        if (home) "home_sync_semester_button" else "academics_sync_button",
                        !busy && !launchingSync, click = tactileClick { requestSync() })
                    agenda -> {
                        val reminders = state.plannerReminders
                        val toggle = tactileToggle(::handleToggleReminders)
                        HeaderAction(if (reminders.optedIn) HeaderIcon.BELL_ON else HeaderIcon.BELL_OFF,
                            stringResource(R.string.planner_reminders_title), "planner_reminders_switch",
                            !busy, reminderStateText(reminders, currentDate)) { toggle(!reminders.optedIn) }
                    }
                    tab == Tab.PROFILE -> HeaderAction(HeaderIcon.SETTINGS,
                        stringResource(R.string.profile_settings_title), "header_settings",
                        click = tactileClick(::openSettings))
                    else -> null
                }
                fun HeaderAction.inTour() = if (stage == null) this else copy(click = {})
                val parent = HeaderPage(parentTitle, left?.inTour(), right?.inTour())
                val count = when {
                    savedOpen -> selectedSaved.size
                    inArchive -> selection.ids.size
                    else -> 0
                }
                fun back(label: String, tag: String = "header_back") =
                    HeaderAction(HeaderIcon.BACK, label, tag, click = pageMotion::back)
                val child = when {
                    stage != null -> when {
                        stage.entering && !stage.tool -> null
                        stage.step >= QuickTourStep.SYNC -> HeaderPage(stringResource(R.string.profile_settings_title),
                            back("Back to Profile").inTour(), HeaderAction(HeaderIcon.THEME, "Theme", "theme_shortcut") {})
                        stage.step == QuickTourStep.GPA -> HeaderPage(stringResource(R.string.phase11_card_title),
                            back(stringResource(R.string.gpa_back_marks)).inTour(), null)
                        stage.step in QuickTourStep.ATTENDANCE..QuickTourStep.MARKS ->
                            HeaderPage(tourCourse.course.name, back("Back").inTour(), null, subtitle = tourCourse.course.code)
                        else -> null
                    }
                    destination == null || state.loadError -> null
                    count > 0 -> HeaderPage(if (inArchive) "Archive" else ResourceDestination.SAVED.title,
                        HeaderAction(HeaderIcon.DONE, "Done", "header_done", !inArchive || !selection.deleting,
                            click = pageMotion::back), null, selectedCount = count)
                    inArchive -> HeaderPage("Archive", back("Back to Planner"), null)
                    tab == Tab.PROFILE -> HeaderPage(stringResource(R.string.profile_settings_title),
                        back("Back to Profile"), HeaderAction(HeaderIcon.THEME,
                            if (dark) "Switch to light mode" else "Switch to dark mode", "theme_shortcut",
                            !busy && !launchingSync, positioned = { controls.rightBounds = it },
                            click = tactileClick {
                                themeWipe.choose(oppositeAppearance(dark),
                                    controls.rightBounds?.center ?: androidx.compose.ui.geometry.Offset.Unspecified)
                            }))
                    resource != null -> HeaderPage(resource.title, back("Back to Resources"), controls.action,
                        subtitle = if (searchDestination) resourceSelection.value.headerSubtitle else null)
                    predictorOpen -> HeaderPage(stringResource(R.string.phase11_card_title),
                        back(stringResource(R.string.gpa_back_marks)), null)
                    else -> state.courses.firstOrNull { it.course.id == destination }?.let {
                        val action = if (academicsSection == AcademicsSection.MARKS)
                            back("Back to marks", "marks_detail_back_button")
                        else back("Back to courses", "course_detail_back_button")
                        HeaderPage(it.course.name, action, controls.action, subtitle = it.course.code)
                    }
                }
                val fraction = { if (child == null) 0f else if (stage != null) 1f else 1f - pageMotion.progress }
                GlassHeader(parent, child, syncStage, backdrop, topInset,
                    fraction = fraction,
                    progress = {
                        val start = (parentScroll.value / range).coerceIn(0f, 1f)
                        val end = when {
                            child == null -> start
                            !usesList -> (childScroll.value / range).coerceIn(0f, 1f)
                            detailList.firstVisibleItemIndex > 0 -> 1f
                            else -> (detailList.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f)
                        }
                        start + (end - start) * fraction()
                    },
                    reveal = {
                        if (home) 0f else 1f
                    },
                    cancel = { if (handle?.stage != PillStage.SAVING && handle?.stage != PillStage.UPDATED)
                        handle?.cancel?.invoke() },
                    toTop = {
                        navigationScope.launch {
                            val animate = android.animation.ValueAnimator.areAnimatorsEnabled()
                            if (usesList) {
                                if (animate) detailList.animateScrollToItem(0) else detailList.scrollToItem(0)
                            } else {
                                val scroll = if (child == null) parentScroll else childScroll
                                if (animate) scroll.animateScrollTo(0) else scroll.scrollTo(0)
                            }
                        }
                    })
            }
        }
        }
        val step = tourStep
        val homeReady = resumed == Lifecycle.State.RESUMED && tab == Tab.HOME && accountScreenMode == null &&
            state.account != null && state.courses.isNotEmpty() && state.lastSyncAt != null &&
            !busy && !launchingSync && handle == null && !state.loadError &&
            !state.accountLoadError && !showSemesterSwitcher && timetableEditorRequest == null && step == null
        val importedProfile = state.pendingTourProfile
        val eligible = shouldOfferTour(homeReady, importedProfile, active?.id)
        LaunchedEffect(eligible, importedProfile) {
            if (!eligible) return@LaunchedEffect
            withFrameNanos { }
            withFrameNanos { }
            model.consumeTour(requireNotNull(importedProfile))
            showOffer = true
        }
        if (stage != null) {
            if (!stage.tool || stage.entering) guide()
        } else if (showOffer) {
            QuickTourCard(
                step = null, backdrop = backdrop,
                onDismiss = { showOffer = false },
                onContinue = {
                    showOffer = false
                    showTourStep(QuickTourStep.HOME)
                },
            )
        }
    }

    DashboardTheme(dark, accent) {
        if (confirming && inArchive && active != null && !archiveBusy) {
            ArchiveConfirmation(selected.size, { confirming = false }) {
                confirming = false
                selection.deleting = true
                val ids = selection.ids.toSet()
                archiveScope.launch {
                    if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                        val duration = 180 + 40 * (ids.size - 1).coerceIn(0, 5)
                        androidx.compose.animation.core.animate(0f, duration.toFloat(),
                            animationSpec = androidx.compose.animation.core.tween(duration,
                                easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f))) { time, _ ->
                            selection.exitTime = time
                        }
                    }
                    model.deletePlans(active.id, ids) { selection.update(emptyList()) }
                }
            }
        }
        if (!state.loaded || !state.accountLoaded) {
            HomeSkeleton()
            return@DashboardTheme
        }

        @Composable
        fun AccountPage(mode: OnboardingMode, dismiss: (() -> Unit)?) {
            PortalAccountScreen(
                mode = mode,
                dark = dark,
                busy = busy,
                initialAccount = state.account,
                storeError = error,
                onClearError = model::clearError,
                onSubmit = { usn, dob, verification, launchSync ->
                    model.configureAccount(usn, dob, verification, mode == OnboardingMode.FRESH_INSTALL) { saved, needsLogin ->
                        if (launchSync || needsLogin) {
                            launchPortalSync(saved.id, freshLogin = needsLogin)
                        } else {
                            editingPortalAccount = false
                            showAccountSetup = false
                        }
                    }
                },
                onDismiss = dismiss,
            )
        }
        if (accountScreenMode == OnboardingMode.FRESH_INSTALL) {
            AccountPage(accountScreenMode, null)
            return@DashboardTheme
        }
        // Give foreground sync, account setup and tour prompts priority over release checks.
        val canShowUpdate = resumed == Lifecycle.State.RESUMED && accountScreenMode == null &&
            !busy && !launchingSync && refresh == null && !showOffer && tourStep == null &&
            !showSemesterSwitcher && timetableEditorRequest == null && !confirming
        LaunchedEffect(canShowUpdate, pendingWindow) {
            if (canShowUpdate && pendingWindow == null) {
                delay(1000)
                updates.check(automatic = true)
            }
        }
        if (canShowUpdate) AppUpdateDialog(updates)
        val accountMotion = rememberPageMotion(
            accountScreenMode,
            intercept = if (busy) { {} } else null,
        ) {
            model.clearError()
            if (accountScreenMode == OnboardingMode.EDIT) editingPortalAccount = false
            else showAccountSetup = false
        }

        DashboardPageTransition(accountMotion, tagPages = false) { isAccount ->
            if (isAccount && accountScreenMode != null) AccountPage(accountScreenMode, accountMotion::back)
            else DashboardBody()
        }
    }
}

@Composable
internal fun AttendanceRing(
    percent: Double,
    threshold: Double,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = MsritianTheme.colors.control,
    strokeColor: Color? = null,
) {
    val colors = MsritianTheme.colors
    val stroke = strokeColor ?: when {
        percent < threshold -> colors.error
        percent - threshold < 3.0 -> colors.warning
        else -> colors.success
    }
    val sweep = ((percent.coerceIn(0.0, 100.0)) * 3.6).toFloat()
    Canvas(modifier.size(size).padding(strokeWidth)) {
        drawArc(trackColor, -90f, 360f, false, style = Stroke(strokeWidth.toPx()))
        drawArc(
            stroke,
            -90f,
            sweep,
            false,
            style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun ErrorText(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Text(text, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}

internal fun number(value: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(value)

internal fun score(marks: Double?, maximum: Double?): String =
    when {
        marks == null && maximum == null -> "Unavailable"
        marks == null -> "Unavailable / ${number(requireNotNull(maximum))}"
        maximum == null -> number(marks)
        else -> "${number(marks)} / ${number(maximum)}"
    }

internal class SectionScrollReset(private val scope: CoroutineScope) {
    private var pending: Job? = null
    private var version = 0L

    fun reset(scrollToTop: suspend () -> Unit) {
        val (previous, token) = synchronized(this) {
            val prev = pending
            pending = null
            prev to ++version
        }
        previous?.cancel()
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            scrollToTop()
        }
        val keep = synchronized(this) {
            if (version == token && job.isActive) {
                pending = job
                true
            } else false
        }
        if (keep) {
            job.invokeOnCompletion {
                synchronized(this) {
                    if (pending === job) pending = null
                }
            }
        } else if (job.isActive) {
            job.cancel()
        }
    }

    fun cancel() {
        val previous = synchronized(this) {
            val prev = pending
            pending = null
            version++
            prev
        }
        previous?.cancel()
    }
}

internal fun <T> switchSection(
    current: T,
    next: T,
    update: (T) -> Unit,
    resetScroll: SectionScrollReset,
    shouldReset: (from: T, to: T) -> Boolean = { _, _ -> true },
    scrollToTop: suspend () -> Unit,
): Boolean {
    if (next == current) return false
    update(next)
    if (shouldReset(current, next)) {
        resetScroll.reset(scrollToTop)
    } else {
        resetScroll.cancel()
    }
    return true
}

// Children get first claim on horizontal drags (task actions, charts and pagers).
@Composable
internal fun Modifier.sectionSwipe(onSwipe: (Boolean) -> Unit): Modifier {
    val latest by rememberUpdatedState(onSwipe)
    return pointerInput(Unit) {
        val threshold = 48.dp.toPx()
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { _, delta -> distance += delta },
            onDragEnd = {
                if (kotlin.math.abs(distance) >= threshold) latest(distance < 0f)
            },
        )
    }
}

// Only prepare a single likely destination after the parent settles. A real navigation
// clears this state, so Back discards the previous list, filters and editor state.
@Composable
private fun rememberAcademicPreview(
    tab: Tab, section: AcademicsSection, destination: String?, touring: Boolean, blocked: Boolean,
    scroll: androidx.compose.foundation.ScrollState, hasCourses: Boolean, dock: DockMotion,
): String? {
    if (tab != Tab.ACADEMICS || destination != null || touring || blocked) return null
    val candidate = when (section) {
        AcademicsSection.MARKS -> if (hasCourses) "predictor" else return null
        AcademicsSection.RESOURCES -> ResourceDestination.PAPERS.name
        else -> return null
    }
    var ready by remember(candidate) { mutableStateOf(false) }
    LaunchedEffect(candidate, scroll, dock) {
        // A Back transition already consumes 270 ms. Allow preparation to finish
        // before the next selection while keeping it out of the section change.
        delay(260)
        // Skip speculative work on a dock return or during scrolling. Retrying it
        // later creates another long frame on an otherwise settled overview.
        if (!scroll.isScrollInProgress && !dock.isMoving) ready = true
    }
    return candidate.takeIf { ready }
}

private data class HomePage(
    val scroll: androidx.compose.foundation.ScrollState,
    val retain: Boolean,
    val onReuseChanged: (Boolean) -> Unit,
)

@Composable
private fun rememberHomePage(
    tab: Tab, accountError: Boolean, loadError: Boolean, touring: Boolean, requested: Boolean,
): HomePage {
    var defaultHome by remember { mutableStateOf(false) }
    val scroll = key(tab == Tab.HOME || defaultHome) { rememberScrollState() }
    val retain = tab != Tab.HOME && defaultHome && scroll.value == 0 && !scroll.isScrollInProgress &&
        !accountError && !loadError && !touring && !requested
    if (tab != Tab.HOME && defaultHome && !retain) SideEffect { defaultHome = false }
    return remember(scroll, retain) { HomePage(scroll, retain) { defaultHome = it } }
}

// Only retain the default Home and one visited records overview. Inactive tabs are
// unplaced, with drawing, input and semantics suppressed. Never retain details or dialogs.
@Composable
private fun DashboardTabs(selected: Tab, keepHome: Boolean, keepRecords: Boolean, content: @Composable (Tab, Boolean) -> Unit) {
    var visited by remember(keepRecords) { mutableStateOf(false) }
    if (keepRecords && selected == Tab.ACADEMICS && !visited) SideEffect { visited = true }
    val pages = buildList {
        if (keepHome) add(Tab.HOME)
        if (visited && selected != Tab.ACADEMICS) add(Tab.ACADEMICS)
        add(selected)
    }
    for (page in pages) key(page) { content(page, page == selected) }
}
