package dev.msritian.portal

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.msritian.ui.prodDashboardPreferences
import java.time.Clock
import java.time.LocalDate

internal object PortalSyncEnvironment {
    fun databaseName(): String = "academic.db"

    fun preferences(context: Context): DataStore<Preferences> = context.prodDashboardPreferences

    fun createSessionTarget(): PortalBridgePolicy.SessionTarget = PortalBridgePolicy.LivePortalTarget

    fun securityCodeRecognizer(context: Context): SecurityCodeRecognizer =
        DdddSecurityCodeRecognizer.shared(context)

    fun clock(): Clock = Clock.systemDefaultZone()

    fun currentDate(): LocalDate = LocalDate.now()
}
