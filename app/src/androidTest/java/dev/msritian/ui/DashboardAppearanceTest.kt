package dev.msritian.ui

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DashboardAppearanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application

    @Test
    fun cachedLightAppearanceAppliesBeforeDashboardModelLoads() {
        val dbName = "test-appearance-${UUID.randomUUID()}.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) {
            error("Offline appearance test")
        }
        val jobs = mutableListOf<Job>()
        try {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            assertNull(PortalSyncEnvironment.cachedAppearance(app))

            lateinit var firstModel: DashboardModel
            instrumentation.runOnMainSync {
                firstModel = DashboardModel(app).also { jobs += it.viewModelScope.coroutineContext.job }
                firstModel.chooseAppearance(Appearance.LIGHT)
                firstModel.chooseAccent(AccentColor.TEAL)
            }
            assertEquals(Appearance.LIGHT, PortalSyncEnvironment.cachedAppearance(app))
            assertEquals(AccentColor.TEAL, PortalSyncEnvironment.cachedAccent(app))
            assertEquals(Appearance.LIGHT, firstModel.appearance.value)
            assertEquals(AccentColor.TEAL, firstModel.accent.value)

            lateinit var reopenedModel: DashboardModel
            instrumentation.runOnMainSync {
                reopenedModel = DashboardModel(app).also { jobs += it.viewModelScope.coroutineContext.job }
            }
            assertEquals(Appearance.LIGHT, reopenedModel.appearance.value)
            assertEquals(Appearance.LIGHT, reopenedModel.state.value.appearance)
            assertEquals(AccentColor.TEAL, reopenedModel.accent.value)
            assertEquals(AccentColor.TEAL, reopenedModel.state.value.accent)
            assertFalse(resolveDarkTheme(reopenedModel.appearance.value, systemDark = true))

            // Changing accent independently must preserve appearance:
            instrumentation.runOnMainSync {
                reopenedModel.chooseAccent(AccentColor.MONOCHROME)
            }
            assertEquals(Appearance.LIGHT, reopenedModel.appearance.value)
            assertEquals(AccentColor.MONOCHROME, reopenedModel.accent.value)
            assertEquals(AccentColor.MONOCHROME, PortalSyncEnvironment.cachedAccent(app))
            assertEquals(Appearance.LIGHT, PortalSyncEnvironment.cachedAppearance(app))
        } finally {
            // These manually constructed models have no Activity to cancel their collectors.
            runBlocking { jobs.forEach { it.cancelAndJoin() } }
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
