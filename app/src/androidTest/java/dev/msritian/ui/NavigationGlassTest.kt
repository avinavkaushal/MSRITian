package dev.msritian.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.MotionEvent
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.portal.PortalSyncEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class NavigationGlassTest {
    @Test fun bothThemesRefractAndTrackThePage() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext
        PortalSyncEnvironment.configureTestEnvironment("test-glass-fixture.db") { error("Offline fixture") }
        val activity = runner.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        try {
            val motion = DockMotion()
            val positions = LinkedBlockingQueue<Float>()
            var selected by mutableStateOf(Tab.HOME)
            var dark by mutableStateOf(false)
            // Start on the first probe so the layout frame it publishes is the
            // first frame the loop expects.
            var split by mutableIntStateOf(6)
            var sample by mutableStateOf(Offset.Zero)
            val density = activity.resources.displayMetrics.density
            var lensX by mutableFloatStateOf(40f * density)
            var stripe = Offset.Zero
            val frames = LinkedBlockingQueue<Pair<Boolean, Int>>()
            runner.runOnMainSync {
                activity.setContent {
                    DashboardTheme(dark) {
                        val layer = rememberGraphicsLayer()
                        // Accessibility idle can precede the first layout. Wait for the measured
                        // dock, the effect layer and the updated page to reach the window.
                        LaunchedEffect(sample, dark, split) {
                            if (sample != Offset.Zero) {
                                val frame = dark to split
                                repeat(3) { withFrameNanos { } }
                                frames.offer(frame)
                            }
                        }
                        Box(Modifier.fillMaxSize()) {
                            Canvas(Modifier.fillMaxSize().drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }) {
                                drawRect(androidx.compose.ui.graphics.Color.Red)
                                val y = sample.y + (split - 4).dp.toPx()
                                drawRect(androidx.compose.ui.graphics.Color.Blue, Offset(0f, y), Size(size.width, size.height))
                            }
                            // A high-contrast synthetic glyph edge isolates RGB dispersion.
                            Canvas(Modifier.align(Alignment.Center).size(200.dp, 54.dp)
                                .onGloballyPositioned {
                                    stripe = it.positionInWindow() + Offset(80.dp.value * density, it.size.height / 2f)
                                }
                                .tabLens({ lensX }, { 80f * density }, { 1f }, { 0f })) {
                                drawRect(androidx.compose.ui.graphics.Color.Black)
                                drawRect(androidx.compose.ui.graphics.Color.White, Offset(81.7.dp.toPx(), 0f))
                            }
                            Box(Modifier.align(Alignment.BottomCenter).onGloballyPositioned {
                                // The dock starts 8dp below the bar container.
                                sample = it.positionInWindow() + Offset(it.size.width / 2f, 12f * density)
                            }) {
                                // Recreate the host exactly at the Profile boundary.
                                key(selected == Tab.PROFILE) {
                                    TabBar(selected, layer, motion = motion) { selected = it }
                                }
                                LaunchedEffect(motion, sample) {
                                    if (sample == Offset.Zero) return@LaunchedEffect
                                    snapshotFlow { motion.position(0f).value }.collect { positions.offer(it) }
                                }
                            }
                        }
                    }
                }
            }
            // Only copy a single pixel of this synthetic window. Nothing is persisted.
            fun pixel(point: Offset = sample): Int {
                runner.waitForIdleSync()
                val x = point.x.roundToInt()
                val y = point.y.roundToInt()
                val out = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                val latch = CountDownLatch(1)
                var status = -1
                runner.runOnMainSync {
                    PixelCopy.request(activity.window, Rect(x, y, x + 1, y + 1), out, {
                        status = it
                        latch.countDown()
                    }, Handler(Looper.getMainLooper()))
                }
                assertTrue(latch.await(5, TimeUnit.SECONDS))
                assertEquals(PixelCopy.SUCCESS, status)
                return out.getPixel(0, 0).also { out.recycle() }
            }
            // The page boundary sits (probe - 4) dp below the sampled pixel.
            // At this point the old lens sampled ~9.5 dp inward, so a 5 dp
            // boundary read blue. The softened lens samples ~4 dp inward, so a
            // 2 dp boundary still reads blue but a 5 dp one reads red.
            for (night in listOf(false, true)) {
                for ((probe, blue) in listOf(6 to true, 9 to false, 26 to false)) {
                    runner.runOnMainSync { dark = night; split = probe }
                    assertEquals(night to probe, frames.poll(8, TimeUnit.SECONDS))
                    val color = pixel()
                    val blueMinusRed = Color.blue(color) - Color.red(color)
                    // A 1:1 bar would read red at 2 dp; the old lens read blue at 5 dp.
                    assertTrue("Dark=$night split=$probe blue-red=$blueMinusRed",
                        if (blue) blueMinusRed > 45 else blueMinusRed < -45)
                }
            }

            val refracted = pixel(stripe)
            assertTrue("Expected a blue fringe at the right rim", Color.blue(refracted) - Color.red(refracted) > 40)
            runner.runOnMainSync { lensX = 150f * density }
            val timeout = SystemClock.uptimeMillis() + 4000
            while (Color.blue(pixel(stripe)) > 10 && SystemClock.uptimeMillis() < timeout) SystemClock.sleep(32)
            assertTrue("Fringe should follow the lens", Color.blue(pixel(stripe)) <= 10)

            // Probe the synthetic red strip 2 dp above the dock at each tab center.
            val slot = (minOf(sample.x * 2 - 28 * density, 480 * density) - 10 * density) / 4
            val home = sample - Offset(slot * 1.5f, 6 * density)
            val academics = home + Offset(slot, 0f)
            val resting = pixel(home)
            val down = SystemClock.uptimeMillis()
            fun touch(action: Int, point: Offset) {
                runner.runOnMainSync {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                        point.x, point.y + 34 * density, 0)
                    try { assertTrue(activity.dispatchTouchEvent(event)) } finally { event.recycle() }
                }
            }
            fun awaitRim(point: Offset, raised: Boolean) {
                val deadline = SystemClock.uptimeMillis() + 4000
                do {
                    val color = pixel(point)
                    val difference = maxOf(
                        kotlin.math.abs(Color.green(color) - Color.green(resting)),
                        kotlin.math.abs(Color.blue(color) - Color.blue(resting)),
                    )
                    if (if (raised) difference > 25 else difference < 10) return
                    SystemClock.sleep(32)
                } while (SystemClock.uptimeMillis() < deadline)
                fail("Expected raised=$raised at $point: ${resting.toUInt().toString(16)} -> ${pixel(point).toUInt().toString(16)}")
            }
            touch(MotionEvent.ACTION_DOWN, home)
            awaitRim(home, true)
            touch(MotionEvent.ACTION_MOVE, academics)
            awaitRim(academics, true)
            awaitRim(home, false)
            touch(MotionEvent.ACTION_UP, academics)
            awaitRim(academics, false)
            runner.runOnMainSync { assertEquals(Tab.ACADEMICS, selected) }
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                fun glide(from: Tab, to: Tab) {
                    val start = (from.ordinal + .5f) * slot
                    val end = (to.ordinal + .5f) * slot
                    positions.clear()
                    runner.runOnMainSync { selected = to }
                    var intermediate = false
                    val deadline = SystemClock.uptimeMillis() + 4000
                    while (SystemClock.uptimeMillis() < deadline) {
                        val x = positions.poll(500, TimeUnit.MILLISECONDS) ?: continue
                        val progress = (x - start) / (end - start)
                        if (progress in 0.03f..0.97f) intermediate = true
                        if (kotlin.math.abs(x - end) < 2f) {
                            assertTrue("Missing intermediate frame from $from to $to", intermediate)
                            return
                        }
                    }
                    fail("Pill did not reach $to")
                }
                glide(Tab.ACADEMICS, Tab.PROFILE)
                glide(Tab.PROFILE, Tab.HOME)
                glide(Tab.HOME, Tab.PLANNER)
                glide(Tab.PLANNER, Tab.HOME)
                glide(Tab.HOME, Tab.ACADEMICS)
                glide(Tab.ACADEMICS, Tab.PLANNER)
                glide(Tab.PLANNER, Tab.ACADEMICS)
                glide(Tab.ACADEMICS, Tab.PROFILE)
                glide(Tab.PROFILE, Tab.ACADEMICS)
                glide(Tab.ACADEMICS, Tab.HOME)
            }
        } finally {
            runner.runOnMainSync { activity.finish() }
            runner.waitForIdleSync()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase("test-glass-fixture.db")
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
