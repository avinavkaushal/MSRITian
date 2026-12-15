package dev.msritian

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.msritian.portal.PortalTransfer
import dev.msritian.portal.PortalPreview as PreviewData
import dev.msritian.ui.DashboardModel
import dev.msritian.ui.DashboardTheme
import dev.msritian.ui.GroupedCard
import dev.msritian.ui.GroupedListCard
import dev.msritian.ui.HairlineDivider
import dev.msritian.ui.MsritianTheme
import dev.msritian.ui.NoticeBanner
import dev.msritian.ui.NoticeTone
import dev.msritian.ui.PrimaryButton
import dev.msritian.ui.TertiaryButton
import dev.msritian.ui.tabularFigures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DemoShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val payload = runCatching {
            if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain")
                intent.getStringExtra(Intent.EXTRA_TEXT) else null
        }.getOrNull()
        val portal = payload?.startsWith("MSRITian1.") == true
        if (portal) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        title = if (portal) "Review import" else "Demo semester"
        setContent {
            val dark = isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            val model: DashboardModel = viewModel()
            val sync by model.sync.collectAsState()
            val preview = remember(payload) { browserSemester(payload) }
            DashboardTheme(dark) {
                val colors = MsritianTheme.colors
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                    contentColor = colors.text,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .imePadding(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            Modifier
                                .widthIn(max = 480.dp)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val batch = preview
                            if (portal) {
                                PortalPreview(model, payload!!) {
                                    startActivity(Intent(this@DemoShareActivity, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                                    finish()
                                }
                            } else when {
                                batch == null -> {
                                    NoticeBanner(tone = NoticeTone.WARNING) {
                                        Text("Unrecognized share. Nothing saved.")
                                    }
                                }
                                else -> {
                                    Text(
                                        "3 fictional courses",
                                        style = MsritianTheme.typography.title2,
                                        color = colors.text,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                    Text(
                                        "Firefox demo · ${batch.courses.first().course.sourceDate}",
                                        style = MsritianTheme.typography.bodySecondary,
                                        color = colors.muted,
                                    )
                                    GroupedListCard {
                                        batch.courses.forEachIndexed { index, row ->
                                            val c = row.course
                                            if (index > 0) HairlineDivider(startIndent = 16.dp)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    c.name,
                                                    style = MsritianTheme.typography.headline,
                                                    color = colors.text,
                                                )
                                                val attendance = c.reportedPercent?.let { "$it%" } ?: "Pending"
                                                val cie = c.finalCie?.let { "${it.toString().removeSuffix(".0")}/${c.maxCie?.toString()?.removeSuffix(".0")}" } ?: "Pending"
                                                Text(
                                                    "Attendance $attendance  ·  CIE $cie",
                                                    style = MsritianTheme.typography.bodySecondary.tabularFigures(),
                                                    color = colors.muted,
                                                )
                                                if (c.code == "CS301") {
                                                    Text(
                                                        row.assessments.filter { it.category == "Test" }
                                                            .joinToString("  ·  ") { "${it.label} ${it.marks?.toString()?.removeSuffix(".0") ?: "Pending"}" },
                                                        style = MsritianTheme.typography.caption.tabularFigures(),
                                                        color = colors.muted,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (sync.message.isNotEmpty()) {
                                        NoticeBanner(tone = NoticeTone.INFO) {
                                            Text(sync.message)
                                        }
                                    }
                                    if (sync.connected && !sync.reading) {
                                        PrimaryButton(
                                            onClick = {
                                                startActivity(Intent(this@DemoShareActivity, MainActivity::class.java)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                                                finish()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("Open dashboard") }
                                    } else if (sync.message.isEmpty()) {
                                        PrimaryButton(
                                            onClick = { model.saveDemoPreview(batch) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("Save demo semester") }
                                    }
                                }
                            }
                            TertiaryButton(
                                onClick = { finish() },
                                enabled = !sync.reading && !model.busy.collectAsState().value,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Close") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalPreview(model: DashboardModel, payload: String, done: () -> Unit) {
    val colors = MsritianTheme.colors
    var course by remember { mutableStateOf<PreviewData?>(null) }
    var reason by remember { mutableStateOf("Unrecognized transfer") }
    var checking by remember { mutableStateOf(true) }
    var semester by rememberSaveable { mutableIntStateOf(0) }
    val busy by model.busy.collectAsState()
    val error by model.error.collectAsState()
    LaunchedEffect(payload) {
        val result = withContext(Dispatchers.IO) { runCatching { PortalTransfer.read(payload) } }
        (result.exceptionOrNull() as? dev.msritian.portal.ImportFailure)?.let { reason = it.reason }
        course = result.getOrNull()
        if (semester == 0) semester = course?.suggestedSemester ?: 0
        checking = false
    }
    val item = course
    if (item == null) {
        if (checking) {
            GroupedCard {
                Text(
                    "Checking records…",
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.muted,
                )
            }
        } else {
            NoticeBanner(tone = NoticeTone.ERROR) {
                Text("$reason. Nothing saved.")
            }
        }
        return
    }
    val multiple = item.courses.size > 1
    Text(
        if (multiple) "${item.courses.size} courses" else "One course",
        style = MsritianTheme.typography.title2,
        color = colors.text,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        "Check the semester and records before saving. Tap a course to review marks.",
        style = MsritianTheme.typography.bodySecondary,
        color = colors.muted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..12).chunked(4).forEach { group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.forEach { n ->
                    val isSelected = semester == n
                    FilterChip(
                        selected = isSelected,
                        onClick = { semester = n },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MsritianTheme.shapes.small,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colors.controls,
                            labelColor = colors.text,
                            selectedContainerColor = colors.accentContainer,
                            selectedLabelColor = colors.onAccentContainer,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = colors.border,
                            selectedBorderColor = colors.accent,
                        ),
                        label = {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("$n", style = MsritianTheme.typography.action.tabularFigures())
                            }
                        },
                    )
                }
            }
        }
    }
    var reviewed by rememberSaveable(payload.length) { mutableStateOf(false) }
    if (item.excludedDates.isNotEmpty()) {
        val count = item.excludedDates.values.sumOf { it.size }
        GroupedCard(
            containerColor = colors.warningContainer,
            contentColor = colors.onWarningContainer,
            border = BorderStroke(1.dp, colors.warning.copy(alpha = 0.35f)),
            shape = MsritianTheme.shapes.button,
        ) {
            Text("Review dates", style = MsritianTheme.typography.headline)
            Text(
                "Future-dated entries ($count) will be left out of local counts and history. The portal percentage stays unchanged.",
                style = MsritianTheme.typography.bodySecondary,
            )
            item.excludedDates.forEach { (code, dates) ->
                Text(
                    "$code · " + dates.distinct().joinToString(),
                    style = MsritianTheme.typography.caption.tabularFigures(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = reviewed,
                    onCheckedChange = { reviewed = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.accent,
                        checkmarkColor = colors.onAccent,
                        uncheckedColor = colors.muted,
                    ),
                )
                Text("Save without these entries", style = MsritianTheme.typography.bodySecondary)
            }
        }
    }
    item.courses.forEach { row ->
        val c = row.course
        var expanded by rememberSaveable(c.id) { mutableStateOf(!multiple) }
        GroupedCard(onClick = { expanded = !expanded }) {
            Text(
                "${c.code} · ${c.name}",
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
            val final = c.finalCie?.let { "$it / ${c.maxCie}" } ?: "Unavailable"
            Text(
                "${c.reportedPercent}% attendance · CIE $final",
                style = MsritianTheme.typography.bodySecondary.tabularFigures(),
                color = colors.muted,
            )
            if (expanded) {
                HairlineDivider(Modifier.padding(vertical = 4.dp))
                Text(
                    if (c.present == null) "No completed attendance entries" else "${c.present} present · ${c.absent} absent",
                    style = MsritianTheme.typography.bodySecondary.tabularFigures(),
                    color = colors.text,
                )
                row.assessments.forEach { a ->
                    Text(
                        a.label + "   " + (a.marks?.let { "$it / ${a.maximum}" } ?: a.publication.label),
                        style = MsritianTheme.typography.caption.tabularFigures(),
                        color = colors.muted,
                    )
                }
            }
        }
    }
    error?.let {
        NoticeBanner(tone = NoticeTone.ERROR) {
            Text(it)
        }
    }
    PrimaryButton(
        enabled = semester > 0 && !busy && (reviewed || item.excludedDates.isEmpty()),
        onClick = { model.savePortal(item.batch(semester), item.readAt, done) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (busy) "Saving…" else if (multiple) "Save ${item.courses.size} courses" else "Save course")
    }
}
