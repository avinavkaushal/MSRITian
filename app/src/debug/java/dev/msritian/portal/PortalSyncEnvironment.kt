package dev.msritian.portal

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dev.msritian.ui.AccentColor
import dev.msritian.ui.Appearance
import dev.msritian.ui.InMemoryThemeCache
import dev.msritian.ui.SharedPreferencesThemeCache
import dev.msritian.ui.SyncThemeCache
import dev.msritian.ui.ThemeWriteTracker
import dev.msritian.ui.prodDashboardPreferences
import java.time.Clock
import java.time.LocalDate

private val Context.testDashboardPreferences: DataStore<Preferences> by preferencesDataStore("test-dashboard")

internal object PortalSyncEnvironment {
    @Volatile
    private var testDbName: String? = null

    @Volatile
    private var useTestPreferences: Boolean = false

    @Volatile
    private var testTargetFactory: (() -> PortalBridgePolicy.SessionTarget)? = null

    @Volatile
    private var testClock: Clock? = null

    @Volatile
    private var testRecognizer: SecurityCodeRecognizer? = null

    private val prodThemeTracker = ThemeWriteTracker()
    private val testThemeCache = InMemoryThemeCache()
    private val testThemeTracker = ThemeWriteTracker()

    fun databaseName(): String = testDbName ?: "academic.db"

    fun preferences(context: Context): DataStore<Preferences> =
        if (useTestPreferences) context.testDashboardPreferences else context.prodDashboardPreferences

    fun themeCache(context: Context): SyncThemeCache =
        if (useTestPreferences) testThemeCache else SharedPreferencesThemeCache(context)

    fun themeWriteTracker(): ThemeWriteTracker =
        if (useTestPreferences) testThemeTracker else prodThemeTracker

    fun cachedAppearance(context: Context): Appearance? =
        themeCache(context).readAppearance()?.value

    fun cachedAccent(context: Context): AccentColor? =
        themeCache(context).readAccent()?.value

    fun createSessionTarget(): PortalBridgePolicy.SessionTarget =
        testTargetFactory?.invoke() ?: PortalBridgePolicy.LivePortalTarget

    fun securityCodeRecognizer(context: Context): SecurityCodeRecognizer =
        testRecognizer ?: PortalSecurityCodeRecognizer.shared(context)

    fun clock(): Clock = testClock ?: Clock.systemDefaultZone()

    fun currentDate(): LocalDate = LocalDate.now(clock())

    internal fun configureTestEnvironment(
        dbName: String,
        clock: Clock? = null,
        targetFactory: (() -> PortalBridgePolicy.SessionTarget)? = null,
    ) {
        require(dbName.startsWith("test-"))
        testDbName = dbName
        useTestPreferences = true
        testClock = clock
        testTargetFactory = targetFactory
        testRecognizer = null
        testThemeCache.clear()
        testThemeTracker.reset()
    }

    internal fun setTestSecurityCodeRecognizer(recognizer: SecurityCodeRecognizer?) {
        testRecognizer = recognizer
    }

    internal fun setTestClock(clock: Clock?) {
        testClock = clock
    }

    internal fun clearTestEnvironment() {
        testDbName = null
        useTestPreferences = false
        testClock = null
        testTargetFactory = null
        testRecognizer = null
        testThemeCache.clear()
        testThemeTracker.reset()
    }
}
