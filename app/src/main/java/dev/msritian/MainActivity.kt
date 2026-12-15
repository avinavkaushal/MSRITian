package dev.msritian

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.msritian.reminders.PlannerReminderIntents
import dev.msritian.ui.Dashboard
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.PlannerTapRequest

class MainActivity : ComponentActivity() {
    private var plannerTapRequest by mutableStateOf<PlannerTapRequest?>(null)
    private var nextTapToken = 1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            plannerTapRequest = extractPlannerTapRequest(intent)
        }
        setContent {
            Dashboard(
                model = viewModel<DashboardModel>(),
                systemBars = { dark ->
                    val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                },
                onSecureWindowChanged = { secure ->
                    if (secure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                },
                plannerTapRequest = plannerTapRequest,
                onConsumePlannerTap = { plannerTapRequest = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        plannerTapRequest = extractPlannerTapRequest(intent)
    }

    private fun extractPlannerTapRequest(intent: Intent?): PlannerTapRequest? {
        if (intent == null) return null
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
        if (intent.action != PlannerReminderIntents.ACTION_OPEN_PLANNER_REMINDER) return null
        val profileId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_PROFILE_ID)
            ?.takeIf { it.isNotBlank() }
        val itemId = intent.getStringExtra(PlannerReminderIntents.EXTRA_PLANNER_ITEM_ID)
            ?.takeIf { it.isNotBlank() }
        return PlannerTapRequest(
            token = nextTapToken++,
            profileId = profileId,
            itemId = itemId,
        )
    }
}
