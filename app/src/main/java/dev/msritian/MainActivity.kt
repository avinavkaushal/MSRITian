package dev.msritian

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.msritian.portal.PortalSyncActivity
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.PlannerReminderIntents
import dev.msritian.ui.Appearance
import dev.msritian.ui.Dashboard
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.HomeTapRequest
import dev.msritian.ui.PlannerTapRequest
import dev.msritian.ui.msritianDarkColors
import dev.msritian.ui.msritianLightColors
import dev.msritian.ui.resolveDarkTheme
import dev.msritian.widget.TimetableWidgetIntents
import dev.msritian.widget.TodoWidgetIntents
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private var plannerTapRequest by mutableStateOf<PlannerTapRequest?>(null)
    private var homeTapRequest by mutableStateOf<HomeTapRequest?>(null)
    private var nextTapToken = 1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            plannerTapRequest = extractPlannerTapRequest(intent)
            homeTapRequest = extractHomeTapRequest(intent)
        }
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = resolveDarkTheme(
            PortalSyncEnvironment.cachedAppearance(this) ?: Appearance.SYSTEM,
            systemDark,
        )
        applySystemBarsAndWindow(initialDark)
        setContent {
            Dashboard(
                model = viewModel<DashboardModel>(),
                systemBars = ::applySystemBarsAndWindow,
                onSecureWindowChanged = { secure ->
                    if (secure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                },
                plannerTapRequest = plannerTapRequest,
                onConsumePlannerTap = { plannerTapRequest = null },
                homeTapRequest = homeTapRequest,
                onConsumeHomeTap = { homeTapRequest = null },
            )
        }
        // Let the first dashboard frame draw before starting the browser runtime.
        window.decorView.doOnPreDraw { view ->
            view.post {
                if (!isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    PortalSyncActivity.prewarmRuntime(applicationContext)
                }
            }
        }
    }

    private fun applySystemBarsAndWindow(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        val background = if (dark) msritianDarkColors().background else msritianLightColors().background
        window.setBackgroundDrawable(background.toArgb().toDrawable())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        plannerTapRequest = extractPlannerTapRequest(intent)
        homeTapRequest = extractHomeTapRequest(intent)
    }

    private fun extractPlannerTapRequest(intent: Intent?): PlannerTapRequest? {
        if (intent == null) return null
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
        return when (intent.action) {
            PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER -> {
                val profileId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID)
                    ?.takeIf { it.isNotBlank() }
                val itemId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID)
                    ?.takeIf { it.isNotBlank() }
                PlannerTapRequest(
                    token = nextTapToken++,
                    profileId = profileId,
                    itemId = itemId,
                )
            }
            TodoWidgetIntents.ACTION_OPEN_PLANNER -> PlannerTapRequest(
                token = nextTapToken++,
                profileId = null,
                itemId = null,
            )
            TodoWidgetIntents.ACTION_ADD_TODO -> PlannerTapRequest(
                token = nextTapToken++,
                profileId = null,
                itemId = null,
                openAddForm = true,
            )
            TodoWidgetIntents.ACTION_OPEN_TODO_ITEM -> {
                val profileId = intent.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID)
                    ?.takeIf { it.isNotBlank() }
                val itemId = intent.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID)
                    ?.takeIf { it.isNotBlank() }
                PlannerTapRequest(
                    token = nextTapToken++,
                    profileId = profileId,
                    itemId = itemId,
                )
            }
            else -> null
        }
    }

    private fun extractHomeTapRequest(intent: Intent?): HomeTapRequest? {
        if (intent == null) return null
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
        return when (intent.action) {
            TimetableWidgetIntents.ACTION_OPEN_HOME -> HomeTapRequest(
                token = nextTapToken++,
                date = null,
            )
            TimetableWidgetIntents.ACTION_OPEN_HOME_TIMETABLE -> {
                val rawDate = intent.getStringExtra(TimetableWidgetIntents.EXTRA_HOME_DATE)
                val parsed = rawDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                HomeTapRequest(
                    token = nextTapToken++,
                    date = parsed,
                )
            }
            else -> null
        }
    }
}
