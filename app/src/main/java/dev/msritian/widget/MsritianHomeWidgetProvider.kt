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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.isEmpty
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

internal object TimetableWidgetIntents {
    const val ACTION_OPEN_HOME = "dev.msritian.widget.OPEN_HOME"
    const val ACTION_OPEN_HOME_TIMETABLE = "dev.msritian.widget.OPEN_HOME_TIMETABLE"
    const val EXTRA_HOME_DATE = "dev.msritian.extra.HOME_DATE"
    const val ACTION_STEP_DAY = "dev.msritian.widget.STEP_TIMETABLE_DAY"
    const val ACTION_TICK_TIMETABLE = "dev.msritian.widget.TICK_TIMETABLE"
    const val EXTRA_DAY_DELTA = "dev.msritian.extra.DAY_DELTA"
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
        prefs(context).edit {
            putInt(offsetKey(appWidgetId), next)
            putString(anchorKey(appWidgetId), today.toString())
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
}

internal object HomeWidgetManager {
    private val refreshMutex = Mutex()
    private val todoActionMutex = Mutex()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeProfilePrefKey = stringPreferencesKey("active_profile")
    private val cachedDisplays = ConcurrentHashMap<Int, HomeWidgetDisplayModel>()
    @Volatile
    private var cachedTodoState: Pair<LocalDate, TodoWidgetSnapshot>? = null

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
            cachedTodoState = null
            refreshNow(app)
        }
    }

    internal suspend fun stepWidgetDayAndRefresh(context: Context, appWidgetId: Int, delta: Int) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            val today = LocalDate.now(PortalSyncEnvironment.clock())
            TimetableWidgetOffsetStore.stepDayOffset(app, appWidgetId, delta, today)
            refreshNow(app)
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

    private val pendingTodos = ConcurrentHashMap.newKeySet<Pair<String, String>>()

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

    // Both controls dispatch the same profile and item identity.
    internal suspend fun completeTodoItem(context: Context, profileId: String, itemId: String): Boolean {
        val key = profileId to itemId
        if (!pendingTodos.add(key)) return false
        try {
            return coroutineScope {
                val write = async(Dispatchers.IO) {
                    try {
                        commitTodo(context, profileId, itemId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                if (Build.VERSION.SDK_INT < 31) {
                    // The legacy button has no checked state. Always re-read Room after the write,
                    // including when a stale tap is rejected or a saved item has changed.
                    val changed = write.await()
                    refreshNow(context)
                    if (changed) PlannerReminderManager.reconcile(context)
                    return@coroutineScope changed
                }
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) kotlinx.coroutines.delay(350)
                val updated = refreshMutex.withLock {
                    val cached = cachedTodoState ?: return@withLock false
                    val todo = cached.second as? TodoWidgetSnapshot.Todo ?: return@withLock false
                    val next = todo.withoutItem(profileId, itemId) ?: return@withLock true
                    cachedTodoState = cached.first to next
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(ComponentName(context, TodoWidgetProvider::class.java))
                    for (id in ids) {
                        if (next.items.isEmpty()) {
                            manager.updateAppWidget(id, buildTodoRemoteViewsForWidget(context, id, next))
                        } else {
                            val count = RemoteViews(context.packageName, R.layout.todo_widget).apply {
                                setTextViewText(R.id.todo_widget_count, formatTodoCountLabel(next.openCount))
                            }
                            manager.partiallyUpdateAppWidget(id, count)
                        }
                    }
                    @Suppress("DEPRECATION")
                    manager.notifyAppWidgetViewDataChanged(ids, R.id.todo_widget_list)
                    true
                }
                val changed = write.await()
                if (!changed || !updated) {
                    pendingTodos.remove(key)
                    refreshNow(context)
                }
                if (changed) PlannerReminderManager.reconcile(context)
                changed
            }
        } finally {
            pendingTodos.remove(key)
        }
    }

    private suspend fun commitTodo(
        context: Context,
        profileId: String,
        itemId: String,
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

    suspend fun refreshNow(context: Context, retryIndex: Int = 0) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                val manager = AppWidgetManager.getInstance(app) ?: return@withLock
                val timetableIds = manager.getAppWidgetIds(
                    ComponentName(app, MsritianHomeWidgetProvider::class.java),
                ) ?: IntArray(0)
                val todoIds = manager.getAppWidgetIds(
                    ComponentName(app, TodoWidgetProvider::class.java),
                ) ?: IntArray(0)

                val loaded = if (timetableIds.isNotEmpty() || todoIds.isNotEmpty()) {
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
                runCatching { WidgetRecovery.update(app, hidden, retryIndex) }

                if (timetableIds.isNotEmpty() && loaded != null) {
                    val today = (loaded as? LoadedWidgetData.Ready)?.today
                        ?: LocalDate.now(PortalSyncEnvironment.clock())
                    var nextBoundaryMillis: Long? = null

                    for (appWidgetId in timetableIds) {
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

                    if (nextBoundaryMillis != null) {
                        scheduleNextTransitionAlarm(app, nextBoundaryMillis)
                    } else {
                        cancelTransitionAlarm(app)
                    }
                } else {
                    cancelTransitionAlarm(app)
                }

                if (todoIds.isNotEmpty() && loaded != null) {
                    val today = (loaded as? LoadedWidgetData.Ready)?.today
                        ?: LocalDate.now(PortalSyncEnvironment.clock())
                    val todoSnapshot = todoSnapshotFromLoaded(loaded)
                    cachedTodoState = today to todoSnapshot
                    for (appWidgetId in todoIds) {
                        val views = buildTodoRemoteViewsForWidget(app, appWidgetId, todoSnapshot)
                        manager.updateAppWidget(appWidgetId, views)
                        @Suppress("DEPRECATION")
                        manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.todo_widget_list)
                    }
                    val clock = PortalSyncEnvironment.clock()
                    val nextMidnightMillis = LocalDate.now(clock)
                        .plusDays(1)
                        .atStartOfDay(clock.zone)
                        .toInstant()
                        .toEpochMilli() + 1_000L
                    scheduleTodoMidnightAlarm(app, nextMidnightMillis)
                } else {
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
        val rowTemplateIntent = Intent(context, MainActivity::class.java).apply {
            action = TimetableWidgetIntents.ACTION_OPEN_HOME_TIMETABLE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = "msritian://widget-timetable-row/$safeId".toUri()
            display.selectedDateIso?.let { putExtra(TimetableWidgetIntents.EXTRA_HOME_DATE, it) }
        }
        val rowTemplatePending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_ROW_TEMPLATE_BASE + safeId,
            rowTemplateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val prevPending = stepDayPendingIntent(
            context = context,
            appWidgetId = safeId,
            delta = if (display.showChevrons && display.canStepPrev) -1 else 0,
            requestCode = REQUEST_CODE_PREV_DAY_BASE + safeId,
        )
        val nextPending = stepDayPendingIntent(
            context = context,
            appWidgetId = safeId,
            delta = if (display.showChevrons && display.canStepNext) 1 else 0,
            requestCode = REQUEST_CODE_NEXT_DAY_BASE + safeId,
        )

        fun render(size: WidgetSize): RemoteViews =
            if (size == WidgetSize.COMPACT) {
                renderCompact(context, display).apply {
                    setOnClickPendingIntent(R.id.widget_root, openDatePending)
                }
            } else {
                renderListWidget(context, display).apply {
                    setOnClickPendingIntent(R.id.widget_header_tap, openHomePending)
                    setOnClickPendingIntent(R.id.widget_empty_container, openDatePending)
                    if (display.showChevrons) {
                        setOnClickPendingIntent(R.id.widget_prev_day, prevPending)
                        setOnClickPendingIntent(R.id.widget_next_day, nextPending)
                    }
                    if (display.rows.isNotEmpty()) {
                        val adapterIntent = Intent(context, TimetableWidgetService::class.java).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            data = (
                                "msritian://widget-timetable/$safeId?date=${display.selectedDateIso.orEmpty()}&scroll=${display.scrollTargetIndex}"
                                ).toUri()
                        }
                        @Suppress("DEPRECATION")
                        setRemoteAdapter(R.id.widget_timetable_list, adapterIntent)
                        setPendingIntentTemplate(R.id.widget_timetable_list, rowTemplatePending)
                        setScrollPosition(R.id.widget_timetable_list, display.scrollTargetIndex)
                    }
                }
            }

        return sizedWidget(context, appWidgetId, ::render)
    }

    private fun sizedWidget(
        context: Context,
        appWidgetId: Int,
        render: (WidgetSize) -> RemoteViews,
    ): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            val variants = WidgetSize.entries.associateWith(render)
            return RemoteViews(variants.mapKeys { (size, _) -> SizeF(size.width, size.height) })
        }

        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        val narrow = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        fun legacySize(width: Int, other: Int) =
            if (legacyWidgetCompact(width, other)) WidgetSize.COMPACT else WidgetSize.STANDARD
        val portrait = legacySize(narrow, wide)
        val landscape = legacySize(wide, narrow)
        return if (portrait == landscape) render(portrait)
        else RemoteViews(render(landscape), render(portrait))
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

    internal fun applyPreview(parent: ViewGroup, display: HomeWidgetDisplayModel) {
        val views = timetableViews(parent.context, display)
        val root = if (parent.isEmpty()) {
            views.apply(parent.context, parent).also { parent.addView(it) }
        } else {
            parent.getChildAt(0).also { views.reapply(parent.context, it) }
        }
        val listView = root.findViewById<ListView>(R.id.widget_timetable_list) ?: return
        if (display.rows.isNotEmpty()) {
            listView.isNestedScrollingEnabled = true
            listView.adapter = PreviewTimetableAdapter(parent.context, display.rows)
            listView.setSelection(display.scrollTargetIndex.coerceIn(0, display.rows.lastIndex))
        } else {
            listView.adapter = null
        }
    }

    private class PreviewTimetableAdapter(
        private val context: Context,
        private val rows: List<TimetableWidgetRowDisplay>,
    ) : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): TimetableWidgetRowDisplay = rows[position]
        override fun getItemId(position: Int): Long = rows[position].stableId
        override fun hasStableIds(): Boolean = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = rows[position]
            val remote = RemoteViews(context.packageName, R.layout.msritian_home_widget_row)
            bindTimetableRowRemoteViews(context, remote, row, isLast = position == rows.lastIndex)
            return if (convertView != null) {
                remote.reapply(context, convertView)
                convertView
            } else {
                remote.apply(context, parent)
            }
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

        val addIntent = Intent(context, MainActivity::class.java).apply {
            action = TodoWidgetIntents.ACTION_ADD_TODO
            data = "msritian://todo-add/$safeId".toUri()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val addPending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_TODO_ADD_BASE + safeId,
            addIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Android 14 requires an explicit component on FLAG_MUTABLE templates; leave action null
        // so collection fill-in intents populate either complete or open actions cleanly.
        val templateIntent = Intent(context, TodoWidgetActionActivity::class.java).apply {
            data = "msritian://todo-row-template/$safeId".toUri()
        }
        val templatePending = PendingIntent.getActivity(
            context,
            REQUEST_CODE_TODO_TEMPLATE_BASE + safeId,
            templateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        return sizedWidget(context, appWidgetId) { size ->
            val compact = size == WidgetSize.COMPACT
            renderTodoWidget(context, snapshot, compact).apply {
                setOnClickPendingIntent(R.id.todo_widget_header_tap, openPending)
                if (snapshot is TodoWidgetSnapshot.Todo) {
                    setOnClickPendingIntent(R.id.todo_widget_add_button, addPending)
                    if (snapshot.items.isNotEmpty()) {
                        val mode = if (compact) "compact" else "standard"
                        val adapterIntent = Intent(context, TodoWidgetService::class.java).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            putExtra(TodoWidgetIntents.EXTRA_COMPACT, compact)
                            val uri = "msritian://todo-widget/$safeId/$mode"
                            data = if (Build.VERSION.SDK_INT < 31) "$uri/$legacyAdapterEpoch".toUri() else uri.toUri()
                        }
                        @Suppress("DEPRECATION")
                        setRemoteAdapter(R.id.todo_widget_list, adapterIntent)
                        setPendingIntentTemplate(R.id.todo_widget_list, templatePending)
                    } else {
                        setOnClickPendingIntent(R.id.todo_widget_empty, openPending)
                        setOnClickPendingIntent(R.id.todo_widget_empty_add, addPending)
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
            rowViews.setCompoundButtonChecked(R.id.todo_row_ring, (item.profileId to item.id) in pendingTodos)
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
        val views = renderTodoWidget(parent.context, snapshot, compact = false)
        val existing = parent.getChildAt(0)
        val root = if (existing != null && existing.id == R.id.todo_widget_root) {
            existing.also { views.reapply(parent.context, it) }
        } else {
            parent.removeAllViews()
            views.apply(parent.context, parent).also { parent.addView(it) }
        }
        val listView = root.findViewById<ListView>(R.id.todo_widget_list) ?: return
        val items = (snapshot as? TodoWidgetSnapshot.Todo)?.items.orEmpty()
        if (items.isNotEmpty()) {
            listView.isNestedScrollingEnabled = true
            listView.adapter = PreviewTodoAdapter(parent.context, items)
        } else {
            listView.adapter = null
        }
    }

    private class PreviewTodoAdapter(
        private val context: Context,
        private val items: List<TodoWidgetItem>,
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): TodoWidgetItem = items[position]
        override fun getItemId(position: Int): Long =
            (items[position].profileId.hashCode().toLong() shl 32) or
                (items[position].id.hashCode().toLong() and 0xFFFF_FFFFL)
        override fun hasStableIds(): Boolean = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            val remote = RemoteViews(context.packageName, R.layout.todo_widget_item)
            bindTodoRowRemoteViews(
                context = context,
                rowViews = remote,
                item = item,
                compact = false,
                isLast = position == items.lastIndex,
            )
            return if (convertView != null) {
                remote.reapply(context, convertView)
                convertView
            } else {
                remote.apply(context, parent)
            }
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
        triggerRefresh(context)
    }

    override fun onEnabled(context: Context) {
        triggerRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        triggerRefresh(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        TimetableWidgetOffsetStore.clearOffsets(context, appWidgetIds)
        triggerRefresh(context)
    }

    override fun onDisabled(context: Context) {
        TimetableWidgetOffsetStore.clearAllOffsets(context)
        HomeWidgetManager.cancelTransitionAlarm(context)
    }

    private fun triggerRefresh(context: Context) {
        val appContext = context.applicationContext ?: return
        val pendingResult = goAsync()
        providerScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    HomeWidgetManager.refreshNow(appContext)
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
                            HomeWidgetManager.refreshNow(appContext)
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
