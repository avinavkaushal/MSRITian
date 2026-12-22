package dev.msritian.data

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.widget.HomeWidgetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

internal object SmartTimetableStore {
    private fun overridesKey(): Preferences.Key<String> =
        stringPreferencesKey("phase9_smart_timetable_overrides_${PortalSyncEnvironment.databaseName()}")

    fun loadOverrides(prefs: Preferences, profileId: String): List<SmartTimetableOverride> =
        decodeSmartOverrides(prefs[overridesKey()]).filter { it.profileId == profileId }

    fun observeOverrides(context: Context, profileId: String): Flow<List<SmartTimetableOverride>> {
        val key = overridesKey()
        return PortalSyncEnvironment.preferences(context)
            .data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { prefs ->
                decodeSmartOverrides(prefs[key]).filter { it.profileId == profileId }
            }
            .distinctUntilChanged()
    }

    suspend fun mergeBackup(context: Context, changes: List<SmartTimetableOverride>) {
        if (changes.isEmpty()) return
        PortalSyncEnvironment.preferences(context).edit { prefs ->
            val key = overridesKey()
            val current = decodeSmartOverrides(prefs[key])
            check(encodeSmartOverrides(current) == prefs[key].orEmpty())
            val ids = current.mapTo(mutableSetOf()) { it.profileId to it.id }
            val dates = current.mapTo(mutableSetOf()) { Triple(it.profileId, it.sourceEntryId, it.sourceDate) }
            val missing = changes.filter {
                ids.add(it.profileId to it.id) && (it.kind == SmartOverrideKind.EXTRA ||
                    dates.add(Triple(it.profileId, it.sourceEntryId, it.sourceDate)))
            }
            if (missing.isNotEmpty()) prefs[key] = encodeSmartOverrides(current + missing)
        }
    }

    suspend fun saveOverride(context: Context, override: SmartTimetableOverride) {
        require(override.id.isNotBlank() && override.profileId.isNotBlank()) { "Invalid override scope." }
        withContext(Dispatchers.IO) {
            val key = overridesKey()
            PortalSyncEnvironment.preferences(context).edit { prefs ->
                val current = decodeSmartOverrides(prefs[key])
                val filtered = current.filterNot { existing ->
                    (existing.profileId == override.profileId && existing.id == override.id) || (
                        override.kind != SmartOverrideKind.EXTRA &&
                            existing.profileId == override.profileId &&
                            existing.kind != SmartOverrideKind.EXTRA &&
                            existing.sourceEntryId == override.sourceEntryId &&
                            existing.sourceDate == override.sourceDate
                        )
                }
                val encoded = encodeSmartOverrides(filtered + override)
                if (encoded.isEmpty()) prefs.remove(key) else prefs[key] = encoded
            }
        }
        HomeWidgetManager.refresh(context)
    }

    suspend fun removeOverride(context: Context, profileId: String, overrideId: String) {
        withContext(Dispatchers.IO) {
            val key = overridesKey()
            PortalSyncEnvironment.preferences(context).edit { prefs ->
                val current = decodeSmartOverrides(prefs[key])
                val updated = current.filterNot { it.profileId == profileId && it.id == overrideId }
                if (updated.size != current.size) {
                    val encoded = encodeSmartOverrides(updated)
                    if (encoded.isEmpty()) prefs.remove(key) else prefs[key] = encoded
                }
            }
        }
        HomeWidgetManager.refresh(context)
    }

    suspend fun clearProfileOverrides(context: Context, profileId: String) {
        withContext(Dispatchers.IO) {
            val key = overridesKey()
            PortalSyncEnvironment.preferences(context).edit { prefs ->
                val current = decodeSmartOverrides(prefs[key])
                val updated = current.filterNot { it.profileId == profileId }
                if (updated.size != current.size) {
                    val encoded = encodeSmartOverrides(updated)
                    if (encoded.isEmpty()) prefs.remove(key) else prefs[key] = encoded
                }
            }
        }
        HomeWidgetManager.refresh(context)
    }
}

@Composable
internal fun rememberSmartTimetableOverrides(profileId: String?): List<SmartTimetableOverride> {
    if (LocalInspectionMode.current || profileId == null) return emptyList()
    val context = LocalContext.current.applicationContext
    val dbName = PortalSyncEnvironment.databaseName()
    val flow = remember(context, profileId, dbName) {
        SmartTimetableStore.observeOverrides(context, profileId)
    }
    val overrides by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    return overrides
}
