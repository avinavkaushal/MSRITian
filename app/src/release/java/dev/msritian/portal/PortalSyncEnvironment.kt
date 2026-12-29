package dev.msritian.portal

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.msritian.ui.AccentColor
import dev.msritian.ui.Appearance
import dev.msritian.ui.SharedPreferencesThemeCache
import dev.msritian.ui.SyncThemeCache
import dev.msritian.ui.ThemeWriteTracker
import dev.msritian.ui.prodDashboardPreferences
import java.time.Clock
import java.time.LocalDate

internal object PortalSyncEnvironment {
    private val prodThemeTracker = ThemeWriteTracker()

    fun databaseName(): String = "academic.db"

    fun preferences(context: Context): DataStore<Preferences> = context.prodDashboardPreferences

    fun themeCache(context: Context): SyncThemeCache = SharedPreferencesThemeCache(context)

    fun themeWriteTracker(): ThemeWriteTracker = prodThemeTracker

    fun cachedAppearance(context: Context): Appearance? = themeCache(context).readAppearance()?.value

    fun cachedAccent(context: Context): AccentColor? = themeCache(context).readAccent()?.value

    fun createSessionTarget(): PortalBridgePolicy.SessionTarget = PortalBridgePolicy.LivePortalTarget

    fun securityCodeRecognizer(context: Context): SecurityCodeRecognizer =
        PortalSecurityCodeRecognizer.shared(context)

    fun clock(): Clock = Clock.systemDefaultZone()

    fun currentDate(): LocalDate = LocalDate.now()
}
