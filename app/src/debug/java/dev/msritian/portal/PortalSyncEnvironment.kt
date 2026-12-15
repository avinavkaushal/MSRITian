package dev.msritian.portal

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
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

    fun databaseName(): String = testDbName ?: "academic.db"

    fun preferences(context: Context): DataStore<Preferences> =
        if (useTestPreferences) context.testDashboardPreferences else context.prodDashboardPreferences

    fun createSessionTarget(): PortalBridgePolicy.SessionTarget =
        testTargetFactory?.invoke() ?: PortalBridgePolicy.LivePortalTarget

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
    }

    internal fun setTestClock(clock: Clock?) {
        testClock = clock
    }

    internal fun clearTestEnvironment() {
        testDbName = null
        useTestPreferences = false
        testClock = null
        testTargetFactory = null
    }
}
