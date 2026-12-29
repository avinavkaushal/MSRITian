package dev.msritian.ui

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeDurabilityTest {
    // For a real process boundary, run with -e themeRestart seed, force-stop the debug
    // app, then run with -e themeRestart verify. Only isolated test stores are touched.
    @Test fun completedSelectionsRestoreBeforeDataStoreCollection() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val phase = InstrumentationRegistry.getArguments().getString("themeRestart")
        PortalSyncEnvironment.configureTestEnvironment("test-theme-restart.db") { error("Offline fixture") }
        val store = PortalSyncEnvironment.preferences(app)
        val cache = SharedPreferencesThemeCache(app, "test-theme-restart")
        try {
            if (phase != "verify") {
                cache.clear()
                store.edit { it.clear() }
                val first = ThemePreferenceController(store, cache, ThemeWriteTracker())
                val dark = first.beginAppearanceSelection(Appearance.DARK)
                val green = first.beginAccentSelection(AccentColor.GREEN)
                assertEquals(PersistOutcome.WRITTEN, first.persistAppearanceSelection(Appearance.DARK, dark))
                assertEquals(PersistOutcome.WRITTEN, first.persistAccentSelection(AccentColor.GREEN, green))
            }
            if (phase != "seed") {
                val cold = ThemePreferenceController(store, cache, ThemeWriteTracker())
                assertEquals(Appearance.DARK, cold.appearance.value)
                assertEquals(AccentColor.GREEN, cold.accent.value)
                val snapshot = store.data.first()
                assertEquals(Appearance.DARK.name, snapshot[themePrefKey])
                assertEquals(AccentColor.GREEN.storageKey, snapshot[accentPrefKey])
                assertEquals(CachedThemeEntry(Appearance.DARK, snapshot[themeWriteIdPrefKey]), cache.readAppearance())
                assertEquals(CachedThemeEntry(AccentColor.GREEN, snapshot[accentWriteIdPrefKey]), cache.readAccent())
            }
        } finally {
            if (phase != "seed") {
                cache.clear()
                cache.flush()
                store.edit { it.clear() }
            }
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
