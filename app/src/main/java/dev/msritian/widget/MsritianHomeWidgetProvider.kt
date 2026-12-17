package dev.msritian.widget

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.activeProfileForAccount
import dev.msritian.ui.visibleProfilesForAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime

internal object HomeWidgetManager {
    private val refreshMutex = Mutex()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeProfilePrefKey = stringPreferencesKey("active_profile")

    fun refresh(context: Context) {
        val app = context.applicationContext as? Application ?: return
        refreshScope.launch {
            runCatching { refreshNow(app) }
        }
    }

    suspend fun onSignedOut(context: Context, previousAccountId: String?) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            if (previousAccountId != null) {
                runCatching {
                    PortalSyncEnvironment.preferences(app).edit { prefs ->
                        prefs.remove(HomeWidgetPrefs.detailsEnabledForAccount(previousAccountId))
                    }
                }
            }
            refreshNow(app)
        }
    }

    suspend fun resolveCurrentSnapshot(context: Context): HomeWidgetSnapshot {
        val app = context.applicationContext as? Application
            ?: return HomeWidgetSnapshot.SignedOut
        val accountResult = runCatching { PortalAccountStore(app).current() }
        if (accountResult.isFailure) {
            return HomeWidgetSnapshot.DeviceLocked
        }
        val account = accountResult.getOrNull() ?: return HomeWidgetSnapshot.SignedOut

        val prefs = PortalSyncEnvironment.preferences(app).data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()
        val optedIn = HomeWidgetPrefs.isDetailsEnabled(prefs, account.id)
        if (!optedIn) {
            return HomeWidgetSnapshot.PrivateHidden
        }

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
        val overrides: List<SmartTimetableOverride> = if (activeId != null) {
            SmartTimetableStore.loadOverrides(prefs, activeId)
        } else {
            emptyList()
        }

        val clock = PortalSyncEnvironment.clock()
        return buildHomeWidgetSnapshot(
            accountId = account.id,
            accountLockedOrError = false,
            detailsOptedIn = true,
            profiles = profiles,
            selectedProfileId = selectedProfileId,
            courses = courses,
            timetable = timetable,
            plans = plans,
            today = LocalDate.now(clock),
            now = LocalDateTime.now(clock),
            overrides = overrides,
        )
    }

    suspend fun refreshNow(context: Context) {
        val app = context.applicationContext as? Application ?: return
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                val manager = AppWidgetManager.getInstance(app) ?: return@withLock
                val provider = ComponentName(app, MsritianHomeWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(provider)
                if (ids == null || ids.isEmpty()) return@withLock

                val snapshot = try {
                    resolveCurrentSnapshot(app)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    HomeWidgetSnapshot.DeviceLocked
                }
                val display = formatHomeWidgetDisplayModel(snapshot)
                val views = buildRemoteViews(app, ids, display)
                manager.updateAppWidget(ids, views)
            }
        }
    }

    internal fun buildRemoteViews(
        context: Context,
        appWidgetIds: IntArray,
        display: HomeWidgetDisplayModel,
    ): RemoteViews {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            1201,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val refreshIntent = Intent(context, MsritianHomeWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, appWidgetIds)
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            1202,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return summaryViews(context, display).apply {
            setOnClickPendingIntent(R.id.widget_root, openPending)
            setOnClickPendingIntent(R.id.widget_refresh_button, refreshPending)
        }
    }

    internal fun summaryViews(context: Context, display: HomeWidgetDisplayModel) =
        RemoteViews(context.packageName, R.layout.msritian_home_widget).apply {
            setTextViewText(R.id.widget_header, display.headerLabel)
            setTextViewText(R.id.widget_badge, display.badgeText)
            setTextViewText(R.id.widget_primary, display.schedule ?: display.primaryText)
            setTextViewText(R.id.widget_secondary, display.attention ?: display.secondaryText)
            setTextViewText(R.id.widget_footer, display.plans ?: display.footerText)
            val visible = display.schedule != null
            setViewVisibility(R.id.widget_meter, if (visible) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.widget_percent, if (visible) display.primaryText else "")
            setContentDescription(R.id.widget_percent, if (visible) "Attendance ${display.primaryText}" else "")
            setImageViewBitmap(R.id.widget_ring, if (visible) attendanceRing(context, display.attendance) else null)
        }

    private fun attendanceRing(context: Context, percent: Double?): Bitmap {
        val bitmap = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 17f
            color = context.getColor(R.color.widget_border)
        }
        canvas.drawCircle(120f, 120f, 108f, pen)
        if (percent != null && percent > 0) {
            pen.color = context.getColor(R.color.widget_accent)
            canvas.drawArc(12f, 12f, 228f, 228f, -90f, percent.coerceAtMost(100.0).toFloat() * 3.6f, false, pen)
        }
        return bitmap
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
