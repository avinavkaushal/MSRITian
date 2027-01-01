package dev.msritian.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import org.junit.Test
import kotlin.math.roundToInt

class ThemeShortcutTest {
    @Test fun wipeRevealsFromShortcutAndReturnsToSolidSurface() {
        org.junit.Assume.assumeTrue(android.animation.ValueAnimator.areAnimatorsEnabled())
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        val dark = androidx.compose.runtime.mutableStateOf(false)
        val metrics = activity.resources.displayMetrics
        val origin = androidx.compose.ui.geometry.Offset(metrics.widthPixels * 3.5f / 32, metrics.heightPixels * 4.5f / 32)
        val shortcut = androidx.compose.ui.geometry.Rect(origin, 24f * metrics.density)
        lateinit var wipe: ThemeWipe
        try {
            runner.runOnMainSync {
                activity.setContent {
                    wipe = rememberThemeWipe(true, dark.value, shortcutBounds = { shortcut }) { dark.value = it == Appearance.DARK }
                    Box(wipe.modifier.fillMaxSize().background(if (dark.value) Color.Black else Color.White))
                }
            }
            runner.uiAutomation.waitForIdle(400, 5000)
            val sample = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            var shortcutDark = false
            fun frame(): Pair<Boolean, Boolean> {
                val latch = java.util.concurrent.CountDownLatch(1)
                var result = -1
                android.view.PixelCopy.request(activity.window, sample, {
                    result = it
                    latch.countDown()
                }, android.os.Handler(android.os.Looper.getMainLooper()))
                check(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
                check(result == android.view.PixelCopy.SUCCESS)
                shortcutDark = android.graphics.Color.red(sample.getPixel(3, 4)) < 128
                return (android.graphics.Color.red(sample.getPixel(3, 6)) < 128) to
                    (android.graphics.Color.red(sample.getPixel(28, 28)) < 128)
            }
            // The near sample sits just outside the live shortcut. Wait for the
            // actual surface to be submitted before requesting the first capture.
            runner.waitForIdleSync()
            check(frame() == (false to false))
            for (target in listOf(true, false)) {
                runner.runOnMainSync { wipe.choose(oppositeAppearance(dark.value), origin) }
                val end = android.os.SystemClock.elapsedRealtime() + 2000
                var radial = false
                while (android.os.SystemClock.elapsedRealtime() < end) {
                    val pixels = frame()
                    if (pixels == (true to false) && shortcutDark == target) radial = true
                    if (pixels == (target to target)) break
                    android.os.SystemClock.sleep(16)
                }
                check(radial) { "Missing live shortcut during intermediate radial mask toward dark=$target" }
                android.os.SystemClock.sleep(500)
                check(frame() == (target to target))
            }
            sample.recycle()
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }

    @Test fun offCenterShortcutsRenderCrescentAndRays() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val activity = runner.startActivitySync(Intent(runner.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        val centers = mutableMapOf<Boolean, androidx.compose.ui.geometry.Offset>()
        val ready = java.util.concurrent.CountDownLatch(2)
        try {
            runner.runOnMainSync {
                activity.setContent {
                    Column(Modifier.padding(start = 72.dp, top = 96.dp)) {
                        for (dark in listOf(false, true)) DashboardTheme(dark) {
                            Box(Modifier.background(Color.White).onGloballyPositioned {
                                if (centers.put(dark, it.boundsInWindow().center) == null) ready.countDown()
                            }) { ThemeShortcut(dark, true) { _, _ -> } }
                        }
                    }
                }
            }
            check(ready.await(10, java.util.concurrent.TimeUnit.SECONDS))
            runner.runOnMainSync {
                val view = activity.window.decorView
                val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(frame))
                fun ink(dark: Boolean, dx: Int, dy: Int = 0): Boolean {
                    val center = centers.getValue(dark)
                    val x = center.x + dx * view.resources.displayMetrics.density
                    val y = center.y + dy * view.resources.displayMetrics.density
                    return frame.getPixel(x.roundToInt(), y.roundToInt()) != android.graphics.Color.WHITE
                }
                check(ink(false, 10) && ink(false, 0, 10) && !ink(false, -5) && !ink(false, 7)) {
                    "Expected an outlined crescent opening upper left"
                }
                check(ink(false, -8, -8) && ink(false, -2, -4)) { "Moon sparkles missing" }
                check(ink(true, 0) && !ink(true, 7) && ink(true, 10)) { "Sun ray missing" }
                frame.recycle()
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
