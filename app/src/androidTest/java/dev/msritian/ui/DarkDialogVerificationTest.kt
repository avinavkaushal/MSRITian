package dev.msritian.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.portal.PortalSyncEnvironment
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused synthetic visual verification for elevated dark/light dialogs, pickers,
 * and Quick Tour surface tokens. Saves full composited display screenshots so
 * separate dialog/sheet windows, blur, dimming, and borders are captured accurately.
 */
class DarkDialogVerificationTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application
    private val tag = "DarkDialogVerify"

    private enum class Scene(val file: String, val dark: Boolean, val accent: AccentColor = AccentColor.DEFAULT) {
        DARK_ALERT_SCREEN("dark_alert_over_screen.png", true),
        DARK_ALERT_SHEET("dark_alert_over_sheet.png", true),
        DARK_ALERT_SHEET_GREEN("dark_alert_over_sheet_green.png", true, AccentColor.GREEN),
        DARK_ALERT_NON_DESTRUCTIVE("dark_alert_nondestructive_sheet.png", true),
        LIGHT_ALERT_SCREEN("light_alert_over_screen.png", false),
        LIGHT_ALERT_SHEET("light_alert_over_sheet.png", false),
        DARK_DATE_PICKER("dark_date_picker.png", true),
        DARK_DATE_PICKER_SHEET("dark_date_picker_over_sheet.png", true),
        LIGHT_DATE_PICKER("light_date_picker.png", false),
        DARK_TIME_PICKER("dark_time_picker.png", true),
        LIGHT_TIME_PICKER("light_time_picker.png", false),
        DARK_QUICK_TOUR("dark_quick_tour.png", true),
        LIGHT_QUICK_TOUR("light_quick_tour.png", false),
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun captureAllDialogAndPickerScenes() {
        val db = "test-dark-dialog-verify.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "dark-dialog-verify").apply {
            deleteRecursively()
            mkdirs()
        }
        Log.i(tag, "OUTPUT_DIR=${outDir.absolutePath}")
        val wm = app.getSystemService(WindowManager::class.java)
        val blurEnabled = if (Build.VERSION.SDK_INT >= 31) wm?.isCrossWindowBlurEnabled else false
        Log.i(tag, "API=${Build.VERSION.SDK_INT} CROSS_WINDOW_BLUR_ENABLED=$blurEnabled")

        val activity = runner.startActivitySync(
            Intent(runner.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity

        var activeScene by mutableStateOf<Scene?>(null)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    val scene = activeScene ?: return@setContent
                    DashboardTheme(dark = scene.dark, accent = scene.accent) {
                        SyntheticBackdrop(scene.name)
                        when (scene) {
                            Scene.DARK_ALERT_SCREEN, Scene.LIGHT_ALERT_SCREEN -> {
                                SampleDestructiveAlert(
                                    title = "Delete task?",
                                    body = "This removes \"Synthetic lab report\" from your offline planner. You cannot undo this action.",
                                    confirm = "Delete",
                                    destructive = true,
                                )
                            }
                            Scene.DARK_ALERT_SHEET, Scene.DARK_ALERT_SHEET_GREEN, Scene.LIGHT_ALERT_SHEET -> {
                                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) {
                                    SampleSheetContent()
                                }
                                SampleDestructiveAlert(
                                    title = "Delete task?",
                                    body = "This removes \"Synthetic lab report\" from your offline planner. You cannot undo this action.",
                                    confirm = "Delete",
                                    destructive = true,
                                )
                            }
                            Scene.DARK_ALERT_NON_DESTRUCTIVE -> {
                                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) {
                                    SampleSheetContent()
                                }
                                SampleDestructiveAlert(
                                    title = "Confirm update?",
                                    body = "Apply the synthetic timetable change to this week only.",
                                    confirm = "Apply",
                                    destructive = false,
                                )
                            }
                            Scene.DARK_DATE_PICKER, Scene.LIGHT_DATE_PICKER -> {
                                DashboardDateDialog(
                                    initial = LocalDate.of(2027, 1, 2),
                                    dismiss = {},
                                    onSelect = {},
                                )
                            }
                            Scene.DARK_DATE_PICKER_SHEET -> {
                                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                                AppBottomSheet(onDismissRequest = {}, sheetState = sheetState) {
                                    SampleSheetContent()
                                }
                                DashboardDateDialog(
                                    initial = LocalDate.of(2027, 1, 2),
                                    dismiss = {},
                                    onSelect = {},
                                )
                            }
                            Scene.DARK_TIME_PICKER, Scene.LIGHT_TIME_PICKER -> {
                                DashboardTimeSheet(
                                    initial = 9 * 60 + 30,
                                    title = "Select time",
                                    dismiss = {},
                                    allowEndOfDay = true,
                                    onSelect = {},
                                )
                            }
                            Scene.DARK_QUICK_TOUR, Scene.LIGHT_QUICK_TOUR -> {
                                QuickTourCard(
                                    step = null,
                                    onDismiss = {},
                                    onContinue = {},
                                )
                            }
                        }
                    }
                }
            }

            val expectedLabels = mapOf(
                Scene.DARK_ALERT_SCREEN to "Delete task?",
                Scene.DARK_ALERT_SHEET to "Delete task?",
                Scene.DARK_ALERT_SHEET_GREEN to "Delete task?",
                Scene.DARK_ALERT_NON_DESTRUCTIVE to "Confirm update?",
                Scene.LIGHT_ALERT_SCREEN to "Delete task?",
                Scene.LIGHT_ALERT_SHEET to "Delete task?",
                Scene.DARK_DATE_PICKER to "Select date",
                Scene.DARK_DATE_PICKER_SHEET to "Select date",
                Scene.LIGHT_DATE_PICKER to "Select date",
                Scene.DARK_TIME_PICKER to "Select time",
                Scene.LIGHT_TIME_PICKER to "Select time",
                Scene.DARK_QUICK_TOUR to "Quick tour",
                Scene.LIGHT_QUICK_TOUR to "Quick tour",
            )

            for (scene in Scene.entries) {
                runner.runOnMainSync { activeScene = null }
                runner.waitForIdleSync()
                SystemClock.sleep(150)
                runner.runOnMainSync { activeScene = scene }
                // Wait for compose, separate window entrance spring, and compositor frame.
                awaitVisibleText(expectedLabels.getValue(scene))
                SystemClock.sleep(900)
                runner.waitForIdleSync()
                val bitmap = captureFullDisplay()
                val target = File(outDir, scene.file)
                FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i(tag, "SAVED ${scene.name} -> ${target.name} (${bitmap.width}x${bitmap.height})")

                when (scene) {
                    Scene.DARK_ALERT_SCREEN, Scene.DARK_ALERT_SHEET, Scene.DARK_ALERT_SHEET_GREEN,
                    Scene.LIGHT_ALERT_SCREEN, Scene.LIGHT_ALERT_SHEET -> logDialogPixelCheck(scene, bitmap)
                    Scene.DARK_DATE_PICKER, Scene.DARK_DATE_PICKER_SHEET, Scene.LIGHT_DATE_PICKER ->
                        logPickerPixelCheck(scene, bitmap, "Set date", "Cancel")
                    Scene.DARK_TIME_PICKER, Scene.LIGHT_TIME_PICKER ->
                        logPickerPixelCheck(scene, bitmap, "Set time", "Cancel")
                    else -> Unit
                }
                bitmap.recycle()
            }
        } finally {
            runner.runOnMainSync {
                activeScene = null
                activity.finish()
            }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(db)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }

    @Composable
    private fun SyntheticBackdrop(label: String) {
        val colors = MsritianTheme.colors
        val type = MsritianTheme.typography
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .systemBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Planner", style = type.largeTitle, color = colors.textPrimary)
            Text("Synthetic fixture • $label", style = type.bodySecondary, color = colors.textSecondary)
            repeat(4) { idx ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = colors.cardStroke,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("CS30${idx + 1} • Synthetic Course ${idx + 1}", style = type.headline, color = colors.textPrimary)
                        Text("Upcoming lab deadline · Room 20${idx + 1}", style = type.bodySecondary, color = colors.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("82%", style = type.body, color = colors.accentText)
                            Text("Due Friday 14:00", style = type.bodySecondary, color = colors.textSecondary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(48.dp).background(colors.accent, RoundedCornerShape(14.dp)))
        }
    }

    @Composable
    private fun SampleSheetContent() {
        val colors = MsritianTheme.colors
        val type = MsritianTheme.typography
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Edit synthetic item", style = type.title2, color = colors.textPrimary)
            Text("Sheet surface check behind elevated dialog", style = type.bodySecondary, color = colors.textSecondary)
            SheetRow("Title", value = "Synthetic lab report")
            SheetRow("Due date", value = "Fri, 8 Jan 2027")
            SheetRow("Reminder", value = "1 hour before")
            SheetRow("Delete item", destructive = true, onClick = {})
            Spacer(Modifier.height(24.dp))
        }
    }

    @Composable
    private fun SampleDestructiveAlert(
        title: String,
        body: String,
        confirm: String,
        destructive: Boolean,
    ) {
        AppAlertDialog(
            onDismissRequest = {},
            title = { Text(title) },
            text = { Text(body) },
            dismissButton = { DialogAction(onClick = {}) { Text("Cancel") } },
            confirmButton = { DialogAction(onClick = {}, primary = true, destructive = destructive) { Text(confirm) } },
        )
    }

    private fun awaitVisibleText(label: String) {
        repeat(100) {
            val found = findNodeByText(label)
            if (found != null) return
            SystemClock.sleep(50)
        }
        error("Timed out waiting for visible text: $label")
    }

    private fun findNodeByText(target: String): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
        val roots = buildList {
            runner.uiAutomation.rootInActiveWindow?.let(::add)
            runner.uiAutomation.windows.forEach { w -> w.root?.let(::add) }
        }
        for (root in roots) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                val text = node.text?.toString()
                val desc = node.contentDescription?.toString()
                if (node.isVisibleToUser && (text == target || desc == target)) return node
                repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
            }
        }
        return null
    }

    private fun logPickerPixelCheck(scene: Scene, bitmap: Bitmap, confirmLabel: String, cancelLabel: String) {
        val confirmText = findNodeByText(confirmLabel) ?: return
        val cancelText = findNodeByText(cancelLabel) ?: return
        val confRect = android.graphics.Rect().also(confirmText::getBoundsInScreen)
        val canRect = android.graphics.Rect().also(cancelText::getBoundsInScreen)
        val surface = bitmap.getPixel((canRect.left - 40).coerceIn(0, bitmap.width - 1), canRect.centerY())

        fun maxContrastInk(r: android.graphics.Rect): Int {
            var best = surface
            var bestDist = -1.0
            for (y in r.top.coerceAtLeast(0) until r.bottom.coerceAtMost(bitmap.height)) {
                for (x in r.left.coerceAtLeast(0) until r.right.coerceAtMost(bitmap.width)) {
                    val p = bitmap.getPixel(x, y)
                    val d = colorDist(p, surface)
                    if (d > bestDist) {
                        bestDist = d
                        best = p
                    }
                }
            }
            return best
        }

        val confInk = maxContrastInk(confRect)
        val canInk = maxContrastInk(canRect)
        val sheetBg = if (scene.name.contains("SHEET")) {
            hex(bitmap.getPixel((bitmap.width * 0.5).toInt(), (bitmap.height * 0.90).toInt()))
        } else "n/a"
        Log.i(
            tag,
            "${scene.name}: pickerSurface=${hex(surface)} sheetBg=$sheetBg " +
                "confirmInk=${hex(confInk)} confirmContrast=${"%.2f".format(contrast(confInk, surface))} " +
                "cancelInk=${hex(canInk)} cancelContrast=${"%.2f".format(contrast(canInk, surface))}",
        )
    }

    private fun captureFullDisplay(): Bitmap {
        var shot = runner.uiAutomation.takeScreenshot()
        repeat(5) {
            if (shot != null) return shot
            SystemClock.sleep(100)
            shot = runner.uiAutomation.takeScreenshot()
        }
        error("uiAutomation.takeScreenshot() returned null")
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = node
        while (cur != null) {
            if (cur.isClickable) return cur
            cur = cur.parent
        }
        return node
    }

    private fun logDialogPixelCheck(scene: Scene, bitmap: Bitmap) {
        val deleteText = findNodeByText("Delete") ?: return
        val cancelText = findNodeByText("Cancel") ?: return
        val delBtn = clickableAncestor(deleteText)
        val canBtn = clickableAncestor(cancelText)
        val delRect = android.graphics.Rect().also(delBtn::getBoundsInScreen)
        val canRect = android.graphics.Rect().also(canBtn::getBoundsInScreen)
        val delTextRect = android.graphics.Rect().also(deleteText::getBoundsInScreen)

        // Sample the button interior near its left edge (away from centered label) for fill color.
        val delBg = bitmap.getPixel((delRect.left + 18).coerceIn(0, bitmap.width - 1), delRect.centerY())
        val canBg = bitmap.getPixel((canRect.left + 18).coerceIn(0, bitmap.width - 1), canRect.centerY())

        // Sample brightest/most distinct text pixel inside the Delete text bounds.
        var bestInk = delBg
        var bestDist = -1.0
        for (y in delTextRect.top.coerceAtLeast(0) until delTextRect.bottom.coerceAtMost(bitmap.height)) {
            for (x in delTextRect.left.coerceAtLeast(0) until delTextRect.right.coerceAtMost(bitmap.width)) {
                val p = bitmap.getPixel(x, y)
                val d = colorDist(p, delBg)
                if (d > bestDist) {
                    bestDist = d
                    bestInk = p
                }
            }
        }

        // Sample alert card surface just above the Cancel button, and body text region.
        val alertBg = bitmap.getPixel(canRect.centerX(), (canRect.top - 24).coerceIn(0, bitmap.height - 1))
        val bodyNode = findNodeByText("This removes \"Synthetic lab report\" from your offline planner. You cannot undo this action.")
        val bodyInfo = bodyNode?.let { node ->
            val r = android.graphics.Rect().also(node::getBoundsInScreen)
            var bInk = alertBg
            var bDist = -1.0
            for (y in r.top.coerceAtLeast(0) until r.bottom.coerceAtMost(bitmap.height)) {
                for (x in r.left.coerceAtLeast(0) until r.right.coerceAtMost(bitmap.width)) {
                    val p = bitmap.getPixel(x, y)
                    val d = colorDist(p, alertBg)
                    if (d > bDist) {
                        bDist = d
                        bInk = p
                    }
                }
            }
            "bodyInk=${hex(bInk)} bodyContrast=${"%.2f".format(contrast(bInk, alertBg))}"
        } ?: "body=missing"

        // Sample sheet surface below/outside the alert when present (left margin near bottom).
        val sheetBg = if (scene.name.contains("SHEET")) {
            hex(bitmap.getPixel((bitmap.width * 0.5).toInt(), (bitmap.height * 0.90).toInt()))
        } else "n/a"

        val ratio = contrast(bestInk, delBg)
        Log.i(
            tag,
            "${scene.name}: alertBg=${hex(alertBg)} sheetBg=$sheetBg delBg=${hex(delBg)} canBg=${hex(canBg)} " +
                "delInk=${hex(bestInk)} delContrast=${"%.2f".format(ratio)} $bodyInfo " +
                "delRect=$delRect delTextRect=$delTextRect",
        )
        // Verify neutral fill (not a saturated red fill).
        val delFillChroma = max(Color.red(delBg), max(Color.green(delBg), Color.blue(delBg))) -
            min(Color.red(delBg), min(Color.green(delBg), Color.blue(delBg)))
        assertTrue("${scene.name}: Delete button fill should be neutral, got ${hex(delBg)} (chroma=$delFillChroma)", delFillChroma <= 18)
        assertTrue("${scene.name}: Delete label contrast too low: $ratio (ink=${hex(bestInk)}, bg=${hex(delBg)})", ratio >= 4.0)
    }

    private fun hex(color: Int): String = String.format("#%02X%02X%02X", Color.red(color), Color.green(color), Color.blue(color))

    private fun colorDist(a: Int, b: Int): Double {
        val dr = (Color.red(a) - Color.red(b)).toDouble()
        val dg = (Color.green(a) - Color.green(b)).toDouble()
        val db = (Color.blue(a) - Color.blue(b)).toDouble()
        return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
    }

    private fun luminance(color: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(Color.red(color)) + 0.7152 * ch(Color.green(color)) + 0.0722 * ch(Color.blue(color))
    }

    private fun contrast(a: Int, b: Int): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }
}
