package dev.msritian.widget

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Binder
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.SizeF
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.Profile
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
import dev.msritian.data.TimetableEntry
import dev.msritian.data.homeBatchEntries
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.PlannerReminderManager
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.activeProfileForAccount
import dev.msritian.ui.belongsToAccount
import dev.msritian.ui.visibleProfilesForAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal object TimetableWidgetIntents {
    const val ACTION_OPEN_HOME = "dev.msritian.widget.OPEN_HOME"
    const val ACTION_OPEN_HOME_TIMETABLE = "dev.msritian.widget.OPEN_HOME_TIMETABLE"
    const val EXTRA_HOME_DATE = "dev.msritian.extra.HOME_DATE"
    const val ACTION_STEP_DAY = "dev.msritian.widget.STEP_TIMETABLE_DAY"
    const val ACTION_TICK_TIMETABLE = "dev.msritian.widget.TICK_TIMETABLE"
    const val EXTRA_DAY_DELTA = "dev.msritian.extra.DAY_DELTA"
    const val EXTRA_REFRESH_SCOPE = "dev.msritian.extra.REFRESH_SCOPE"
    const val REFRESH_SCOPE_TIMETABLE = "timetable"
}

private const val REQUEST_CODE_OPEN_HOME_BASE = 1200
private const val REQUEST_CODE_TICK_ALARM = 1210
private const val REQUEST_CODE_ROW_TEMPLATE_BASE = 2200
private const val REQUEST_CODE_PREV_DAY_BASE = 3200
private const val REQUEST_CODE_NEXT_DAY_BASE = 4200
private const val REQUEST_CODE_OPEN_DATE_BASE = 5200
private const val REQUEST_CODE_TODO_OPEN_BASE = 6200
private const val REQUEST_CODE_TODO_ADD_BASE = 7200
private const val REQUEST_CODE_TODO_TEMPLATE_BASE = 8200
private const val REQUEST_CODE_TODO_MIDNIGHT_ALARM = 9210

internal object TimetableWidgetOffsetStore {
    private fun prefs(context: Context) = context.getSharedPreferences(
        "timetable_widget_state_${PortalSyncEnvironment.databaseName()}",
        Context.MODE_PRIVATE,
    )

    private fun offsetKey(appWidgetId: Int) = "offset_$appWidgetId"
    private fun anchorKey(appWidgetId: Int) = "anchor_$appWidgetId"

    fun readDayOffset(context: Context, appWidgetId: Int, today: LocalDate): Int {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return 0
        val store = prefs(context)
        val todayIso = today.toString()
        val anchor = store.getString(anchorKey(appWidgetId), null)
        if (anchor != todayIso) {
            store.edit {
                putInt(offsetKey(appWidgetId), 0)
                putString(anchorKey(appWidgetId), todayIso)
            }
            return 0
        }
        return clampTimetableDayOffset(store.getInt(offsetKey(appWidgetId), 0))
    }

    fun stepDayOffset(context: Context, appWidgetId: Int, delta: Int, today: LocalDate): Int {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return 0
        val current = readDayOffset(context, appWidgetId, today)
        val next = clampTimetableDayOffset(current + delta)
        if (next != current) {
            prefs(context).edit {
                putInt(offsetKey(appWidgetId), next)
                putString(anchorKey(appWidgetId), today.toString())
            }
        }
        return next
    }

    fun clearOffsets(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        prefs(context).edit {
            for (id in appWidgetIds) {
                remove(offsetKey(id))
                remove(anchorKey(id))
            }
        }
    }

    fun clearAllOffsets(context: Context) {
        prefs(context).edit { clear() }
    }

    fun hasStaleAnchor(context: Context, appWidgetIds: IntArray, today: LocalDate): Boolean {
        if (appWidgetIds.isEmpty()) return false
        val store = prefs(context)
        val todayIso = today.toString()
        for (id in appWidgetIds) {
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) continue
            val anchor = store.getString(anchorKey(id), null)
            if (anchor != null && anchor != todayIso) return true
        }
        return false
    }
}

internal object HomeWidgetManager {
    private val refreshMutex = Mutex()
    private val todoActionMutex = Mutex()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeProfilePrefKey = stringPreferencesKey("active_profile")
    private val cachedDisplays = ConcurrentHashMap<Int, HomeWidgetDisplayModel>()
    private val todoCompletionBatch = TodoCompletionBatch()
    private val timetablePreviewCache = WeakHashMap<View, Pair<PreviewCacheKey, HomeWidgetDisplayModel>>()
    private val todoPreviewCache = WeakHashMap<View, Triple<PreviewCacheKey, TodoWidgetSnapshot, Set<Pair<String, String>>>>()
    @Volatile
    private var cachedTodoState: Pair<LocalDate, TodoWidgetSnapshot>? = null
    @Volatile
    private var cachedTimetableDate: LocalDate? = null

    private val registeredProviderClasses: List<Class<out AppWidgetProvider>> = listOf(
        MsritianHomeWidgetProvider::class.java,
        TodoWidgetProvider::class.java,
    )

    internal sealed interface LoadedWidgetData {
        data object SignedOut : LoadedWidgetData
        data object ReadError : LoadedWidgetData
        data object DeviceLocked : LoadedWidgetData
        data class Ready(
            val accountId: String,
            val profiles: List<Profile>,
            val selectedProfileId: String?,
            val courses: List<CourseSnapshot>,
            val filteredTimetable: List<TimetableEntry>,
            val plans: List<PlanItem>,
            val overrides: List<SmartTimetableOverride>,
            val today: LocalDate,
            val now: LocalDateTime,
            val zoneId: ZoneId,
        ) : LoadedWidgetData
    }

    fun refresh(context: Context) {
        val app = context.applicationContext as? Application ?: return
        refreshScope.launch {
            runCatching { refreshNow(app) }
        }
    }

