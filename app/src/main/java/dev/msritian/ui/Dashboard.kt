package dev.msritian.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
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
import dev.msritian.R
import dev.msritian.backup.BackupExportSummary
import dev.msritian.backup.BackupRestoreSummary
import dev.msritian.data.*
import dev.msritian.export.PdfExportSummary
import dev.msritian.portal.PortalSyncActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.checkSystemNotificationStatus
import dev.msritian.reminders.openNotificationSettings
import kotlinx.coroutines.delay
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
) {
    val state by model.state.collectAsStateWithLifecycle()
    val semesterHistory by model.semesterHistory.collectAsStateWithLifecycle()
    val widgetDetailsEnabled by model.widgetDetailsEnabled.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val timetableError by model.timetableError.collectAsStateWithLifecycle()
    val dark = when (state.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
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
    var attendanceTarget by remember(attendancePrefs) {
        mutableIntStateOf(attendancePrefs.getInt("attendance_target", 85).takeIf { it in 1..100 } ?: 85)
    }
    var homeAttendanceTarget by rememberSaveable { mutableStateOf<Int?>(null) }
    var coursesFilter by rememberSaveable { mutableStateOf(CoursesFilter.ALL) }
    var selectedCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var timetableEditorRequest by remember { mutableStateOf<TimetableEditorRequest?>(null) }
    var showAccountSetup by rememberSaveable { mutableStateOf(false) }
    var editingPortalAccount by rememberSaveable { mutableStateOf(false) }
    var showSemesterSwitcher by rememberSaveable { mutableStateOf(false) }
    var pullRefreshing by remember { mutableStateOf(false) }

    val active = state.profile
    var settingsOpen by rememberSaveable(state.account?.id) { mutableStateOf(false) }
    // Keep the underlying page offsets while a detail or account editor replaces the page.
    val coursesScroll = key(active?.id, state.account?.id) { rememberScrollState() }
    val settingsScroll = key(state.account?.id) { rememberScrollState() }
    var plannerView by rememberSaveable(active?.id) { mutableStateOf(PlannerView.AGENDA) }
    var addingPlan by rememberSaveable(active?.id) { mutableStateOf(false) }
    LaunchedEffect(tab) {
        if (tab != Tab.PROFILE) settingsOpen = false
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
            homeAttendanceTarget = null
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
        model.clearError()
        model.clearTimetableError()
        focusedPlanId = request.itemId
        tab = Tab.PLANNER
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

    LaunchedEffect(accountScreenMode, tab) {
        onSecureWindowChanged(accountScreenMode != null || tab == Tab.PROFILE)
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
            !status.permissionGranted -> {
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

    val syncLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        pullRefreshing = false
        showAccountSetup = false
        editingPortalAccount = false
        if (result.resultCode == Activity.RESULT_OK) {
            timetableEditorRequest = null
            model.clearTimetableError()
            selectedCourseId = null
            tab = Tab.HOME
        }
    }

    fun launchPortalSync() {
        model.clearError()
        val intent = Intent(context, PortalSyncActivity::class.java)
            .putExtra(PortalSyncActivity.EXTRA_DARK, dark)
        runCatching { syncLauncher.launch(intent) }.onFailure {
            pullRefreshing = false
        }
    }

    fun requestSync(fromPull: Boolean = false) {
        if (busy) {
            pullRefreshing = false
            return
        }
        if (state.account == null) {
            pullRefreshing = false
            model.clearError()
            showAccountSetup = true
            return
        }
        if (fromPull) pullRefreshing = true
        launchPortalSync()
    }

    BackHandler(
        accountScreenMode == null &&
            tab != Tab.HOME &&
            !(tab == Tab.ACADEMICS && selectedCourseId != null),
    ) {
        tab = Tab.HOME
    }

    DashboardTheme(dark) {
        if (!state.loaded || !state.accountLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .safeDrawingPadding()
                    .padding(20.dp),
            ) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            return@DashboardTheme
        }

        if (accountScreenMode != null) {
            PortalAccountScreen(
                mode = accountScreenMode,
                dark = dark,
                busy = busy,
                initialAccount = state.account,
                storeError = error,
                onClearError = model::clearError,
                onSubmit = { usn, dob, verification, launchSync ->
                    model.configureAccount(usn, dob, verification) {
                        if (launchSync) {
                            launchPortalSync()
                        } else {
                            editingPortalAccount = false
                            showAccountSetup = false
                        }
                    }
                },
                onDismiss = when (accountScreenMode) {
                    OnboardingMode.FRESH_INSTALL -> null
                    OnboardingMode.SETUP -> {
                        {
                            model.clearError()
                            showAccountSetup = false
                        }
                    }
                    OnboardingMode.EDIT -> {
                        {
                            model.clearError()
                            editingPortalAccount = false
                        }
                    }
                },
            )
            return@DashboardTheme
        }

        val backdrop = rememberGraphicsLayer()
        val editorRequest = timetableEditorRequest
        if (editorRequest != null && active != null) {
            val portalEditEntry = (editorRequest as? TimetableEditorRequest.Edit)?.entry
                ?.takeIf { it.source == EntrySource.PORTAL }
            if (portalEditEntry != null) {
                val course = state.courses.firstOrNull { it.course.id == portalEditEntry.courseId }?.course
                PortalTimetableDetailSheet(
                    entry = portalEditEntry,
                    course = course,
                    onDismiss = {
                        model.clearTimetableError()
                        timetableEditorRequest = null
                    },
                )
            } else {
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

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                if (tab == Tab.PLANNER && active != null && !state.loadError &&
                    plannerView == PlannerView.AGENDA) {
                    FloatingActionButton(
                        onClick = { model.clearError(); addingPlan = true },
                        containerColor = MsritianTheme.colors.accent,
                        contentColor = MsritianTheme.colors.onAccent,
                        modifier = Modifier.testTag("planner_add_item"),
                    ) {
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_plan_add), "Add item")
                    }
                }
            },
            bottomBar = {
                TabBar(tab, backdrop) { nextTab ->
                    model.clearError()
                    if (nextTab == Tab.ACADEMICS && tab == Tab.ACADEMICS && selectedCourseId != null) {
                        selectedCourseId = null
                    }
                    if (nextTab == Tab.PROFILE && tab == Tab.PROFILE) settingsOpen = false
                    tab = nextTab
                }
            },
        ) { insets ->
            val syncActionLabel = stringResource(R.string.academics_sync_action)
            val pullEnabled = !state.loadError &&
                state.account != null &&
                tab == Tab.ACADEMICS
            val selectedCourseSnapshot = if (tab == Tab.ACADEMICS && selectedCourseId != null) {
                state.courses.firstOrNull { it.course.id == selectedCourseId }
            } else {
                null
            }

            @Composable
            fun PageScrollBody(detail: CourseSnapshot?) {
                key(tab, detail?.course?.id, active?.id, state.account?.id, settingsOpen) {
                    val scroll = when {
                        tab == Tab.ACADEMICS && detail == null ->
                            coursesScroll
                        tab == Tab.PROFILE && settingsOpen -> settingsScroll
                        else -> rememberScrollState()
                    }
                    val swipe = when {
                        tab == Tab.ACADEMICS && detail == null -> Modifier.sectionSwipe { next ->
                            academicsSection = if (next) AcademicsSection.MARKS else AcademicsSection.COURSES
                        }
                        tab == Tab.PLANNER && plannerView != PlannerView.ARCHIVE -> Modifier.sectionSwipe { next ->
                            plannerView = if (next) PlannerView.WEEK else PlannerView.AGENDA
                        }
                        else -> Modifier
                    }
                    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .then(swipe)
                            .padding(top = insets.calculateTopPadding())
                            .imePadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .verticalScroll(scroll)
                            .padding(bottom = insets.calculateBottomPadding() + if (tab == Tab.PLANNER) 76.dp else 0.dp)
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
                                            onSyncClick = { requestSync(fromPull = false) },
                                            onEditClass = { entry ->
                                                model.clearTimetableError()
                                                timetableEditorRequest = TimetableEditorRequest.Edit(entry)
                                            },
                                            attendanceTarget = attendanceTarget,
                                            onAttendanceTargetChange = { target ->
                                                attendanceTarget = target
                                                attendancePrefs.edit { putInt("attendance_target", target) }
                                            },
                                            onOpenBelowTargetCourses = { target ->
                                                homeAttendanceTarget = target
                                                model.clearError()
                                                academicsSection = AcademicsSection.COURSES
                                                coursesFilter = CoursesFilter.BELOW_TARGET
                                                selectedCourseId = null
                                                tab = Tab.ACADEMICS
                                            },
                                            onOpenCourse = { courseId ->
                                                model.clearError()
                                                academicsSection = AcademicsSection.COURSES
                                                coursesFilter = CoursesFilter.ALL
                                                selectedCourseId = courseId
                                                tab = Tab.ACADEMICS
                                            },
                                        )
                                    }
                                }
                                Tab.ACADEMICS -> {
                                    if (detail != null) {
                                        CourseDetailScreen(
                                            snapshot = detail,
                                            today = currentDate,
                                            onBack = { selectedCourseId = null },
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
                                            state = state,
                                            busy = busy,
                                            error = error,
                                            section = academicsSection,
                                            filter = coursesFilter,
                                            homeAttendanceTarget = homeAttendanceTarget,
                                            today = currentDate,
                                            onSectionChange = { academicsSection = it },
                                            onFilterChange = {
                                                homeAttendanceTarget = null
                                                coursesFilter = it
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
                                    if (active != null && semesterHistory.size > 1 && plannerView != PlannerView.ARCHIVE) {
                                        PreviousSemesterBanner(
                                            active = active,
                                            semesterHistory = semesterHistory,
                                            busy = busy,
                                            onSwitchSemester = { id -> model.switchSemester(id) },
                                            onOpenAllSemesters = { showSemesterSwitcher = true },
                                        )
                                    }
                                    val planSaving by model.planSaving.collectAsStateWithLifecycle()
                                    PlannerScreen(
                                        planSaving = planSaving,
                                        view = plannerView,
                                        onViewChange = { plannerView = it },
                                        addingPlan = addingPlan,
                                        onAddHandled = { addingPlan = false },
                                        state = state,
                                        today = currentDate,
                                        busy = busy,
                                        error = error,
                                        onChange = model::changePlan,
                                        onToggleCompleted = { item -> model.togglePlanCompleted(item) },
                                        clearError = model::clearError,
                                        editClass = {
                                            model.clearTimetableError()
                                            timetableEditorRequest = it
                                        },
                                        focusedPlanId = focusedPlanId,
                                        onClearFocusedPlan = { focusedPlanId = null },
                                        onToggleReminders = ::handleToggleReminders,
                                        onOpenNotificationSettings = ::handleOpenNotificationSettings,
                                        onDismissReminderHint = model::dismissReminderDeniedHint,
                                    )
                                }
                                Tab.PROFILE -> {
                                    ProfileScreen(
                                        settingsOpen = settingsOpen,
                                        onSettingsChange = { settingsOpen = it },
                                        state = state,
                                        semesterHistory = semesterHistory,
                                        widgetDetailsEnabled = widgetDetailsEnabled,
                                        busy = busy,
                                        error = error,
                                        onAppearance = model::chooseAppearance,
                                        onToggleReminders = ::handleToggleReminders,
                                        onOpenNotificationSettings = ::handleOpenNotificationSettings,
                                        onDismissReminderHint = model::dismissReminderDeniedHint,
                                        onToggleWidgetDetails = model::setHomeWidgetDetailsEnabled,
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
                                        onSignOut = { model.forgetAccount() },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            key(tab, active?.id, state.account?.id) {
                val detail = selectedCourseSnapshot
                val showingDetail = detail != null
                val shift = remember { Animatable(0f) }
                var previousDetail by remember { mutableStateOf(showingDetail) }
                LaunchedEffect(showingDetail) {
                    if (previousDetail != showingDetail) {
                        previousDetail = showingDetail
                        shift.snapTo(if (showingDetail) .04f else -.04f)
                        shift.animateTo(0f, tween(105))
                    }
                }
                Box(
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        translationX = shift.value * size.width
                    }.drawWithContent {
                        backdrop.record { this@drawWithContent.drawContent() }
                        drawLayer(backdrop)
                    },
                ) {
                    if (pullEnabled && detail == null) {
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
                            PageScrollBody(detail)
                        }
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            PageScrollBody(detail)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(
    settingsOpen: Boolean,
    onSettingsChange: (Boolean) -> Unit,
    state: DashboardState,
    semesterHistory: List<SemesterHistorySummary>,
    widgetDetailsEnabled: Boolean,
    busy: Boolean,
    error: String?,
    onAppearance: (Appearance) -> Unit,
    onToggleReminders: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDismissReminderHint: () -> Unit,
    onToggleWidgetDetails: (Boolean) -> Unit,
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

    BackHandler(enabled = settingsOpen) { onSettingsChange(false) }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = displayName,
                        style = MsritianTheme.typography.title2,
                        color = colors.text,
                        modifier = Modifier.testTag("profile_display_name"),
                    )
                }
                if (syncedName != null) {
                    HairlineDivider(startIndent = 16.dp)
                    ProfileDetailRow(
                        label = stringResource(R.string.profile_usn_label),
                        value = account.usn,
                        valueModifier = Modifier.testTag("profile_usn_value"),
                    )
                }
                val branch = state.profile?.branch?.trim()?.takeIf { it.isNotEmpty() }
                if (branch != null || semesterText != null) {
                    HairlineDivider(startIndent = 16.dp)
                    ProfileDetailRow(
                        label = stringResource(if (branch != null) R.string.profile_branch_label else R.string.profile_semester_label),
                        value = listOfNotNull(branch, semesterText).joinToString(" "),
                        valueModifier = Modifier.testTag("profile_branch_value"),
                    )
                }
                state.profile?.section?.takeIf { it.isNotBlank() }?.let { section ->
                    HairlineDivider(startIndent = 16.dp)
                    ProfileDetailRow(
                        label = stringResource(R.string.profile_section_label),
                        value = section,
                        valueModifier = Modifier.testTag("profile_section_value"),
                    )
                }
                HairlineDivider(startIndent = 16.dp)
                ProfileDetailRow(
                    label = stringResource(R.string.profile_last_sync_label),
                    value = lastSyncText,
                    valueModifier = Modifier.testTag("profile_last_sync_value"),
                )
                state.portalSyncStatus?.let { sync ->
                    fun summary(status: PortalSectionStatus, count: Int): String = when (status) {
                        PortalSectionStatus.UNAVAILABLE -> if (count == 0) "Unavailable" else "$count saved · unavailable"
                        PortalSectionStatus.PARTIAL -> "$count saved · partial"
                        PortalSectionStatus.AVAILABLE -> "$count saved"
                    }
                    HairlineDivider(startIndent = 16.dp)
                    ProfileDetailRow(
                        label = "Timetable",
                        value = summary(sync.timetableStatus, state.timetable.count { it.source == EntrySource.PORTAL }),
                    )
                    HairlineDivider(startIndent = 16.dp)
                    ProfileDetailRow(
                        label = "Events",
                        value = summary(sync.eventsStatus, state.plans.count { it.source == EntrySource.PORTAL }),
                    )
                }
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
        Text(
            text = if (state.accountLoadError) stringResource(R.string.profile_locked_subtitle)
                else "More profile features are coming soon.",
            style = MsritianTheme.typography.bodySecondary,
            color = colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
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

    if (account != null) {
        key(account.id) { AcademicAlertSettings(account.id) }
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
            widgetDetailsEnabled = widgetDetailsEnabled,
            busy = busy,
            onToggleWidgetDetails = onToggleWidgetDetails,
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
            context.packageManager.getPackageInfo(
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
                .clickable(role = Role.Button) { openFeedbackEmail(context) }
                .padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

private fun openFeedbackEmail(context: Context) {
    val email = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:avinavkaushal9525@gmail.com"))
    try {
        context.startActivity(Intent(email).setPackage("com.google.android.gm"))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(email)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.profile_no_email_app, Toast.LENGTH_SHORT).show()
        }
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
