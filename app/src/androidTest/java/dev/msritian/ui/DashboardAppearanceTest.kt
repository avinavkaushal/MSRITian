package dev.msritian.ui

import android.app.Application
import androidx.datastore.preferences.core.edit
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
        try {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            assertNull(PortalSyncEnvironment.cachedAppearance(app))

            lateinit var firstModel: DashboardModel
            instrumentation.runOnMainSync {
                firstModel = DashboardModel(app)
                firstModel.chooseAppearance(Appearance.LIGHT)
            }
            assertEquals(Appearance.LIGHT, PortalSyncEnvironment.cachedAppearance(app))
            assertEquals(Appearance.LIGHT, firstModel.appearance.value)

            lateinit var reopenedModel: DashboardModel
            instrumentation.runOnMainSync {
                reopenedModel = DashboardModel(app)
            }
            assertEquals(Appearance.LIGHT, reopenedModel.appearance.value)
            assertEquals(Appearance.LIGHT, reopenedModel.state.value.appearance)
            assertFalse(resolveDarkTheme(reopenedModel.appearance.value, systemDark = true))
        } finally {
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            runBlocking { PortalSyncEnvironment.preferences(app).edit { it.clear() } }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
