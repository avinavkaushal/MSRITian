package dev.msritian.portal

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.msritian.ui.Appearance
import dev.msritian.ui.prodDashboardPreferences
import dev.msritian.ui.readPersistedAppearanceCache
import dev.msritian.ui.writePersistedAppearanceCache
import java.time.Clock
import java.time.LocalDate

internal object PortalSyncEnvironment {
    fun databaseName(): String = "academic.db"

    fun preferences(context: Context): DataStore<Preferences> = context.prodDashboardPreferences

    fun cachedAppearance(context: Context): Appearance? = readPersistedAppearanceCache(context)

    fun cacheAppearance(context: Context, appearance: Appearance) =
        writePersistedAppearanceCache(context, appearance)

    fun createSessionTarget(): PortalBridgePolicy.SessionTarget = PortalBridgePolicy.LivePortalTarget

    fun securityCodeRecognizer(context: Context): SecurityCodeRecognizer =
        PortalSecurityCodeRecognizer.shared(context)

    fun clock(): Clock = Clock.systemDefaultZone()

    fun currentDate(): LocalDate = LocalDate.now()
}