    suspend fun onSignedOut(context: Context) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            TimetableWidgetOffsetStore.clearAllOffsets(app)
            cachedDisplays.clear()
            cachedTimetableDate = null
            cachedTodoState = null
            refreshNow(app)
        }
    }

    internal fun clearCachedDisplays(appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            cachedDisplays.remove(id)
        }
    }

    internal suspend fun stepWidgetDayAndRefresh(context: Context, appWidgetId: Int, delta: Int) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            val today = LocalDate.now(PortalSyncEnvironment.clock())
            TimetableWidgetOffsetStore.stepDayOffset(app, appWidgetId, delta, today)
            refreshNow(app, scope = WidgetRefreshScope.TimetableIds(setOf(appWidgetId)))
        }
    }

    internal suspend fun loadWidgetAccountData(context: Context): LoadedWidgetData {
        val app = context.applicationContext as? Application ?: return LoadedWidgetData.SignedOut
        if (WidgetRecovery.locked(app)) return LoadedWidgetData.DeviceLocked
        val accountResult = runCatching { PortalAccountStore(app).current() }
        if (accountResult.isFailure) return LoadedWidgetData.ReadError
        val account = accountResult.getOrNull() ?: return LoadedWidgetData.SignedOut

        val prefs = PortalSyncEnvironment.preferences(app).data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()

        val selectedProfileId = prefs[activeProfilePrefKey]
        val db = DashboardModel.sharedDatabase(app)
        val dao = db.academicDao()
        val (profiles, courses, timetable, plans) = db.withTransaction {
            val allProfiles = dao.findAllProfiles()
            val visible = visibleProfilesForAccount(allProfiles, account.id)
            val active = activeProfileForAccount(visible, selectedProfileId)
            if (active == null) {
                Quadruple(allProfiles, emptyList(), emptyList(), emptyList())
            } else {
                val codes = dao.findCourseCodes(active.id)
                val courseList = codes.mapNotNull { code -> dao.findCourse("${active.id}:$code") }
                val ttList = dao.findTimetableForProfile(active.id)
                val planList = dao.findPlansForProfile(active.id)
                Quadruple(allProfiles, courseList, ttList, planList)
            }
        }

        val activeId = activeProfileForAccount(visibleProfilesForAccount(profiles, account.id), selectedProfileId)?.id
        val overrides = if (activeId != null) {
            SmartTimetableStore.loadOverrides(prefs, activeId)
        } else {
            emptyList()
        }
        val settings = app.getSharedPreferences("home_display", Context.MODE_PRIVATE)
        val batch = activeId?.let { settings.getString("lab_batch_$it", null) }
        val clock = PortalSyncEnvironment.clock()
        return LoadedWidgetData.Ready(
            accountId = account.id,
            profiles = profiles,
            selectedProfileId = selectedProfileId,
            courses = courses,
            filteredTimetable = homeBatchEntries(timetable, batch),
            plans = plans,
            overrides = overrides,
            today = LocalDate.now(clock),
            now = LocalDateTime.now(clock),
            zoneId = clock.zone,
        )
    }

    internal fun snapshotFromLoaded(loaded: LoadedWidgetData, dayOffset: Int): HomeWidgetSnapshot =
        when (loaded) {
            LoadedWidgetData.SignedOut -> HomeWidgetSnapshot.SignedOut
            LoadedWidgetData.ReadError -> HomeWidgetSnapshot.ReadError
            LoadedWidgetData.DeviceLocked -> HomeWidgetSnapshot.DeviceLocked
            is LoadedWidgetData.Ready -> buildHomeWidgetSnapshot(
                accountId = loaded.accountId,
                accountLockedOrError = false,
                profiles = loaded.profiles,
                selectedProfileId = loaded.selectedProfileId,
                courses = loaded.courses,
                timetable = loaded.filteredTimetable,
                plans = loaded.plans,
                today = loaded.today,
                now = loaded.now,
                overrides = loaded.overrides,
                dayOffset = dayOffset,
                zoneId = loaded.zoneId,
            )
        }

    suspend fun resolveCurrentSnapshot(context: Context, dayOffset: Int = 0): HomeWidgetSnapshot {
        val loaded = loadWidgetAccountData(context)
        return snapshotFromLoaded(loaded, dayOffset)
    }

    internal fun todoSnapshotFromLoaded(loaded: LoadedWidgetData): TodoWidgetSnapshot =
        when (loaded) {
            LoadedWidgetData.SignedOut -> TodoWidgetSnapshot.SignedOut
            LoadedWidgetData.ReadError -> TodoWidgetSnapshot.ReadError
            LoadedWidgetData.DeviceLocked -> TodoWidgetSnapshot.DeviceLocked
            is LoadedWidgetData.Ready -> buildTodoWidgetSnapshot(
                accountId = loaded.accountId,
                accountLockedOrError = false,
                profiles = loaded.profiles,
                selectedProfileId = loaded.selectedProfileId,
                courses = loaded.courses,
                plans = loaded.plans,
                today = loaded.today,
                maxItems = Int.MAX_VALUE,
            )
        }

    suspend fun resolveTodoSnapshot(context: Context): TodoWidgetSnapshot {
        val loaded = try {
            loadWidgetAccountData(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LoadedWidgetData.ReadError
        }
        val today = (loaded as? LoadedWidgetData.Ready)?.today
            ?: LocalDate.now(PortalSyncEnvironment.clock())
        return todoSnapshotFromLoaded(loaded).also {
            cachedTodoState = today to it
        }
    }

    // Android 11 can retain an empty remote adapter across service process death.
    // Rebind once per process, keeping identity stable during ordinary refreshes.
    private val legacyAdapterEpoch by lazy { android.os.SystemClock.elapsedRealtimeNanos() }

    internal fun timetableAdapterUri(
        appWidgetId: Int,
        display: HomeWidgetDisplayModel,
    ) = (
        "msritian://widget-timetable/${if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) 0 else appWidgetId}" +
            "?date=${display.selectedDateIso.orEmpty()}&scroll=${display.scrollTargetIndex}"
        ).toUri()

    internal fun todoAdapterUri(
        appWidgetId: Int,
        compact: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
        epoch: Long = legacyAdapterEpoch,
    ) = run {
        val safeId = if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) 0 else appWidgetId
        val mode = if (compact) "compact" else "standard"
        val base = "msritian://todo-widget/$safeId/$mode"
        (if (sdkInt < 31) "$base/$epoch" else base).toUri()
    }

    private val pendingTodos = ConcurrentHashMap<Pair<String, String>, Long>()
    private val todoCompletionTokens = AtomicLong(1L)

    internal fun cachedTodoItems(context: Context): List<TodoWidgetItem> {
        val cached = cachedTodoState
        if (cached == null && Build.VERSION.SDK_INT < 31) {
            // Android 11 can rebind the collection before the process cache is warm.
            // Return the stored rows on this factory callback, then refresh the header.
            val token = Binder.clearCallingIdentity()
            try {
                val snapshot = runBlocking(Dispatchers.IO) {
                    refreshMutex.withLock { cachedTodoState?.second ?: resolveTodoSnapshot(context) }
                }
                refresh(context)
                return (snapshot as? TodoWidgetSnapshot.Todo)?.items.orEmpty().take(TODO_WIDGET_MAX_ITEMS)
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }
        if (cached == null) {
            refresh(context)
            return emptyList()
        }
        return (cached.second as? TodoWidgetSnapshot.Todo)?.items.orEmpty().take(TODO_WIDGET_MAX_ITEMS)
    }

    private fun scheduleTodoReconciliation(context: Context) {
        val app = context.applicationContext as? Application ?: return
        refreshScope.launch {
            runCatching { refreshNow(app, scope = WidgetRefreshScope.TodoOnly) }
        }
    }

    private fun scheduleReminderReconciliation(context: Context) {
        val app = context.applicationContext as? Application ?: return
        refreshScope.launch {
            runCatching { PlannerReminderManager.reconcile(app) }
        }
    }

    // Both controls dispatch the same profile and item identity.
    internal suspend fun completeTodoItem(context: Context, profileId: String, itemId: String): Boolean {
        val app = context.applicationContext as? Application ?: return false
        val key = profileId to itemId
        val token = todoCompletionTokens.getAndIncrement()
        val useBatch = Build.VERSION.SDK_INT >= 31
        val delayMs = if (useBatch && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            TODO_COMPLETION_VISUAL_DELAY_MS
        } else {
            0L
        }
        return runConfirmedTodoCompletion(
            key = key,
            pendingTodos = pendingTodos,
            token = token,
            batch = todoCompletionBatch,
            useBatch = useBatch,
            delayMs = delayMs,
            nowMs = SystemClock::elapsedRealtime,
            delay = { ms -> kotlinx.coroutines.delay(ms) },
            commit = { onCommitted -> commitTodo(app, profileId, itemId, onCommitted) },
            withRefreshLock = { block -> refreshMutex.withLock { block() } },
            refreshTodoLocked = {
                withContext(Dispatchers.IO) {
                    refreshNowLocked(app, retryIndex = 0, scope = WidgetRefreshScope.TodoOnly)
                }
            },
            refreshTodo = { refreshNow(app, scope = WidgetRefreshScope.TodoOnly) },
            reconcileReminders = { PlannerReminderManager.reconcile(app) },
            scheduleTodoReconcile = { scheduleTodoReconciliation(app) },
            scheduleReminderReconcile = { scheduleReminderReconciliation(app) },
        )
    }

    private suspend fun commitTodo(
        context: Context,
        profileId: String,
        itemId: String,
        onCommitted: () -> Unit = {},
    ): Boolean {
        val app = context.applicationContext as? Application ?: return false
        if (profileId.isBlank() || itemId.isBlank()) return false
        return withContext(Dispatchers.IO) {
            todoActionMutex.withLock {
                val account = runCatching { PortalAccountStore(app).current() }.getOrNull()
                    ?: return@withLock false
                val prefs = PortalSyncEnvironment.preferences(app).data
                    .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
                    .first()
                val selectedProfileId = prefs[activeProfilePrefKey]
                val db = DashboardModel.sharedDatabase(app)
                val dao = db.academicDao()
                val targetPlan = db.withTransaction {
                    val visible = visibleProfilesForAccount(dao.findAllProfiles(), account.id)
                    val active = activeProfileForAccount(visible, selectedProfileId)
                        ?: return@withTransaction null
                    if (active.id != profileId || active.demo || !active.belongsToAccount(account.id)) {
                        return@withTransaction null
                    }
                    val existing = dao.findPlan(profileId, itemId) ?: return@withTransaction null
                    if (existing.completed || existing.source == EntrySource.PORTAL) {
                        return@withTransaction null
                    }
                    existing
                } ?: return@withLock false

                PlannerReminderManager.mutate {
                    DashboardModel.sharedRepository(app).setPlanCompleted(profileId, targetPlan.id, true)
                }
                onCommitted()
                true
            }
        }
    }

    internal suspend fun resolveDisplayForWidget(context: Context, appWidgetId: Int): HomeWidgetDisplayModel {
        val clock = PortalSyncEnvironment.clock()
        val today = LocalDate.now(clock)
        val offset = TimetableWidgetOffsetStore.readDayOffset(context, appWidgetId, today)
        val snapshot = try {
            resolveCurrentSnapshot(context, offset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            HomeWidgetSnapshot.ReadError
        }
        return formatHomeWidgetDisplayModel(snapshot).also {
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                cachedDisplays[appWidgetId] = it
            }
        }
    }

    internal fun cachedOrResolveDisplay(context: Context, appWidgetId: Int): HomeWidgetDisplayModel {
        cachedDisplays[appWidgetId]?.let { return it }
        return runBlocking { resolveDisplayForWidget(context, appWidgetId) }
    }

    suspend fun refreshNow(
        context: Context,
        retryIndex: Int = 0,
        scope: WidgetRefreshScope = WidgetRefreshScope.All,
    ) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                refreshNowLocked(app, retryIndex, scope)
            }
        }
    }

    private suspend fun refreshNowLocked(
        app: Application,
        retryIndex: Int,
        scope: WidgetRefreshScope,
    ) {
        val manager = AppWidgetManager.getInstance(app) ?: return
        val timetableIds = manager.getAppWidgetIds(
            ComponentName(app, MsritianHomeWidgetProvider::class.java),
        ) ?: IntArray(0)
        val todoIds = manager.getAppWidgetIds(
            ComponentName(app, TodoWidgetProvider::class.java),
        ) ?: IntArray(0)

        if (timetableIds.isEmpty()) {
            cachedDisplays.clear()
            cachedTimetableDate = null
        } else {
            cachedDisplays.keys.retainAll(timetableIds.toHashSet())
        }

        val loaded = if (needsWidgetDataLoad(timetableIds, todoIds)) {
            try {
                loadWidgetAccountData(app)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LoadedWidgetData.ReadError
            }
        } else {
            null
        }

        val hidden = loaded == LoadedWidgetData.DeviceLocked || loaded == LoadedWidgetData.ReadError
        val recoveryActiveOrChanged = runCatching {
            WidgetRecovery.update(app, hidden, retryIndex)
        }.getOrDefault(true)
        val today = (loaded as? LoadedWidgetData.Ready)?.today
            ?: LocalDate.now(PortalSyncEnvironment.clock())
        val forceAll = recoveryActiveOrChanged ||
            loaded == null ||
            loaded == LoadedWidgetData.SignedOut ||
            retryIndex > 0
        val previousTodoState = cachedTodoState
        val timetableAnchorRolledOver = TimetableWidgetOffsetStore.hasStaleAnchor(app, timetableIds, today)
        val plan = resolveWidgetRefreshTargets(
            requested = scope,
            allTimetableIds = timetableIds,
            allTodoIds = todoIds,
            forceAll = forceAll,
            cachedTodoDate = previousTodoState?.first,
            today = today,
            cachedTimetableDate = cachedTimetableDate,
            timetableDayRolledOver = timetableAnchorRolledOver,
        )

        if (plan.timetableIds.isNotEmpty() && loaded != null) {
            var nextBoundaryMillis: Long? = null

            for (appWidgetId in plan.timetableIds) {
                val offset = TimetableWidgetOffsetStore.readDayOffset(app, appWidgetId, today)
                val snapshot = snapshotFromLoaded(loaded, offset)
                if (snapshot is HomeWidgetSnapshot.TimetableDay && snapshot.hasSyncedSemester) {
                    val candidate = snapshot.nextRefreshAtMillis
                    if (candidate != null && (nextBoundaryMillis == null || candidate < nextBoundaryMillis)) {
                        nextBoundaryMillis = candidate
                    }
                }
                val display = formatHomeWidgetDisplayModel(snapshot)
                cachedDisplays[appWidgetId] = display
                val views = buildRemoteViewsForWidget(app, appWidgetId, display)
                manager.updateAppWidget(appWidgetId, views)
                if (display.rows.isNotEmpty()) {
                    @Suppress("DEPRECATION")
                    manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_timetable_list)
                }
            }
            if (plan.timetableIds.size == timetableIds.size) {
                cachedTimetableDate = today
            }

            if (plan.updateTimetableAlarm) {
                if (nextBoundaryMillis != null) {
                    scheduleNextTransitionAlarm(app, nextBoundaryMillis)
                } else {
                    cancelTransitionAlarm(app)
                }
            }
        } else if (timetableIds.isEmpty() || (plan.updateTimetableAlarm && loaded == null)) {
            cancelTransitionAlarm(app)
        }

        if (plan.todoIds.isNotEmpty() && loaded != null) {
            val todoSnapshot = todoSnapshotFromLoaded(loaded)
            val effectiveTodoIds = resolveEffectiveTodoRefreshIds(
                plannedTodoIds = plan.todoIds,
                allTodoIds = todoIds,
                previousCachedTodoState = previousTodoState,
                today = today,
                nextSnapshot = todoSnapshot,
            )
            cachedTodoState = today to todoSnapshot
            for (appWidgetId in effectiveTodoIds) {
                val views = buildTodoRemoteViewsForWidget(app, appWidgetId, todoSnapshot)
                manager.updateAppWidget(appWidgetId, views)
            }
            if (todoSnapshot is TodoWidgetSnapshot.Todo && todoSnapshot.items.isNotEmpty()) {
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(effectiveTodoIds, R.id.todo_widget_list)
            }
            if (plan.updateTodoAlarm) {
                val clock = PortalSyncEnvironment.clock()
                val nextMidnightMillis = LocalDate.now(clock)
                    .plusDays(1)
                    .atStartOfDay(clock.zone)
                    .toInstant()
                    .toEpochMilli() + 1_000L
                scheduleTodoMidnightAlarm(app, nextMidnightMillis)
            }
        } else if (todoIds.isEmpty()) {
            cachedTodoState = null
            cancelTodoMidnightAlarm(app)
        }

        for (providerClass in registeredProviderClasses) {
            if (providerClass == MsritianHomeWidgetProvider::class.java ||
                providerClass == TodoWidgetProvider::class.java
            ) {
                continue
            }
            val ids = manager.getAppWidgetIds(ComponentName(app, providerClass))
            if (ids != null && ids.isNotEmpty()) {
                val updateIntent = Intent(app, providerClass).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                app.sendBroadcast(updateIntent)
            }
        }
    }

    internal fun buildRemoteViews(
        context: Context,
        appWidgetIds: IntArray,
        display: HomeWidgetDisplayModel,
    ): RemoteViews {
        val widgetId = appWidgetIds.firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        return buildRemoteViewsForWidget(context, widgetId, display)
    }

    internal fun buildRemoteViewsForWidget(
        context: Context,
        appWidgetId: Int,
        display: HomeWidgetDisplayModel,
    ): RemoteViews {
        val safeId = if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) 0 else appWidgetId

        val openHomeIntent = Intent(context, MainActivity::class.java).apply {
            action = TimetableWidgetIntents.ACTION_OPEN_HOME
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = "msritian://widget-open-home/$safeId".toUri()
        }
        val openHomePending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_HOME_BASE + safeId,
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openDateIntent = Intent(context, MainActivity::class.java).apply {
            action = if (display.selectedDateIso != null) {
                TimetableWidgetIntents.ACTION_OPEN_HOME_TIMETABLE
            } else {
                TimetableWidgetIntents.ACTION_OPEN_HOME
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = "msritian://widget-open-date/$safeId".toUri()
            display.selectedDateIso?.let { putExtra(TimetableWidgetIntents.EXTRA_HOME_DATE, it) }
        }
        val openDatePending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_DATE_BASE + safeId,
            openDateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Android 14 requires an explicit component on FLAG_MUTABLE PendingIntent templates so
        // collection rows can safely fill in EXTRA_HOME_DATE without a background-launch bounce.
        val rowTemplatePending = if (display.rows.isNotEmpty()) {
            val rowTemplateIntent = Intent(context, MainActivity::class.java).apply {
                action = TimetableWidgetIntents.ACTION_OPEN_HOME_TIMETABLE
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                data = "msritian://widget-timetable-row/$safeId".toUri()
                display.selectedDateIso?.let { putExtra(TimetableWidgetIntents.EXTRA_HOME_DATE, it) }
            }
            PendingIntent.getActivity(
                context,
                REQUEST_CODE_ROW_TEMPLATE_BASE + safeId,
                rowTemplateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        } else {
            null
        }

        val prevPending = if (display.showChevrons) {
            stepDayPendingIntent(
                context = context,
                appWidgetId = safeId,
                delta = if (display.canStepPrev) -1 else 0,
                requestCode = REQUEST_CODE_PREV_DAY_BASE + safeId,
            )
        } else {
            null
        }
        val nextPending = if (display.showChevrons) {
            stepDayPendingIntent(
                context = context,
                appWidgetId = safeId,
                delta = if (display.canStepNext) 1 else 0,
                requestCode = REQUEST_CODE_NEXT_DAY_BASE + safeId,
            )
        } else {
            null
        }

        return sizedWidget(context, appWidgetId) { compact ->
            if (compact) {
                renderCompact(context, display).apply {
                    setOnClickPendingIntent(R.id.widget_root, openDatePending)
                }
            } else {
                renderListWidget(context, display).apply {
                    setOnClickPendingIntent(R.id.widget_header_tap, openHomePending)
                    setOnClickPendingIntent(R.id.widget_empty_container, openDatePending)
                    if (display.showChevrons) {
                        prevPending?.let { setOnClickPendingIntent(R.id.widget_prev_day, it) }
                        nextPending?.let { setOnClickPendingIntent(R.id.widget_next_day, it) }
                    }
                    if (display.rows.isNotEmpty()) {
                        val adapterIntent = Intent(context, TimetableWidgetService::class.java).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            data = timetableAdapterUri(appWidgetId, display)
                        }
                        @Suppress("DEPRECATION")
                        setRemoteAdapter(R.id.widget_timetable_list, adapterIntent)
                        rowTemplatePending?.let { setPendingIntentTemplate(R.id.widget_timetable_list, it) }
                        setScrollPosition(R.id.widget_timetable_list, display.scrollTargetIndex)
                    }
                }
            }
        }
    }

    private fun sizedWidget(
        context: Context,
        appWidgetId: Int,
        render: (compact: Boolean) -> RemoteViews,
    ): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            val compactViews = render(true)
            val listViews = render(false)
            val variants = buildMap<SizeF, RemoteViews>(WidgetSize.entries.size) {
                for (size in WidgetSize.entries) {
                    put(
                        SizeF(size.width, size.height),
                        when (size) {
                            WidgetSize.COMPACT -> compactViews
                            WidgetSize.STANDARD -> listViews
                            else -> RemoteViews(listViews)
                        },
                    )
                }
            }
            return RemoteViews(variants)
        }

        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        val narrow = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val portraitCompact = legacyWidgetCompact(narrow, wide)
        val landscapeCompact = legacyWidgetCompact(wide, narrow)
        return if (portraitCompact == landscapeCompact) render(portraitCompact)
        else RemoteViews(render(landscapeCompact), render(portraitCompact))
    }

    private fun stepDayPendingIntent(
        context: Context,
        appWidgetId: Int,
        delta: Int,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, TimetableWidgetActionReceiver::class.java).apply {
            action = TimetableWidgetIntents.ACTION_STEP_DAY
            data = "msritian://widget-step/$appWidgetId/$delta".toUri()
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(TimetableWidgetIntents.EXTRA_DAY_DELTA, delta)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private enum class WidgetSize(
        val width: Float,
        val height: Float,
    ) {
        COMPACT(110f, 110f),
        STANDARD(WIDGET_LIST_WIDTH_DP.toFloat(), 110f),
        TALL(212f, 196f),
        LARGE(288f, 222f),
        EXPANDED(340f, 258f),
    }

    private fun renderListWidget(
        context: Context,
        display: HomeWidgetDisplayModel,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.msritian_home_widget).apply {
        setTextViewText(R.id.widget_header_day, display.headerDayLabel)
        setTextViewText(R.id.widget_header_date, display.headerDateText.orEmpty())
        setViewVisibility(
            R.id.widget_header_date,
            if (display.headerDateText.isNullOrBlank()) View.GONE else View.VISIBLE,
        )

        if (display.showChevrons) {
            setViewVisibility(R.id.widget_prev_day, View.VISIBLE)
            setViewVisibility(R.id.widget_next_day, View.VISIBLE)
            setBoolean(R.id.widget_prev_day, "setEnabled", display.canStepPrev)
            setInt(R.id.widget_prev_day, "setImageAlpha", if (display.canStepPrev) 255 else 64)
            setBoolean(R.id.widget_next_day, "setEnabled", display.canStepNext)
            setInt(R.id.widget_next_day, "setImageAlpha", if (display.canStepNext) 255 else 64)
        } else {
            setViewVisibility(R.id.widget_prev_day, View.GONE)
            setViewVisibility(R.id.widget_next_day, View.GONE)
        }

        if (display.rows.isNotEmpty()) {
            setViewVisibility(R.id.widget_timetable_list, View.VISIBLE)
            setViewVisibility(R.id.widget_empty_container, View.GONE)
        } else {
            setViewVisibility(R.id.widget_timetable_list, View.GONE)
            setViewVisibility(R.id.widget_empty_container, View.VISIBLE)
            setTextViewText(R.id.widget_empty_title, display.emptyTitle.orEmpty())
            setTextViewText(R.id.widget_empty_subtitle, display.emptySubtitle.orEmpty())
            setViewVisibility(
                R.id.widget_empty_subtitle,
                if (display.emptySubtitle.isNullOrBlank()) View.GONE else View.VISIBLE,
            )
        }
    }

    internal fun renderCompact(
        context: Context,
        display: HomeWidgetDisplayModel,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.msritian_home_widget_compact).apply {
        setTextViewText(R.id.widget_compact_header, display.headerDayLabel)
        val card = display.compactCard
        if (card != null) {
            setViewVisibility(R.id.widget_compact_card, View.VISIBLE)
            setViewVisibility(R.id.widget_empty_container, View.GONE)
            setTextViewText(R.id.widget_compact_kicker, card.kickerText)
            setTextViewText(R.id.widget_compact_course, card.courseName)
            setTextViewText(R.id.widget_compact_detail, card.detailText)
            if (card.footerText != null) {
                setViewVisibility(R.id.widget_compact_divider, View.VISIBLE)
                setViewVisibility(R.id.widget_compact_footer, View.VISIBLE)
                setTextViewText(R.id.widget_compact_footer, card.footerText)
            } else {
                setViewVisibility(R.id.widget_compact_divider, View.GONE)
                setViewVisibility(R.id.widget_compact_footer, View.GONE)
            }
        } else {
            setViewVisibility(R.id.widget_compact_card, View.GONE)
            setViewVisibility(R.id.widget_empty_container, View.VISIBLE)
            setTextViewText(R.id.widget_empty_title, display.compactEmptyTitle.orEmpty())
            setTextViewText(R.id.widget_empty_subtitle, display.compactEmptySubtitle.orEmpty())
            setViewVisibility(
                R.id.widget_empty_subtitle,
                if (display.compactEmptySubtitle.isNullOrBlank()) View.GONE else View.VISIBLE,
            )
        }
    }

    private fun alphaColor(color: Int, factor: Float): Int = Color.argb(
        (Color.alpha(color) * factor).toInt().coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color),
    )

    internal fun bindTimetableRowRemoteViews(
        context: Context,
        rowViews: RemoteViews,
        row: TimetableWidgetRowDisplay,
        isLast: Boolean,
    ) {
        val textColor = context.getColor(R.color.widget_text)
        val mutedColor = context.getColor(R.color.widget_muted)
        val accentColor = context.getColor(R.color.widget_accent)
        val displayTextColor = if (row.isDimmed) alphaColor(textColor, 0.45f) else textColor
        val displayMutedColor = if (row.isDimmed) alphaColor(mutedColor, 0.45f) else mutedColor
        rowViews.setViewVisibility(
            R.id.widget_row_live_bar,
            if (row.isLive) View.VISIBLE else View.INVISIBLE,
        )
        rowViews.setTextViewText(R.id.widget_row_start_time, row.startTimeText)
        rowViews.setTextColor(R.id.widget_row_start_time, if (row.isLive) accentColor else displayTextColor)
        rowViews.setTextViewText(R.id.widget_row_end_time, row.endTimeText)
        rowViews.setTextColor(R.id.widget_row_end_time, displayMutedColor)
        rowViews.setTextViewText(R.id.widget_row_course_name, row.courseName)
        rowViews.setTextColor(R.id.widget_row_course_name, displayTextColor)
        if (row.subtitle != null) {
            rowViews.setViewVisibility(R.id.widget_row_subtitle, View.VISIBLE)
            rowViews.setTextViewText(R.id.widget_row_subtitle, row.subtitle)
            rowViews.setTextColor(R.id.widget_row_subtitle, displayMutedColor)
        } else {
            rowViews.setViewVisibility(R.id.widget_row_subtitle, View.GONE)
        }
        if (row.statusLabel != null) {
            rowViews.setViewVisibility(R.id.widget_row_status, View.VISIBLE)
            rowViews.setTextViewText(R.id.widget_row_status, row.statusLabel)
        } else {
            rowViews.setViewVisibility(R.id.widget_row_status, View.GONE)
        }
        rowViews.setViewVisibility(R.id.widget_row_divider, if (isLast) View.GONE else View.VISIBLE)
    }

    internal fun timetableViews(context: Context, display: HomeWidgetDisplayModel): RemoteViews =
        renderListWidget(context, display)

    private data class PreviewCacheKey(
        val uiMode: Int,
        val fontScale: Float,
        val densityDpi: Int,
        val locales: String,
    )

    private fun previewCacheKey(context: Context): PreviewCacheKey {
        val config = context.resources.configuration
        return PreviewCacheKey(
            uiMode = config.uiMode,
            fontScale = config.fontScale,
            densityDpi = config.densityDpi,
            locales = config.locales.toLanguageTags(),
        )
    }

    internal fun applyPreview(parent: ViewGroup, display: HomeWidgetDisplayModel) {
        val cacheKey = previewCacheKey(parent.context)
        val existingRoot = parent.getChildAt(0)
        val previous = existingRoot?.let { timetablePreviewCache[it] }
        if (existingRoot != null && existingRoot.id == R.id.widget_root && previous != null &&
            previous.first == cacheKey && previous.second == display
        ) {
            val listView = existingRoot.findViewById<ListView>(R.id.widget_timetable_list)
            if (listView != null && (display.rows.isEmpty()) == (listView.adapter == null)) {
                return
            }
        }
        val views = timetableViews(parent.context, display)
        val canReapply = existingRoot != null &&
            existingRoot.id == R.id.widget_root &&
            previous != null &&
            previous.first == cacheKey
        val root = if (canReapply) {
            existingRoot.also { views.reapply(parent.context, it) }
        } else {
            existingRoot?.let { timetablePreviewCache.remove(it) }
            parent.removeAllViews()
            views.apply(parent.context, parent).also { parent.addView(it) }
        }
        timetablePreviewCache[root] = cacheKey to display
        val listView = root.findViewById<ListView>(R.id.widget_timetable_list) ?: return
        if (display.rows.isNotEmpty()) {
            listView.isNestedScrollingEnabled = true
            val existingAdapter = listView.adapter as? PreviewTimetableAdapter
            val previousDisplay = previous?.second
            val shouldResetSelection = if (existingAdapter != null && existingAdapter.matches(cacheKey)) {
                existingAdapter.updateRows(display.rows)
                previousDisplay == null ||
                    previousDisplay.rows.isEmpty() ||
                    previousDisplay.selectedDateIso != display.selectedDateIso ||
                    previousDisplay.scrollTargetIndex != display.scrollTargetIndex
            } else {
                listView.adapter = PreviewTimetableAdapter(parent.context, cacheKey, display.rows)
                true
            }
            if (shouldResetSelection) {
                listView.setSelection(display.scrollTargetIndex.coerceIn(0, display.rows.lastIndex))
            }
        } else if (listView.adapter != null) {
            listView.adapter = null
        }
    }

    private class TimetableRowHolder(val root: View) {
        private val liveBar: ImageView = root.findViewById(R.id.widget_row_live_bar)
        private val startTime: TextView = root.findViewById(R.id.widget_row_start_time)
        private val endTime: TextView = root.findViewById(R.id.widget_row_end_time)
        private val courseName: TextView = root.findViewById(R.id.widget_row_course_name)
        private val subtitle: TextView = root.findViewById(R.id.widget_row_subtitle)
        private val status: TextView = root.findViewById(R.id.widget_row_status)
        private val divider: ImageView = root.findViewById(R.id.widget_row_divider)

        fun bind(
            row: TimetableWidgetRowDisplay,
            isLast: Boolean,
            textColor: Int,
            accentColor: Int,
            dimmedTextColor: Int,
            mutedColor: Int,
            dimmedMutedColor: Int,
        ) {
            val displayTextColor = if (row.isDimmed) dimmedTextColor else textColor
            val displayMutedColor = if (row.isDimmed) dimmedMutedColor else mutedColor
            liveBar.visibility = if (row.isLive) View.VISIBLE else View.INVISIBLE
            startTime.text = row.startTimeText
            startTime.setTextColor(if (row.isLive) accentColor else displayTextColor)
            endTime.text = row.endTimeText
            endTime.setTextColor(displayMutedColor)
            courseName.text = row.courseName
            courseName.setTextColor(displayTextColor)
            if (row.subtitle != null) {
                subtitle.visibility = View.VISIBLE
                subtitle.text = row.subtitle
                subtitle.setTextColor(displayMutedColor)
            } else {
                subtitle.visibility = View.GONE
            }
            if (row.statusLabel != null) {
                status.visibility = View.VISIBLE
                status.text = row.statusLabel
            } else {
                status.visibility = View.GONE
            }
            divider.visibility = if (isLast) View.GONE else View.VISIBLE
        }
    }

    private class PreviewTimetableAdapter(
        context: Context,
        private val cacheKey: PreviewCacheKey,
        initialRows: List<TimetableWidgetRowDisplay>,
    ) : BaseAdapter() {
        private val inflater = LayoutInflater.from(context)
        private val textColor = context.getColor(R.color.widget_text)
        private val mutedColor = context.getColor(R.color.widget_muted)
        private val accentColor = context.getColor(R.color.widget_accent)
        private val dimmedTextColor = alphaColor(textColor, 0.45f)
        private val dimmedMutedColor = alphaColor(mutedColor, 0.45f)
        private var rows: List<TimetableWidgetRowDisplay> = initialRows

        fun matches(key: PreviewCacheKey): Boolean = cacheKey == key

        fun updateRows(nextRows: List<TimetableWidgetRowDisplay>) {
            if (rows == nextRows) return
            rows = nextRows
            notifyDataSetChanged()
        }

        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): TimetableWidgetRowDisplay = rows[position]
        override fun getItemId(position: Int): Long = rows[position].stableId
        override fun hasStableIds(): Boolean = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder = (convertView?.tag as? TimetableRowHolder) ?: run {
                val view = inflater.inflate(R.layout.msritian_home_widget_row, parent, false)
                TimetableRowHolder(view).also { view.tag = it }
            }
            holder.bind(
                row = rows[position],
                isLast = position == rows.lastIndex,
                textColor = textColor,
                accentColor = accentColor,
                dimmedTextColor = dimmedTextColor,
                mutedColor = mutedColor,
                dimmedMutedColor = dimmedMutedColor,
            )
            return holder.root
        }
    }

    internal fun scheduleNextTransitionAlarm(context: Context, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = transitionAlarmPendingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            ?: return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAtMillis, pending)
    }

    internal fun cancelTransitionAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = transitionAlarmPendingIntent(context, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    private fun transitionAlarmPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, TimetableWidgetActionReceiver::class.java)
            .setAction(TimetableWidgetIntents.ACTION_TICK_TIMETABLE)
            .putExtra(
                TimetableWidgetIntents.EXTRA_REFRESH_SCOPE,
                TimetableWidgetIntents.REFRESH_SCOPE_TIMETABLE,
            )
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TICK_ALARM,
            intent,
            flags,
        )
    }

    fun canRequestPin(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return manager.isRequestPinAppWidgetSupported
    }

    fun requestPinWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, MsritianHomeWidgetProvider::class.java)
        return manager.requestPinAppWidget(provider, null, null)
    }

    fun requestPinTodoWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, TodoWidgetProvider::class.java)
        return manager.requestPinAppWidget(provider, null, null)
    }

    internal fun buildTodoRemoteViewsForWidget(
        context: Context,
        appWidgetId: Int,
        snapshot: TodoWidgetSnapshot,
    ): RemoteViews {
        val safeId = if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) 0 else appWidgetId
        val unlocked = snapshot is TodoWidgetSnapshot.Todo

        val openIntent = Intent(context, MainActivity::class.java).apply {
            if (unlocked) {
                action = TodoWidgetIntents.ACTION_OPEN_PLANNER
                data = "msritian://todo-open/$safeId".toUri()
            } else {
                data = "msritian://todo-open-locked/$safeId".toUri()
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_TODO_OPEN_BASE + safeId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val addPending = if (snapshot is TodoWidgetSnapshot.Todo) {
            val addIntent = Intent(context, MainActivity::class.java).apply {
                action = TodoWidgetIntents.ACTION_ADD_TODO
                data = "msritian://todo-add/$safeId".toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            PendingIntent.getActivity(
                context,
                REQUEST_CODE_TODO_ADD_BASE + safeId,
                addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            null
        }

        // Android 14 requires an explicit component on FLAG_MUTABLE templates; leave action null
        // so collection fill-in intents populate either complete or open actions cleanly.
        val templatePending = if (snapshot is TodoWidgetSnapshot.Todo && snapshot.items.isNotEmpty()) {
            val templateIntent = Intent(context, TodoWidgetActionActivity::class.java).apply {
                data = "msritian://todo-row-template/$safeId".toUri()
            }
            PendingIntent.getActivity(
                context,
                REQUEST_CODE_TODO_TEMPLATE_BASE + safeId,
                templateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        } else {
            null
        }

        return sizedWidget(context, appWidgetId) { compact ->
            renderTodoWidget(context, snapshot, compact).apply {
                setOnClickPendingIntent(R.id.todo_widget_header_tap, openPending)
                if (snapshot is TodoWidgetSnapshot.Todo) {
                    addPending?.let { setOnClickPendingIntent(R.id.todo_widget_add_button, it) }
                    if (snapshot.items.isNotEmpty()) {
                        val adapterIntent = Intent(context, TodoWidgetService::class.java).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            putExtra(TodoWidgetIntents.EXTRA_COMPACT, compact)
                            data = todoAdapterUri(appWidgetId, compact)
                        }
                        @Suppress("DEPRECATION")
                        setRemoteAdapter(R.id.todo_widget_list, adapterIntent)
                        templatePending?.let { setPendingIntentTemplate(R.id.todo_widget_list, it) }
                    } else {
                        setOnClickPendingIntent(R.id.todo_widget_empty, openPending)
                        addPending?.let { setOnClickPendingIntent(R.id.todo_widget_empty_add, it) }
                    }
                } else {
                    setOnClickPendingIntent(R.id.todo_widget_root, openPending)
                    setOnClickPendingIntent(R.id.todo_widget_empty, openPending)
                }
            }
        }
    }

    internal fun renderTodoWidget(
        context: Context,
        snapshot: TodoWidgetSnapshot,
        compact: Boolean = false,
    ): RemoteViews {
        val layoutRes = if (compact) R.layout.todo_widget_compact else R.layout.todo_widget
        return RemoteViews(context.packageName, layoutRes).apply {
            when (snapshot) {
                TodoWidgetSnapshot.SignedOut -> {
                    setViewVisibility(R.id.todo_widget_count, View.GONE)
                    setViewVisibility(R.id.todo_widget_add_button, View.GONE)
                    setViewVisibility(R.id.todo_widget_list, View.GONE)
                    setViewVisibility(R.id.todo_widget_empty, View.VISIBLE)
                    setViewVisibility(R.id.todo_widget_empty_icon, View.GONE)
                    setTextViewText(
                        R.id.todo_widget_empty_title,
                        context.getString(R.string.todo_widget_signed_out_title),
                    )
                    setViewVisibility(R.id.todo_widget_empty_subtitle, View.VISIBLE)
                    setTextViewText(
                        R.id.todo_widget_empty_subtitle,
                        context.getString(R.string.todo_widget_signed_out_subtitle),
                    )
                    setViewVisibility(R.id.todo_widget_empty_add, View.GONE)
                }

                TodoWidgetSnapshot.ReadError, TodoWidgetSnapshot.DeviceLocked -> {
                    val failed = snapshot == TodoWidgetSnapshot.ReadError
                    setViewVisibility(R.id.todo_widget_count, View.GONE)
                    setViewVisibility(R.id.todo_widget_add_button, View.GONE)
                    setViewVisibility(R.id.todo_widget_list, View.GONE)
                    setViewVisibility(R.id.todo_widget_empty, View.VISIBLE)
                    setViewVisibility(R.id.todo_widget_empty_icon, View.GONE)
                    setTextViewText(
                        R.id.todo_widget_empty_title,
                        context.getString(if (failed) R.string.todo_widget_error_title else R.string.todo_widget_locked_title),
                    )
                    setViewVisibility(R.id.todo_widget_empty_subtitle, View.VISIBLE)
                    setTextViewText(
                        R.id.todo_widget_empty_subtitle,
                        context.getString(if (failed) R.string.todo_widget_error_subtitle else R.string.todo_widget_locked_subtitle),
                    )
                    setViewVisibility(R.id.todo_widget_empty_add, View.GONE)
                }

                is TodoWidgetSnapshot.Todo -> {
                    setViewVisibility(R.id.todo_widget_count, View.VISIBLE)
                    setTextViewText(R.id.todo_widget_count, formatTodoCountLabel(snapshot.openCount))
                    setViewVisibility(R.id.todo_widget_add_button, View.VISIBLE)
                    if (snapshot.items.isEmpty()) {
                        setViewVisibility(R.id.todo_widget_list, View.GONE)
                        setViewVisibility(R.id.todo_widget_empty, View.VISIBLE)
                        setViewVisibility(R.id.todo_widget_empty_icon, View.VISIBLE)
                        setTextViewText(
                            R.id.todo_widget_empty_title,
                            context.getString(R.string.todo_widget_empty_title),
                        )
                        setViewVisibility(
                            R.id.todo_widget_empty_subtitle,
                            if (compact) View.GONE else View.VISIBLE,
                        )
                        setTextViewText(
                            R.id.todo_widget_empty_subtitle,
                            context.getString(R.string.todo_widget_empty_subtitle),
                        )
                        setViewVisibility(R.id.todo_widget_empty_add, View.VISIBLE)
                    } else {
                        setViewVisibility(R.id.todo_widget_list, View.VISIBLE)
                        setViewVisibility(R.id.todo_widget_empty, View.GONE)
                    }
                }
            }
        }
    }

    internal fun bindTodoRowRemoteViews(
        context: Context,
        rowViews: RemoteViews,
        item: TodoWidgetItem,
        compact: Boolean,
        isLast: Boolean,
    ) {
        val ringDrawable = when {
            compact && item.isOverdue -> R.drawable.todo_check_compact_overdue
            compact -> R.drawable.todo_check_compact_normal
            item.isOverdue -> R.drawable.todo_check_overdue
            else -> R.drawable.todo_check_normal
        }
        rowViews.setInt(R.id.todo_row_ring, "setBackgroundResource", ringDrawable)
        if (Build.VERSION.SDK_INT >= 31) {
            rowViews.setCompoundButtonChecked(R.id.todo_row_ring, pendingTodos.containsKey(item.profileId to item.id))
        }
        val actionTitle = if (Build.VERSION.SDK_INT < 31) {
            listOf(item.title, formatTodoItemSubtitle(item)).filter { it.isNotBlank() }.joinToString(", ")
        } else item.title
        rowViews.setContentDescription(
            R.id.todo_row_ring,
            context.getString(R.string.todo_widget_complete_desc, actionTitle),
        )
        rowViews.setTextViewText(R.id.todo_row_title, item.title)
        if (compact && Build.VERSION.SDK_INT < 31) {
            rowViews.setTextViewText(R.id.todo_row_subtitle, item.dateText)
        } else if (!compact) {
            val overdueColor = context.getColor(R.color.todo_widget_overdue)
            rowViews.setTextViewText(
                R.id.todo_row_subtitle,
                formatTodoSubtitleCharSequence(item, overdueColor),
            )
        }
        rowViews.setViewVisibility(R.id.todo_row_divider, if (isLast) View.GONE else View.VISIBLE)
    }

    internal fun formatTodoSubtitleCharSequence(
        item: TodoWidgetItem,
        overdueColor: Int,
    ): CharSequence {
        val full = formatTodoItemSubtitle(item)
        if (!item.isOverdue) return full
        return SpannableString(full).apply {
            setSpan(
                ForegroundColorSpan(overdueColor),
                0,
                TODO_OVERDUE_WORD.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                0,
                TODO_OVERDUE_WORD.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    internal fun applyTodoPreview(parent: ViewGroup, snapshot: TodoWidgetSnapshot) {
        val cacheKey = previewCacheKey(parent.context)
        val pendingSnapshot = pendingTodos.keys.toSet()
        val items = (snapshot as? TodoWidgetSnapshot.Todo)?.items.orEmpty()
        val existing = parent.getChildAt(0)
        val previous = existing?.let { todoPreviewCache[it] }
        if (existing != null && existing.id == R.id.todo_widget_root && previous != null &&
            previous.first == cacheKey && previous.second == snapshot && previous.third == pendingSnapshot
        ) {
            val listView = existing.findViewById<ListView>(R.id.todo_widget_list)
            if (listView != null && (items.isEmpty()) == (listView.adapter == null)) {
                return
            }
        }
        val views = renderTodoWidget(parent.context, snapshot, compact = false)
        val canReapply = existing != null &&
            existing.id == R.id.todo_widget_root &&
            previous != null &&
            previous.first == cacheKey
        val root = if (canReapply) {
            existing.also { views.reapply(parent.context, it) }
        } else {
            existing?.let { todoPreviewCache.remove(it) }
            parent.removeAllViews()
            views.apply(parent.context, parent).also { parent.addView(it) }
        }
        todoPreviewCache[root] = Triple(cacheKey, snapshot, pendingSnapshot)
        val listView = root.findViewById<ListView>(R.id.todo_widget_list) ?: return
        if (items.isNotEmpty()) {
            listView.isNestedScrollingEnabled = true
            val existingAdapter = listView.adapter as? PreviewTodoAdapter
            if (existingAdapter != null && existingAdapter.matches(cacheKey)) {
                existingAdapter.updateItems(items, pendingSnapshot)
            } else {
                listView.adapter = PreviewTodoAdapter(parent.context, cacheKey, items, pendingSnapshot)
            }
        } else if (listView.adapter != null) {
            listView.adapter = null
        }
    }

    private class TodoRowHolder(val root: View) {
        private val ring: View = root.findViewById(R.id.todo_row_ring)
        private val title: TextView = root.findViewById(R.id.todo_row_title)
        private val subtitle: TextView = root.findViewById(R.id.todo_row_subtitle)
        private val divider: ImageView = root.findViewById(R.id.todo_row_divider)

        fun bind(
            context: Context,
            item: TodoWidgetItem,
            isLast: Boolean,
            overdueColor: Int,
            pendingKeys: Set<Pair<String, String>>,
        ) {
            ring.setBackgroundResource(
                if (item.isOverdue) R.drawable.todo_check_overdue else R.drawable.todo_check_normal,
            )
            if (Build.VERSION.SDK_INT >= 31 && ring is CompoundButton) {
                ring.isChecked = (item.profileId to item.id) in pendingKeys
            }
            val actionTitle = if (Build.VERSION.SDK_INT < 31) {
                listOf(item.title, formatTodoItemSubtitle(item)).filter { it.isNotBlank() }.joinToString(", ")
            } else {
                item.title
            }
            ring.contentDescription = context.getString(R.string.todo_widget_complete_desc, actionTitle)
            title.text = item.title
            subtitle.text = formatTodoSubtitleCharSequence(item, overdueColor)
            divider.visibility = if (isLast) View.GONE else View.VISIBLE
        }
    }

    private class PreviewTodoAdapter(
        private val context: Context,
        private val cacheKey: PreviewCacheKey,
        initialItems: List<TodoWidgetItem>,
        initialPending: Set<Pair<String, String>>,
    ) : BaseAdapter() {
        private val inflater = LayoutInflater.from(context)
        private val overdueColor = context.getColor(R.color.todo_widget_overdue)
        private var items: List<TodoWidgetItem> = initialItems
        private var pendingKeys: Set<Pair<String, String>> = initialPending

        fun matches(key: PreviewCacheKey): Boolean = cacheKey == key

        fun updateItems(
            nextItems: List<TodoWidgetItem>,
            nextPending: Set<Pair<String, String>>,
        ) {
            if (items == nextItems && pendingKeys == nextPending) return
            items = nextItems
            pendingKeys = nextPending
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size
        override fun getItem(position: Int): TodoWidgetItem = items[position]
        override fun getItemId(position: Int): Long =
            (items[position].profileId.hashCode().toLong() shl 32) or
                (items[position].id.hashCode().toLong() and 0xFFFF_FFFFL)
        override fun hasStableIds(): Boolean = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder = (convertView?.tag as? TodoRowHolder) ?: run {
                val view = inflater.inflate(R.layout.todo_widget_item, parent, false)
                TodoRowHolder(view).also { view.tag = it }
            }
            holder.bind(
                context = context,
                item = items[position],
                isLast = position == items.lastIndex,
                overdueColor = overdueColor,
                pendingKeys = pendingKeys,
            )
            return holder.root
        }
    }

    internal fun scheduleTodoMidnightAlarm(context: Context, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = todoMidnightAlarmPendingIntent(
            context,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAtMillis, pending)
    }

    internal fun cancelTodoMidnightAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = todoMidnightAlarmPendingIntent(
            context,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    private fun todoMidnightAlarmPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context, TodoWidgetActionReceiver::class.java)
            .setAction(TodoWidgetIntents.ACTION_MIDNIGHT_ROLLOVER)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TODO_MIDNIGHT_ALARM,
            intent,
            flags,
        )
    }

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
    )
}

class MsritianHomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val scope = if (appWidgetIds.isEmpty()) {
            WidgetRefreshScope.TimetableOnly
        } else {
            WidgetRefreshScope.TimetableIds(appWidgetIds.toSet())
        }
        triggerRefresh(context, scope)
    }

    override fun onEnabled(context: Context) {
        triggerRefresh(context, WidgetRefreshScope.TimetableOnly)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        triggerRefresh(context, WidgetRefreshScope.TimetableIds(setOf(appWidgetId)))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        TimetableWidgetOffsetStore.clearOffsets(context, appWidgetIds)
        HomeWidgetManager.clearCachedDisplays(appWidgetIds)
        triggerRefresh(context, WidgetRefreshScope.TimetableOnly)
    }

    override fun onDisabled(context: Context) {
        TimetableWidgetOffsetStore.clearAllOffsets(context)
        HomeWidgetManager.cancelTransitionAlarm(context)
    }

    private fun triggerRefresh(context: Context, scope: WidgetRefreshScope) {
        val appContext = context.applicationContext ?: return
        val pendingResult = goAsync()
        providerScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    HomeWidgetManager.refreshNow(appContext, scope = scope)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val providerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

class TimetableWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        val action = intent?.action ?: return
        if (action != TimetableWidgetIntents.ACTION_STEP_DAY &&
            action != TimetableWidgetIntents.ACTION_TICK_TIMETABLE && action != RETRY_WIDGETS
        ) {
            return
        }
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val delta = intent.getIntExtra(TimetableWidgetIntents.EXTRA_DAY_DELTA, 0)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    when (action) {
                        TimetableWidgetIntents.ACTION_STEP_DAY -> {
                            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && (delta == -1 || delta == 1)) {
                                HomeWidgetManager.stepWidgetDayAndRefresh(appContext, appWidgetId, delta)
                            }
                        }
                        RETRY_WIDGETS -> HomeWidgetManager.refreshNow(
                            appContext, retryIndex = intent.getIntExtra(WIDGET_RETRY_INDEX, 1),
                        )
                        TimetableWidgetIntents.ACTION_TICK_TIMETABLE -> {
                            val tickScope = if (
                                intent.getStringExtra(TimetableWidgetIntents.EXTRA_REFRESH_SCOPE) ==
                                TimetableWidgetIntents.REFRESH_SCOPE_TIMETABLE
                            ) {
                                WidgetRefreshScope.TimetableOnly
                            } else {
                                WidgetRefreshScope.All
                            }
                            HomeWidgetManager.refreshNow(appContext, scope = tickScope)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

class TimetableWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return TimetableWidgetFactory(applicationContext, appWidgetId)
    }

    private class TimetableWidgetFactory(
        private val context: Context,
        private val appWidgetId: Int,
    ) : RemoteViewsFactory {
        private var rows: List<TimetableWidgetRowDisplay> = emptyList()
        private var selectedDateIso: String? = null

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            val token = Binder.clearCallingIdentity()
            try {
                val display = HomeWidgetManager.cachedOrResolveDisplay(context, appWidgetId)
                rows = display.rows
                selectedDateIso = display.selectedDateIso
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }

        override fun onDestroy() {
            rows = emptyList()
            selectedDateIso = null
        }

        override fun getCount(): Int = rows.size

        override fun getViewAt(position: Int): RemoteViews? {
            if (position !in rows.indices) return null
            val row = rows[position]
            return RemoteViews(context.packageName, R.layout.msritian_home_widget_row).apply {
                HomeWidgetManager.bindTimetableRowRemoteViews(
                    context = context,
                    rowViews = this,
                    row = row,
                    isLast = position == rows.lastIndex,
                )
                val fillInIntent = Intent().apply {
                    selectedDateIso?.let { putExtra(TimetableWidgetIntents.EXTRA_HOME_DATE, it) }
                }
                setOnClickFillInIntent(R.id.widget_row_root, fillInIntent)
            }
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long =
            rows.getOrNull(position)?.stableId ?: position.toLong()

        override fun hasStableIds(): Boolean = true
    }
}
