package dev.msritian.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.job
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.MainActivity
import dev.msritian.data.AcademicBatch
import dev.msritian.data.Assessment
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.Profile
import dev.msritian.data.Publication
import dev.msritian.data.courseKey
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.configure
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class Phase5AccentAutomationTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext as Application

    @Test
    fun activityRecreationPreservesAccentAndAppearance() {
        val db = "test-phase5-recreate.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline Phase 5 fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            seedSyntheticProfile(store)
            activity = launch()
            val firstModel = ViewModelProvider(activity)[DashboardModel::class.java]
            runner.runOnMainSync {
                firstModel.chooseAppearance(Appearance.DARK)
                firstModel.chooseAccent(AccentColor.TEAL)
            }
            runBlocking {
                withTimeout(5_000) {
                    firstModel.state.first { it.appearance == Appearance.DARK && it.accent == AccentColor.TEAL }
                }
            }

            // Force genuine Android Activity recreation and require a new resumed instance:
            val originalActivity = activity
            runner.runOnMainSync { originalActivity.recreate() }
            runner.waitForIdleSync()
            val deadline = SystemClock.elapsedRealtime() + 8_000L
            var recreated: MainActivity? = null
            while (recreated == null && SystemClock.elapsedRealtime() < deadline) {
                runner.runOnMainSync {
                    val current = findResumedMainActivity()
                    if (current != null && current !== originalActivity && !current.isDestroyed) {
                        recreated = current
                    }
                }
                if (recreated == null) SystemClock.sleep(50)
            }
            val activeScreen = checkNotNull(recreated) {
                "Expected Activity recreation to produce a new resumed MainActivity instance"
            }
            assertTrue("Recreated activity must be distinct from original", activeScreen !== originalActivity)
            activity = activeScreen
            val recreatedModel = ViewModelProvider(activeScreen)[DashboardModel::class.java]
            runBlocking {
                withTimeout(5_000) {
                    recreatedModel.state.first { it.appearance == Appearance.DARK && it.accent == AccentColor.TEAL }
                }
            }
            assertEquals(Appearance.DARK, recreatedModel.appearance.value)
            assertEquals(AccentColor.TEAL, recreatedModel.accent.value)
            assertEquals(AccentColor.TEAL, PortalSyncEnvironment.cachedAccent(app))
            assertEquals(Appearance.DARK, PortalSyncEnvironment.cachedAppearance(app))
        } finally {
            cleanup(activity, store, db)
        }
    }

    @Test
    fun themeChangesPreserveUnrelatedValidationErrors() {
        val db = "test-appearance-errors.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            seedSyntheticProfile(store)
            activity = launch()
            val model = ViewModelProvider(activity)[DashboardModel::class.java]
            runner.runOnMainSync { model.addProfile("Example", "invalid", "") {} }
            val error = runBlocking { withTimeout(5000) { model.error.first { it != null } } }
            runner.runOnMainSync {
                model.chooseAppearance(Appearance.DARK)
                model.chooseAccent(AccentColor.YELLOW)
            }
            runBlocking {
                withTimeout(5000) {
                    PortalSyncEnvironment.preferences(app).data.first {
                        it[themePrefKey] == "DARK" && it[accentPrefKey] == "YELLOW"
                    }
                }
            }
            assertEquals(error, model.error.value)
        } finally {
            cleanup(activity, store, db)
        }
    }

    @Test
    fun rapidRepeatedAccentSwitchingNeverFreezesAndPersistsLatest() {
        val db = "test-phase5-rapid.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline Phase 5 fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            seedSyntheticProfile(store)
            activity = launch()
            val model = ViewModelProvider(activity)[DashboardModel::class.java]
            runner.runOnMainSync {
                model.chooseAppearance(Appearance.DARK)
                repeat(3) {
                    for (colour in AccentColor.entries) {
                        model.chooseAccent(colour)
                    }
                }
                model.chooseAccent(AccentColor.PURPLE)
            }
            runBlocking {
                withTimeout(5_000) {
                    model.state.first { it.accent == AccentColor.PURPLE && it.appearance == Appearance.DARK }
                }
            }
            assertEquals(AccentColor.PURPLE, model.accent.value)
            assertEquals(AccentColor.PURPLE, PortalSyncEnvironment.cachedAccent(app))
            assertEquals(Appearance.DARK, PortalSyncEnvironment.cachedAppearance(app))
            runBlocking {
                withTimeout(5000) {
                    PortalSyncEnvironment.preferences(app).data.first {
                        it[accentPrefKey] == AccentColor.PURPLE.storageKey &&
                            it[themePrefKey] == Appearance.DARK.name
                    }
                }
            }

            // Switch appearance to SYSTEM while keeping PURPLE — accent must remain intact in both cache and DataStore
            runner.runOnMainSync { model.chooseAppearance(Appearance.SYSTEM) }
            runBlocking {
                withTimeout(5_000) {
                    model.state.first { it.appearance == Appearance.SYSTEM && it.accent == AccentColor.PURPLE }
                    PortalSyncEnvironment.preferences(app).data.first { prefs ->
                        prefs[themePrefKey] == Appearance.SYSTEM.name &&
                            prefs[accentPrefKey] == AccentColor.PURPLE.storageKey
                    }
                }
            }
            assertEquals(AccentColor.PURPLE, model.accent.value)
            assertTrue(resolveDarkTheme(model.appearance.value, systemDark = true))
            assertFalse(resolveDarkTheme(model.appearance.value, systemDark = false))
        } finally {
            cleanup(activity, store, db)
        }
    }

    @Test
    fun accentPickerExposesAccessibleRadioSemanticsAndMinTouchTargets() {
        val db = "test-phase5-a11y.db"
        PortalSyncEnvironment.configureTestEnvironment(db) { error("Offline Phase 5 fixture") }
        val store = PortalAccountStore(app)
        var activity: MainActivity? = null
        try {
            seedSyntheticProfile(store)
            activity = launch()
            val model = ViewModelProvider(activity)[DashboardModel::class.java]
            runner.runOnMainSync {
                model.chooseAppearance(Appearance.LIGHT)
                model.chooseAccent(AccentColor.ORANGE)
            }
            runBlocking {
                withTimeout(5_000) {
                    model.state.first { it.appearance == Appearance.LIGHT && it.accent == AccentColor.ORANGE }
                }
            }
            clickLabel("Profile")
            clickLabel("Settings")
            awaitLabel("Accent Colour")
            val minPx = (48 * activity.resources.displayMetrics.density).toInt()

            var checkedCount = 0
            @Suppress("DEPRECATION")
            for (colour in AccentColor.entries) {
                val node = awaitNode(colour.label) { it.contentDescription?.toString() == colour.label }
                val radio = generateSequence(node) { it.parent }.firstOrNull { it.isCheckable || it.isSelected }
                check(radio != null) { "Missing checkable radio ancestor for ${colour.label}" }
                val r = Rect().also { radio.getBoundsInScreen(it) }
                assertTrue("${colour.label} width ${r.width()} < $minPx", r.width() >= minPx)
                assertTrue("${colour.label} height ${r.height()} < $minPx", r.height() >= minPx)
                val isChecked = radio.isChecked || radio.isSelected
                if (colour == AccentColor.ORANGE) {
                    assertTrue("Expected Orange selected", isChecked)
                    checkedCount++
                } else {
                    assertFalse("Expected ${colour.label} unselected", isChecked)
                    if (isChecked) checkedCount++
                }
            }
            assertEquals("Exactly one accent radio must be selected", 1, checkedCount)
            awaitNode("visible Orange label") { it.text?.toString() == AccentColor.ORANGE.label }
        } finally {
            cleanup(activity, store, db)
        }
    }

    @Test
    fun realSharedPreferencesThemeCacheRoundTripsIndependently() {
        val spName = THEME_CACHE_PREFS
        val sp = app.getSharedPreferences(spName, Context.MODE_PRIVATE)
        val snapshot = sp.all.toMap()
        try {
            val cache = SharedPreferencesThemeCache(app)
            cache.clear()
            cache.writeAppearance(Appearance.DARK, writeId = "p5-app-1", pending = true)
            cache.writeAccent(AccentColor.GREEN, writeId = "p5-acc-1", pending = false)

            val freshAppearance = cache.readAppearance()
            val freshAccent = cache.readAccent()
            assertEquals(Appearance.DARK, freshAppearance?.value)
            assertEquals("p5-app-1", freshAppearance?.writeId)
            assertEquals(true, freshAppearance?.pending)
            assertEquals(AccentColor.GREEN, freshAccent?.value)
            assertEquals("p5-acc-1", freshAccent?.writeId)
            assertEquals(false, freshAccent?.pending)
        } finally {
            sp.edit().clear().apply {
                snapshot.forEach { (k, v) ->
                    when (v) {
                        is String -> putString(k, v)
                        is Boolean -> putBoolean(k, v)
                        is Long -> putLong(k, v)
                        is Int -> putInt(k, v)
                        is Float -> putFloat(k, v)
                    }
                }
            }.commit()
        }
    }

    @Test
    fun attendanceBenchmarkStatusColorsAndPublishedZeroesUnaffectedByAccent() {
        for (dark in listOf(false, true)) {
            for (preset in AccentColor.entries) {
                val c = if (dark) msritianDarkColors(preset) else msritianLightColors(preset)
                assertEquals(c.error, benchmarkRingColor(AttendanceBenchmarkBand.BELOW_75, false, c))
                assertEquals(c.warning, benchmarkRingColor(AttendanceBenchmarkBand.BETWEEN_75_85, false, c))
                assertEquals(c.success, benchmarkRingColor(AttendanceBenchmarkBand.AT_OR_ABOVE_85, false, c))
                assertEquals(c.warning, benchmarkRingColor(AttendanceBenchmarkBand.AT_OR_ABOVE_85, true, c))
            }
        }
        // Verify published zero marks remain non-null 0.0 under accent theming (domain preservation).
        val zero = Assessment("cs", "p1", "Quiz 1", "Quiz", Publication.PUBLISHED, 0.0, 10.0)
        assertEquals(0.0, zero.marks)
        assertEquals(10.0, zero.maximum)
    }

    private fun seedSyntheticProfile(store: PortalAccountStore) {
        val account = store.configure("UIFIXTURE", LocalDate.of(2000, 1, 1))
        val profile = Profile("portal-${account.id}-5", "MIRA EXAMPLE", 5, branch = "EI")
        val course = Course(
            courseKey(profile.id, "24EI51"), profile.id, "24EI51", "Control Systems",
            CourseType.THEORY, present = 18, absent = 2, conducted = 20,
            reportedPercent = 90.0, finalCie = 44.0, maxCie = 50.0,
        )
        runBlocking {
            PortalSyncEnvironment.preferences(app).edit { it.clear() }
            DashboardModel.sharedRepository(app).savePortalBatch(
                AcademicBatch(
                    profile,
                    listOf(CourseSnapshot(course, listOf(Assessment(course.id, "q1", "Q1", "Quiz", Publication.PUBLISHED, 0.0, 10.0)))),
                ),
                System.currentTimeMillis(),
            )
        }
    }

    private fun launch(): MainActivity =
        runner.startActivitySync(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity

    private fun findResumedMainActivity(): MainActivity? {
        val activities = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
            .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
        return activities.filterIsInstance<MainActivity>().firstOrNull()
    }

    private fun findNodes(predicate: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> =
        runner.uiAutomation.rootInActiveWindow?.let { root ->
            val out = mutableListOf<AccessibilityNodeInfo>()
            val q = ArrayDeque<AccessibilityNodeInfo>()
            q.add(root)
            while (q.isNotEmpty()) {
                val n = q.removeFirst()
                for (i in 0 until n.childCount) n.getChild(i)?.let(q::add)
                if (n.packageName == app.packageName && predicate(n)) out += n
            }
            out
        }.orEmpty()

    private fun awaitLabel(label: String) =
        awaitNode(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }

    private fun awaitNode(desc: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (Build.VERSION.SDK_INT >= 34) runner.uiAutomation.clearCache()
            val m = findNodes { it.isVisibleToUser && predicate(it) }.firstOrNull()
            if (m != null) return m
            SystemClock.sleep(100)
        }
        error("Timed out waiting for: $desc")
    }

    private fun clickLabel(label: String) {
        val node = awaitLabel(label)
        var action: AccessibilityNodeInfo? = node
        while (action != null && !action.isClickable) action = action.parent
        if (action?.isEnabled == true && action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        val r = Rect().also { node.getBoundsInScreen(it) }
        val t = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY(), 0)
        val up = android.view.MotionEvent.obtain(t, t + 35L, android.view.MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY(), 0)
        try {
            runner.uiAutomation.injectInputEvent(down, true)
            SystemClock.sleep(35L)
            runner.uiAutomation.injectInputEvent(up, true)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun cleanup(activity: MainActivity?, store: PortalAccountStore, db: String) {
        activity?.let { screen ->
            val modelJob = ViewModelProvider(screen)[DashboardModel::class.java].viewModelScope.coroutineContext.job
            runner.runOnMainSync { screen.finish() }
            runBlocking { withTimeout(5000) { modelJob.join() } }
        }
        runner.waitForIdleSync()
        store.forget()
        DashboardModel.closeSharedDatabase()
        app.deleteDatabase(db)
        runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
        PortalSyncEnvironment.clearTestEnvironment()
    }
}
