package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.msritian.data.Profile
import java.time.LocalDate

@Preview
@Composable
fun EmptyAgendaPreview() = PlannerEmptyPreview(PlannerView.AGENDA)

@Preview
@Composable
fun EmptyWeekPreview() = PlannerEmptyPreview(PlannerView.WEEK)

@Preview
@Composable
fun EmptyArchivePreview() = PlannerEmptyPreview(PlannerView.ARCHIVE)

@Composable
private fun PlannerEmptyPreview(view: PlannerView) {
    val profile = Profile("planner-preview", "Example student", 5)
    DashboardTheme(true) {
        val backdrop = rememberGraphicsLayer()
        Scaffold(
            containerColor = MsritianTheme.colors.background,
            bottomBar = { TabBar(Tab.PLANNER, backdrop, onSelect = {}) },
            floatingActionButton = {
                if (view != PlannerView.ARCHIVE) {
                    PlannerGlassAddButton(backdrop, view, showEmptyHint = view == PlannerView.AGENDA, onClick = {})
                }
            },
        ) { insets ->
            val footer = insets.calculateBottomPadding() + 76.dp
            Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PlannerScreen(view, onViewChange = {}, onArchiveBack = {}, addingPlan = false, onAddHandled = {},
                    selection = ArchiveSelection(emptyList()) {}, planSaving = false, state = DashboardState(profile = profile),
                    today = LocalDate.of(2026, 12, 28), busy = false, error = null, onChange = { _, _, _ -> },
                    clearError = {}, editClass = {}, emptyBottomClearance = footer)
            }
        }
    }
}
