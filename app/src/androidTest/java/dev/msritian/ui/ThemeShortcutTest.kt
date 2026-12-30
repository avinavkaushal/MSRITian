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
                fun ink(dark: Boolean, dx: Int): Boolean {
                    val center = centers.getValue(dark)
                    val x = center.x + dx * view.resources.displayMetrics.density
                    return frame.getPixel(x.roundToInt(), center.y.roundToInt()) != android.graphics.Color.WHITE
                }
                check(ink(false, -5) && !ink(false, 5)) { "Moon cutout missing" }
                check(ink(true, 0) && !ink(true, 7) && ink(true, 10)) { "Sun ray missing" }
                frame.recycle()
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
        }
    }
}
