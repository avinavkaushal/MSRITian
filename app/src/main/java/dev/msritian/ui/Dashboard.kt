package dev.msritian.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.msritian.R
import dev.msritian.updates.UpdateModel
import dev.msritian.updates.UpdateState
import dev.msritian.backup.BackupExportSummary
import dev.msritian.backup.BackupRestoreSummary
import dev.msritian.data.*
import dev.msritian.export.PdfExportSummary
import dev.msritian.portal.PillStage
import dev.msritian.portal.RefreshHandle
import dev.msritian.portal.PortalRefreshActivity
import dev.msritian.portal.PortalSyncActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.checkSystemNotificationStatus
import dev.msritian.reminders.openNotificationSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun rememberCurrentLocalDate(): LocalDate {
    var today by remember { mutableStateOf(PortalSyncEnvironment.currentDate()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = PortalSyncEnvironment.currentDate()
                if (today != latest) today = latest
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(today) {
        while (true) {
            val clock = PortalSyncEnvironment.clock()
            val current = LocalDate.now(clock)
            if (current != today) {
                today = current
            } else {
                val now = ZonedDateTime.now(clock)
                val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(clock.zone)
                val delayMs = Duration.between(now, nextMidnight).toMillis().coerceIn(1_000L, 60_000L)
                delay(delayMs)
            }
        }
    }
    return today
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
    val semesterHistory by model.semesterHistory.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val timetableError by model.timetableError.collectAsStateWithLifecycle()
    val dark = resolveDarkTheme(
        if (state.loaded) state.appearance else earlyAppearance,
        isSystemInDarkTheme(),
    )
    LaunchedEffect(dark) { systemBars(dark) }

    val context = LocalContext.current
    val currentDate = rememberCurrentLocalDate()
    val lifecycleOwner = LocalLifecycleOwner.current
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
    var selectedCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var timetableEditorRequest by remember { mutableStateOf<TimetableEditorRequest?>(null) }
    var showAccountSetup by rememberSaveable { mutableStateOf(false) }
    var editingPortalAccount by rememberSaveable { mutableStateOf(false) }
    var showSemesterSwitcher by rememberSaveable { mutableStateOf(false) }
    var pullRefreshing by remember { mutableStateOf(false) }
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
    val coursesScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val profileScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val settingsScroll = key(state.account?.id) { rememberScrollState() }
    var plannerView by rememberSaveable(active?.id) { mutableStateOf(PlannerView.AGENDA) }
    val planSaving by model.planSaving.collectAsStateWithLifecycle()
    val inArchive = tab == Tab.PLANNER && plannerView == PlannerView.ARCHIVE
    val archiveIds = remember(state.plans, inArchive) {
        if (inArchive) state.plans.filter { planDestination(it) == PlannerView.ARCHIVE }.map { it.id }.reversed()
        else emptyList()
    }
    var selected by rememberSaveable(active?.id, inArchive) { mutableStateOf(emptyList<String>()) }
    val selection = remember(selected, active?.id, inArchive) { ArchiveSelection(selected) { selected = it } }
    var confirming by remember(selection) { mutableStateOf(false) }
    var restored by remember(active?.id) { mutableStateOf<String?>(null) }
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
        if (tab != Tab.PROFILE) settingsOpen = false
        if (tab != Tab.ACADEMICS) {
            selectedCourseId = null
            predictorOpen = false
        }
        if (tab != Tab.PLANNER) {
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

    val destination = when (tab) {
        Tab.PLANNER -> if (inArchive) "archive" else null
        Tab.ACADEMICS -> if (predictorOpen && state.courses.isNotEmpty()) "predictor"
            else state.courses.firstOrNull { it.course.id == selectedCourseId }?.course?.id
        Tab.PROFILE -> if (settingsOpen) "settings" else null
        else -> null
    }
    val pageMotion = key(tab, active?.id, state.account?.id) {
        rememberPageMotion(
            destination,
            enabled = accountScreenMode == null,
            intercept = if (inArchive && (selection.deleting || selected.isNotEmpty())) {
                { if (!selection.deleting) selection.update(emptyList()) }
            } else null,
        ) {
            when (tab) {
                Tab.ACADEMICS -> { selectedCourseId = null; predictorOpen = false }
                Tab.PROFILE -> settingsOpen = false
                Tab.PLANNER -> plannerView = PlannerView.AGENDA
                Tab.HOME -> Unit
            }
        }
    }
    val secureWindow = accountScreenMode != null || tab == Tab.PROFILE
    DisposableEffect(secureWindow) {
        onSecureWindowChanged(secureWindow)
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose { onSecureWindowChanged(false) }
    }

    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            delay(1_500L)
            pullRefreshing = false
        }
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

    val syncResources = androidx.compose.ui.platform.LocalResources.current
    val syncScope = rememberCoroutineScope()
    var pendingWindow by remember { mutableStateOf<Long?>(null) }
    var launchingSync by rememberSaveable { mutableStateOf(false) }
    var refresh by model.refresh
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
        pullRefreshing = false
        showAccountSetup = false
        editingPortalAccount = false
        val handle = refresh
        if (handle != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                handle.completion.success(feedback) { handle.stage = PillStage.UPDATED }
            } else refresh = null
        } else if (result.resultCode == Activity.RESULT_OK) {
            timetableEditorRequest = null
            model.clearTimetableError()
            selectedCourseId = null
            tab = Tab.HOME
        }
    }

    fun launchPortalSync(accountId: String, inApp: Boolean = false, foregroundWindow: Long? = null) {
        if (launchingSync) return
        pendingWindow = null
        launchingSync = true
        syncScope.launch {
            var launched = false
            try {
                if (foregroundWindow != null) {
                    val success = state.lastSyncAt ?: return@launch
                    if (!model.claimForegroundSync(accountId, foregroundWindow, success)) return@launch
                }
                val wait = model.remainingSyncWait(accountId)
                if (foregroundWindow != null && (
                    lifecycleOwner.lifecycle.currentState != Lifecycle.State.RESUMED ||
                        state.account?.id != accountId || busy ||
                        ForegroundSyncWindow.current(PortalSyncEnvironment.clock()) != foregroundWindow
                    )
                ) return@launch
                if (wait > 0) {
                    cooldownToast?.cancel()
                    cooldownToast = Toast.makeText(
                        context, syncResources.getString(R.string.sync_cooldown, wait / 60, wait % 60),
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
                    .apply { refresh?.let { putExtras(android.os.Bundle().apply { putBinder(RefreshHandle.KEY, it) }) } }
                    .putExtra(PortalSyncActivity.EXTRA_DARK, dark))
                launched = true
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.sync_start_failed, Toast.LENGTH_SHORT).show()
            } finally {
                if (!launched) {
                    model.cancelPendingLogin()
                    refresh = null
                    launchingSync = false
                    pullRefreshing = false
                }
            }
        }
    }

    fun requestSync(fromPull: Boolean = false, foregroundWindow: Long? = null) {
        if (busy) {
            pullRefreshing = false
            return
        }
        val account = state.account
        if (account == null) {
            pullRefreshing = false
            model.clearError()
            showAccountSetup = true
            return
        }
        if (launchingSync) return
        val inApp = state.lastSyncAt != null && active != null
        pullRefreshing = fromPull && !inApp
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
        settingsOpen = step >= QuickTourStep.WIDGET
        tourStep = step
        tab = when (step) {
            QuickTourStep.HOME -> Tab.HOME
            QuickTourStep.ATTENDANCE, QuickTourStep.MARKS, QuickTourStep.GPA -> Tab.ACADEMICS
            QuickTourStep.ADD, QuickTourStep.SWIPE, QuickTourStep.ARCHIVE, QuickTourStep.BELL -> Tab.PLANNER
            else -> Tab.PROFILE
        }
        if (step == QuickTourStep.ATTENDANCE) academicsSection = AcademicsSection.COURSES
        if (step == QuickTourStep.GPA || step == QuickTourStep.MARKS) academicsSection = AcademicsSection.MARKS
        if (step == QuickTourStep.ADD) plannerView = PlannerView.AGENDA
    }

    @Composable
    fun DashboardBody() {
        val backdrop = rememberGraphicsLayer()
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

        val pullState = rememberPullToRefreshState()
        val view = LocalView.current
        val haptic = LocalHapticFeedback.current
        val supportsRich = remember(context) { supportsRichHaptics(context) }
        var thresholdTriggered by remember { mutableStateOf(false) }

        LaunchedEffect(pullState, pullRefreshing) {
            snapshotFlow { Triple(pullState.distanceFraction, pullState.isAnimating, pullRefreshing) }
                .collect { (fraction, animating, activeRefresh) ->
                    if (fraction <= 0.05f && !activeRefresh) {
                        thresholdTriggered = false
                    } else if (!thresholdTriggered && !animating && !activeRefresh && fraction >= 1f) {
                        thresholdTriggered = true
                        triggerThresholdHaptic(view, haptic, supportsRich)
                    }
                }
        }

        val stage = remember(tourStep) { tourStep?.let(::TourStage) }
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
        CompositionLocalProvider(LocalTour provides stage, LocalSheetGuide provides guide) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                if (showRestored) restored?.let { id ->
                    RestoredNotice(backdrop) {
                        restored = null
                        plannerView = PlannerView.AGENDA
                        focusedPlanId = id
                    }
                }
                if (!showRestored && tab == Tab.PLANNER && active != null && !state.loadError && plannerView != PlannerView.ARCHIVE) {
                    PlannerGlassAddButton(backdrop, plannerView) {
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
                if (inArchive && selected.isNotEmpty()) {
                    ArchiveBar(backdrop, selection, archiveIds, archiveBusy) { confirming = true }
                } else TabBar(tab, backdrop) { nextTab ->
                    model.clearError()
                    // Close academic details before switching tabs, including during page motion.
                    if (tab == Tab.ACADEMICS && nextTab != tab) {
                        selectedCourseId = null
                        predictorOpen = false
                    }
                    if (nextTab == tab && tab != Tab.PLANNER && destination != null) pageMotion.back()
                    tab = nextTab
                }
            },
        ) { insets ->
            val syncActionLabel = stringResource(R.string.academics_sync_action)
            val pullEnabled = !launchingSync && !state.loadError &&
                state.account != null &&
                tab == Tab.ACADEMICS
            @Composable
            fun PageScrollBody(detail: CourseSnapshot?, showingPredictor: Boolean, showingSettings: Boolean, showingArchive: Boolean) {
                val visiblePlannerView = if (inArchive && !showingArchive) PlannerView.AGENDA else plannerView
                key(tab, detail?.course?.id, active?.id, state.account?.id, showingSettings, showingPredictor) {
                    val scroll = when {
                        stage?.tool == true -> rememberScrollState()
                        stage != null -> key(stage) { rememberScrollState() }
                        tab == Tab.ACADEMICS && detail == null && !showingPredictor ->
                            coursesScroll
                        showingSettings -> settingsScroll
                        tab == Tab.PROFILE -> profileScroll
                        else -> rememberScrollState()
                    }
                    val swipe = when {
                        tab == Tab.ACADEMICS && detail == null && !showingPredictor -> Modifier.sectionSwipe { next ->
                            academicsSection = if (next) AcademicsSection.MARKS else AcademicsSection.COURSES
                        }
                        tab == Tab.PLANNER && visiblePlannerView != PlannerView.ARCHIVE -> Modifier.sectionSwipe { next ->
                            plannerView = if (next) PlannerView.WEEK else PlannerView.AGENDA
                        }
                        else -> Modifier
                    }
                    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }
                    if (stage != null) SettleTour(stage, scroll)
                    Column(
                        Modifier
                            .fillMaxSize()
                            .then(swipe)
                            .padding(top = insets.calculateTopPadding())
                            .imePadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .then(if (stage == null) Modifier else Modifier.onGloballyPositioned {
                                stage.viewport = it.screenRect()
                            })
                            .verticalScroll(scroll)
                            .padding(bottom = insets.calculateBottomPadding() + when {
                                stage != null -> 88.dp
                                tab == Tab.PLANNER -> 76.dp
                                else -> 0.dp
                            })
                            .padding(horizontal = 20.dp, vertical = if (tab == Tab.HOME) 16.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (state.loadError) {
                            Title(stringResource(R.string.app_name))
                            Text(
                                "Could not open local records. Reopen the app to try again.",
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            when (tab) {
                                Tab.HOME -> {
                                    if (state.accountLoadError) {
                                        Title(stringResource(R.string.profile_locked_title))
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
                                                    showAccountSetup = true
                                                },
                                                enabled = !busy,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(stringResource(R.string.profile_reenter_action))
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
                                        if (active != null && semesterHistory.size > 1) {
                                            PreviousSemesterBanner(
                                                active = active,
                                                semesterHistory = semesterHistory,
                                                busy = busy,
                                                onSwitchSemester = { id -> model.switchSemester(id) },
                                                onOpenAllSemesters = { showSemesterSwitcher = true },
                                            )
                                        }
                                        HomeScreen(
                                            state = state,
                                            busy = busy,
                                            error = error,
                                            today = currentDate,
                                            requestedDate = requestedHomeDate,
                                            onConsumeRequestedDate = { requestedHomeDate = null },
                                            calendarAnchor = Modifier.tourAnchor(QuickTourStep.HOME),
                                            onSyncClick = { requestSync(fromPull = false) },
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
                                                selectedCourseId = null
                                                tab = Tab.ACADEMICS
                                            },
                                        )
                                    }
                                }
                                Tab.ACADEMICS -> {
                                    if (showingPredictor) {
                                        dev.msritian.credits.CreditsGpaPage(if (stage == null) state.courses else listOf(tourCourse), pageMotion::back)
                                    } else if (detail != null && academicsSection == AcademicsSection.MARKS) {
                                        // Course IDs include the profile and semester. Tour selections are temporary.
                                        val methodKey = if (stage == null) "marks_method_${detail.course.id}" else null
                                        var courseMethod by remember(methodKey) {
                                            val saved = methodKey?.let { attendancePrefs.getString(it, null) }
                                            mutableStateOf(marksMethodChoices.firstOrNull { it.name == saved })
                                        }
                                        MarksCourseDetailScreen(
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
                                            snapshot = if (stage != null) detail else detail.copy(course = detail.course.copy(threshold = attendanceTarget.toDouble())),
                                            today = currentDate,
                                            onBack = pageMotion::back,
                                        )
                                    } else {
                                        if (active != null && semesterHistory.size > 1) {
                                            PreviousSemesterBanner(
                                                active = active,
                                                semesterHistory = semesterHistory,
                                                busy = busy,
                                                onSwitchSemester = { id -> model.switchSemester(id) },
                                                onOpenAllSemesters = { showSemesterSwitcher = true },
                                            )
                                        }
                                        AcademicsOverviewScreen(
                                            state = if (stage == null) state else state.copy(courses = listOf(tourCourse)),
                                            gpaAnchor = Modifier.tourEntry(QuickTourStep.GPA),
                                            busy = busy,
                                            error = error,
                                            section = academicsSection,
                                            filter = if (stage == null) coursesFilter else CoursesFilter.ALL,
                                            homeAttendanceTarget = attendanceTarget,

                                            today = currentDate,
                                            onSectionChange = { academicsSection = it },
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
                                            onSyncClick = { requestSync(fromPull = false) },
                                        )
                                    }
                                }
                                Tab.PLANNER -> {
                                    if (active != null && semesterHistory.size > 1 && visiblePlannerView != PlannerView.ARCHIVE) {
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
                                        planSaving = planSaving,
                                        view = visiblePlannerView,
                                        onArchiveBack = pageMotion::back,
                                        onViewChange = { plannerView = it },
                                        addingPlan = addingPlan,
                                        onAddHandled = { addingPlan = false },
                                        state = state,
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
                                    ProfileScreen(
                                        onCheckUpdates = { updates.check(automatic = false) },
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
                                        settingsOpen = showingSettings,
                                        onSettingsChange = { if (it) settingsOpen = true else pageMotion.back() },
                                        state = state,
                                        semesterHistory = semesterHistory,
                                        busy = busy || launchingSync,
                                        error = error,
                                        onAppearance = model::chooseAppearance,
                                        alertsAnchor = Modifier,
                                        onReplayTour = {
                                            showTourStep(QuickTourStep.HOME)
                                        },
                                        onToggleReminders = ::handleToggleReminders,
                                        onOpenNotificationSettings = ::handleOpenNotificationSettings,
                                        onDismissReminderHint = model::dismissReminderDeniedHint,
                                        onExportBackup = model::exportEncryptedBackup,
                                        onRestoreBackup = model::restoreEncryptedBackup,
                                        onExportPdf = model::exportSemesterPdf,
                                        onSetup = {
                                            model.clearError()
                                            showAccountSetup = true
                                        },
                                        onEditLogin = {
                                            model.clearError()
                                            editingPortalAccount = true
                                        },
                                        onSignOut = {
                                            model.forgetAccount()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            key(tab, active?.id, state.account?.id) {
                Box(
                    modifier = Modifier.fillMaxSize().drawWithContent {
                        backdrop.record { this@drawWithContent.drawContent() }
                        drawLayer(backdrop)
                    },
                ) {
                    if (stage != null) {
                        key(if (stage.tool) QuickTourStep.WIDGET else stage.step) {
                            val sample = if (!stage.entering && stage.step in QuickTourStep.ATTENDANCE..QuickTourStep.MARKS) tourCourse else null
                            PageScrollBody(sample, !stage.entering && stage.step == QuickTourStep.GPA, settingsOpen, false)
                        }
                    } else DashboardPageTransition(pageMotion) { isDetail ->
                        val page = if (isDetail) destination else null
                        val showingArchive = inArchive && isDetail
                        val showingPredictor = tab == Tab.ACADEMICS && page == "predictor"
                        val showingSettings = tab == Tab.PROFILE && page == "settings"
                        val detail = if (tab == Tab.ACADEMICS && page != null) {
                            state.courses.firstOrNull { it.course.id == page }
                        } else null
                        if (pullEnabled && detail == null && !showingPredictor) {
                            PullToRefreshBox(
                                isRefreshing = pullRefreshing,
                                onRefresh = { requestSync(fromPull = true) },
                                state = pullState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("dashboard_pull_to_refresh")
                                    .semantics {
                                        customActions = listOf(
                                            CustomAccessibilityAction(label = syncActionLabel) {
                                                requestSync(fromPull = false)
                                                true
                                            },
                                        )
                                    },
                                indicator = {
                                    PullToRefreshDefaults.Indicator(
                                        state = pullState,
                                        isRefreshing = pullRefreshing,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = insets.calculateTopPadding()),
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                },
                            ) {
                                PageScrollBody(detail, showingPredictor, showingSettings, showingArchive)
                            }
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                PageScrollBody(detail, showingPredictor, showingSettings, showingArchive)
                            }
                        }
                    }
                }
            }
        }
        }
        val handle = refresh
        val syncStage = handle?.stage
        // Detail pages and tabs own Back while the non-focusable sync window is floating.
        BackHandler(handle != null && launchingSync && tab == Tab.HOME && destination == null &&
            accountScreenMode == null && timetableEditorRequest == null && !showSemesterSwitcher
        ) { handle?.cancel?.invoke() }
        SyncPill(syncStage, backdrop, onCancel = { handle?.cancel?.invoke() }) {
            if (refresh === handle) refresh = null
        }
        val step = tourStep
        val homeReady = resumed == Lifecycle.State.RESUMED && tab == Tab.HOME && accountScreenMode == null &&
            state.account != null && state.courses.isNotEmpty() && state.lastSyncAt != null &&
            !busy && !launchingSync && handle == null && !pullRefreshing && !state.loadError &&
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

    DashboardTheme(dark) {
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
                            launchPortalSync(saved.id)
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
private fun ProfileScreen(
    onCheckUpdates: () -> Unit,
    marksMethod: MarksScenario?,
    onMarksMethod: (MarksScenario?) -> Unit,
    attendanceTarget: Int,
    labBatch: String?,
    onTarget: (Int) -> Unit,
    onBatch: (String?) -> Unit,
    settingsOpen: Boolean,
    onSettingsChange: (Boolean) -> Unit,
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    busy: Boolean,
    error: String?,
    onAppearance: (Appearance) -> Unit,
    onReplayTour: () -> Unit,
    alertsAnchor: Modifier,
    onToggleReminders: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDismissReminderHint: () -> Unit,
    onExportBackup: (Uri, CharArray, (Result<BackupExportSummary>) -> Unit) -> Unit,
    onRestoreBackup: (Uri, CharArray, (Result<BackupRestoreSummary>) -> Unit) -> Unit,
    onExportPdf: (Uri, String, Boolean, (Result<PdfExportSummary>) -> Unit) -> Unit,
    onSetup: () -> Unit,
    onEditLogin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = MsritianTheme.colors
    var confirmSignOut by remember { mutableStateOf(false) }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmSignOut = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.profile_sign_out_dialog_title)) },
            text = { Text(stringResource(R.string.profile_sign_out_dialog_body)) },
            confirmButton = {
                TertiaryButton(
                    enabled = !busy,
                    modifier = Modifier.testTag("profile_sign_out_confirm_button"),
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                ) {
                    Text(stringResource(R.string.profile_sign_out_confirm), color = colors.error)
                }
            },
            dismissButton = {
                TertiaryButton(enabled = !busy, onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (settingsOpen) {
            IconButton(onClick = { onSettingsChange(false) },
                modifier = Modifier.semantics { contentDescription = "Back to Profile" }) {
                BackChevronGlyph(colors.accent, Modifier.size(20.dp))
            }
            Title(stringResource(R.string.profile_settings_title))
        } else {
            Box(Modifier.weight(1f)) { Title(stringResource(R.string.profile_title)) }
            val gear = remember { MutableInteractionSource() }
            val pressed by gear.collectIsPressedAsState()
            val angle by androidx.compose.animation.core.animateFloatAsState(
                if (pressed) 32f else 0f, tween(90), label = "Gear press",
            )
            IconButton(onClick = { onSettingsChange(true) }, interactionSource = gear) {
                Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_settings),
                    stringResource(R.string.profile_settings_title),
                    modifier = Modifier.rotate(angle),
                    tint = colors.accent,
                )
            }
        }
    }
    if (error != null) ErrorText(error)

    val account = state.account
    val neverSyncedText = stringResource(R.string.profile_last_sync_never)
    val lastSyncText = remember(state.lastSyncAt, neverSyncedText) {
        state.lastSyncAt?.let { millis ->
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
        } ?: neverSyncedText
    }
    when {
        !settingsOpen && account != null -> {
            val syncedName = activeAccountDisplayName(account, state.profile, state.profiles)
            val displayName = resolveProfileDisplayName(account.usn, syncedName)
            val semesterText = state.profile?.semester?.let {
                stringResource(R.string.profile_semester_value, it)
            }

            GroupedListCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(displayName, style = MsritianTheme.typography.title2, color = colors.text,
                        modifier = Modifier.testTag("profile_display_name"))
                    if (syncedName != null) {
                        Text(account.usn, style = MsritianTheme.typography.bodySecondary, color = colors.muted,
                            modifier = Modifier.testTag("profile_usn_value"))
                    }
                }
                val program = listOfNotNull(
                    state.profile?.branch?.trim()?.takeIf { it.isNotEmpty() }, semesterText,
                ).joinToString(" · ")
                val section = state.profile?.section?.takeIf { it.isNotBlank() }
                if (program.isNotEmpty() || section != null) {
                    HairlineDivider(startIndent = 16.dp)
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(program, style = MsritianTheme.typography.bodySecondary, color = colors.text,
                            modifier = Modifier.testTag("profile_branch_value"))
                        if (section != null) {
                            Text("Section $section", style = MsritianTheme.typography.bodySecondary,
                                color = colors.muted, modifier = Modifier.testTag("profile_section_value"))
                        }
                    }
                }
                HairlineDivider(startIndent = 16.dp)
                ProfileDetailRow(
                    label = stringResource(R.string.profile_last_sync_label),
                    value = lastSyncText,
                    valueModifier = Modifier.testTag("profile_last_sync_value"),
                )
            }
            dev.msritian.credits.ProfileGpa(state.profile?.id)
            Column(Modifier.tourAnchor(QuickTourStep.PROFILE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfilePreferences(state, attendanceTarget, labBatch, onTarget, onBatch, marksMethod, onMarksMethod)
            }
        }
        settingsOpen && state.accountLoadError -> {
            GroupedCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.profile_locked_title),
                    style = MsritianTheme.typography.title2,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.profile_locked_subtitle),
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.muted,
                )
                SecondaryButton(
                    onClick = onSetup,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_setup_button"),
                ) {
                    Text(stringResource(R.string.profile_reenter_action))
                }
                SecondaryButton(
                    hapticEnabled = false,
                    onClick = { confirmSignOut = true },
                    enabled = !busy,
                    colors = MsritianButtonDefaults.secondaryDestructiveColors(),
                    border = MsritianButtonDefaults.destructiveBorder(!busy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_sign_out_button"),
                ) {
                    Text(stringResource(R.string.profile_sign_out))
                }
            }
        }
    }

    if (!settingsOpen) {
        if (state.accountLoadError) Text(
            text = stringResource(R.string.profile_locked_subtitle),
            style = MsritianTheme.typography.bodySecondary,
            color = colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
        SecondaryButton(
            onClick = onCheckUpdates,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("profile_check_updates"),
        ) { Text("Check for updates") }
        return
    }
    GroupedCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.profile_appearance_title),
            style = MsritianTheme.typography.headline,
            color = colors.text,
        )
        SegmentedControl(
            items = Appearance.entries,
            selected = state.appearance,
            onSelect = onAppearance,
            label = { it.label },
            enabled = !busy,
            role = Role.RadioButton,
        )
    }

    SecondaryButton(onClick = onReplayTour, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.quick_tour_replay))
    }

    if (account != null) {
        key(account.id) { AcademicAlertSettings(account.id, alertsAnchor) }
        PlannerReminderCard(
            reminders = state.plannerReminders,
            busy = busy,
            onToggle = onToggleReminders,
            onOpenSettings = onOpenNotificationSettings,
            onDismissHint = onDismissReminderHint,
        )
        Phase12ToolsSection(
            state = state,
            semesterHistory = semesterHistory,
            busy = busy,
            onExportBackup = onExportBackup,
            onRestoreBackup = onRestoreBackup,
            onExportPdf = onExportPdf,
        )
    }

    if (account != null) {
        SectionHeader(stringResource(R.string.profile_account_title))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(
                onClick = onEditLogin,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_change_credentials_button"),
            ) {
                Text(stringResource(R.string.profile_change_credentials))
            }
            SecondaryButton(
                hapticEnabled = false,
                onClick = { confirmSignOut = true },
                enabled = !busy,
                colors = MsritianButtonDefaults.secondaryDestructiveColors(),
                border = MsritianButtonDefaults.destructiveBorder(!busy),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_sign_out_button"),
            ) {
                Text(stringResource(R.string.profile_sign_out))
            }
        }
    }

    ProfileFooter()
}

