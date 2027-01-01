package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.resources.ResourceContext
import dev.msritian.resources.syllabusEditions

internal fun ResourceContext.canBrowse(destination: ResourceDestination) = when (destination) {
    ResourceDestination.SAVED -> true
    ResourceDestination.PAPERS -> ready
    ResourceDestination.SYLLABUS -> ready && syllabusEditions(branch?.department, semester).isNotEmpty()
}

internal val ResourceContext.headerSubtitle: String?
    get() = label.takeIf { branch != null || semester != null }

@Composable
internal fun ResourceSetup(
    destination: ResourceDestination,
    context: ResourceContext,
    top: Dp,
    bottom: Dp,
    motion: PlannerEmptyMotion,
    choose: () -> Unit,
) {
    val website = context.branch?.website?.takeIf { destination == ResourceDestination.SYLLABUS }
    val browser = LocalUriHandler.current
    var browserFailed by remember(context) { mutableStateOf(false) }
    val title = when {
        context.ready -> "No verified syllabus"
        context.branch == null && context.semester == null -> "Choose your branch and semester"
        context.branch == null -> "Choose your branch"
        else -> "Choose your semester"
    }
    val subtitle = when {
        context.ready -> "Try another semester or check the department website."
        destination == ResourceDestination.PAPERS -> "Find question papers for your courses."
        else -> "See the syllabus for your courses."
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = top, bottom = bottom)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val actionHeight = if (website == null) 48.dp else 101.dp
            AcademicEmptyState(title, subtitle, "setup_${destination.name}", motion,
                space = this@BoxWithConstraints.maxHeight - actionHeight - 24.dp) {
                TextButton(colors = accentButtonColors(), onClick = choose) {
                    Text(if (context.ready) "Change branch or semester" else "Set up resources")
                }
                website?.let { url ->
                    TextButton(colors = accentButtonColors(), onClick = {
                        browserFailed = runCatching { browser.openUri(url) }.isFailure
                    }) { Text("Department website ↗") }
                }
                if (browserFailed) ResourceStatus("Couldn’t open the browser.")
            }
        }
    }
}

@Composable
internal fun AcademicEmptyState(
    title: String,
    subtitle: String?,
    key: String,
    motion: PlannerEmptyMotion = remember { PlannerEmptyMotion() },
    resource: Int = R.drawable.empty_study,
    space: Dp = 240.dp,
    actions: @Composable (() -> Unit)? = null,
) {
    EmptyStateGroup(
        resource = resource, title = title, subtitle = subtitle,
        motionKey = key, motion = motion, testTag = key, artTestTag = "${key}_art",
        bottomClearance = 0.dp, centeredSpace = space.coerceAtLeast(0.dp),
        artAspectRatio = 1.25f, animateCopy = false, actions = actions,
    )
}

@Composable
internal fun EmptyCourseSearch(motion: PlannerEmptyMotion) {
    AcademicEmptyState("No matching courses", "Try a different course name or code.",
        "empty_course_search", motion, R.drawable.empty_papers)
}

@Composable
internal fun SearchNoMatches(
    title: String, subtitle: String, key: String, motion: PlannerEmptyMotion,
    available: Dp, actionsHeight: Dp, actions: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = available), contentAlignment = Alignment.Center) {
        EmptyStateGroup(
            resource = R.drawable.empty_papers, title = title, subtitle = subtitle,
            motionKey = key, motion = motion, testTag = "${key}_empty", artTestTag = "${key}_empty_art",
            bottomClearance = 0.dp, centeredSpace = (available - actionsHeight).coerceAtLeast(0.dp),
            artAspectRatio = 1.25f, actions = actions,
        )
    }
}