/**
 * Reads the versionName of the installed package at runtime so the footer follows the
 * installed build without a generated BuildConfig constant.
 */
@Composable
private fun rememberInstalledVersionName(): String? {
    val context = LocalContext.current
    return remember(context.packageName) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } else context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            ).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}

/**
 * Centered end-of-page footer. Both lines wrap and stay centered at large font sizes, and the
 * footer sits in the page scroll rather than the dock area.
 */
@Composable
private fun ProfileFooter() {
    val colors = MsritianTheme.colors
    val versionName = rememberInstalledVersionName()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp)
            .testTag("profile_footer"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = if (versionName != null) {
                stringResource(R.string.profile_build_version, versionName)
            } else {
                stringResource(R.string.profile_build_label)
            },
            style = MsritianTheme.typography.caption,
            color = colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_build_version"),
        )
        Text(
            text = stringResource(R.string.profile_send_feedback),
            style = MsritianTheme.typography.captionMedium,
            color = colors.accent,
            textAlign = TextAlign.Center,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier
                .testTag("profile_feedback")
                .clickable(role = Role.Button) { openFeedbackIssue(context) }
                .padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

private fun openFeedbackIssue(context: Context) {
    val issue = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://github.com/avinavkaushal/MSRITian/issues/new"),
    )
    try {
        context.startActivity(issue)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.profile_no_feedback_app, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ProfileDetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueModifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MsritianTheme.typography.bodySecondary,
            color = colors.muted,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MsritianTheme.typography.subheadline.tabularFigures(),
            color = colors.text,
            modifier = valueModifier,
        )
    }
}

@Composable
internal fun AttendanceRing(
    percent: Double,
    threshold: Double,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = MsritianTheme.colors.border,
    strokeColor: Color? = null,
) {
    val colors = MsritianTheme.colors
    val stroke = strokeColor ?: when {
        percent < threshold -> colors.error
        percent - threshold < 3.0 -> colors.warning
        else -> colors.accent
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
private fun ErrorText(text: String) {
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

// Children get first claim on horizontal drags (task actions, charts and pagers).
private fun Modifier.sectionSwipe(onSwipe: (Boolean) -> Unit) = pointerInput(Unit) {
    val threshold = 48.dp.toPx()
    var distance = 0f
    detectHorizontalDragGestures(
        onDragStart = { distance = 0f },
        onHorizontalDrag = { _, delta -> distance += delta },
        onDragEnd = {
            if (kotlin.math.abs(distance) >= threshold) onSwipe(distance < 0f)
        },
    )
}
