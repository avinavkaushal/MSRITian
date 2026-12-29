package dev.msritian.ui

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException
import java.util.UUID

internal const val THEME_CACHE_PREFS = "dashboard_appearance"
internal const val APPEARANCE_CACHE_KEY = "theme"
internal const val APPEARANCE_WRITE_ID_CACHE_KEY = "theme_write_id"
internal const val APPEARANCE_PENDING_CACHE_KEY = "theme_pending"
internal const val ACCENT_CACHE_KEY = "accent"
internal const val ACCENT_WRITE_ID_CACHE_KEY = "accent_write_id"
internal const val ACCENT_PENDING_CACHE_KEY = "accent_pending"

internal val themePrefKey = stringPreferencesKey("theme")
internal val themeWriteIdPrefKey = stringPreferencesKey("theme_write_id")
internal val accentPrefKey = stringPreferencesKey("accent")
internal val accentWriteIdPrefKey = stringPreferencesKey("accent_write_id")

// Legacy Phase 2 keys: ignored on read and stripped on write so stale stored numbers never block user choices.
internal val legacyThemeSeqPrefKey = longPreferencesKey("theme_seq")
internal val legacyAccentSeqPrefKey = longPreferencesKey("accent_seq")

internal enum class PersistOutcome {
    WRITTEN,
    SUPERSEDED,
}

internal data class WriteToken(val writeId: String = UUID.randomUUID().toString())

internal data class CachedThemeEntry<T>(
    val value: T,
    val writeId: String? = null,
    val pending: Boolean = false,
)

internal interface SyncThemeCache {
    fun readAppearance(): CachedThemeEntry<Appearance>?
    fun writeAppearance(value: Appearance, writeId: String?, pending: Boolean)
    fun readAccent(): CachedThemeEntry<AccentColor>?
    fun writeAccent(value: AccentColor, writeId: String?, pending: Boolean)
    suspend fun flush() = Unit
    fun clear()
}

internal class SharedPreferencesThemeCache(
    private val context: Context,
    private val name: String = THEME_CACHE_PREFS,
) : SyncThemeCache {
    private fun prefs() = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    // Wait for outstanding apply() writes without holding a tracker lock or rewriting
    // a newer selection. The immediate in-memory update still happens on tap.
    override suspend fun flush() = withContext(Dispatchers.IO) {
        if (!prefs().edit().commit()) throw IOException("Could not flush theme cache")
    }

    override fun readAppearance(): CachedThemeEntry<Appearance>? {
        val sp = prefs()
        val parsed = parseCachedAppearance(sp.getString(APPEARANCE_CACHE_KEY, null)) ?: return null
        return CachedThemeEntry(
            value = parsed,
            writeId = sp.getString(APPEARANCE_WRITE_ID_CACHE_KEY, null),
            pending = sp.getBoolean(APPEARANCE_PENDING_CACHE_KEY, false),
        )
    }

    override fun writeAppearance(value: Appearance, writeId: String?, pending: Boolean) {
        prefs().edit().apply {
            putString(APPEARANCE_CACHE_KEY, value.name)
            if (writeId != null) putString(APPEARANCE_WRITE_ID_CACHE_KEY, writeId)
            else remove(APPEARANCE_WRITE_ID_CACHE_KEY)
            putBoolean(APPEARANCE_PENDING_CACHE_KEY, pending)
        }.apply()
    }

    override fun readAccent(): CachedThemeEntry<AccentColor>? {
        val sp = prefs()
        val parsed = parseCachedAccent(sp.getString(ACCENT_CACHE_KEY, null)) ?: return null
        return CachedThemeEntry(
            value = parsed,
            writeId = sp.getString(ACCENT_WRITE_ID_CACHE_KEY, null),
            pending = sp.getBoolean(ACCENT_PENDING_CACHE_KEY, false),
        )
    }

    override fun writeAccent(value: AccentColor, writeId: String?, pending: Boolean) {
        prefs().edit().apply {
            putString(ACCENT_CACHE_KEY, value.storageKey)
            if (writeId != null) putString(ACCENT_WRITE_ID_CACHE_KEY, writeId)
            else remove(ACCENT_WRITE_ID_CACHE_KEY)
            putBoolean(ACCENT_PENDING_CACHE_KEY, pending)
        }.apply()
    }

    override fun clear() {
        prefs().edit()
            .remove(APPEARANCE_CACHE_KEY)
            .remove(APPEARANCE_WRITE_ID_CACHE_KEY)
            .remove(APPEARANCE_PENDING_CACHE_KEY)
            .remove(ACCENT_CACHE_KEY)
            .remove(ACCENT_WRITE_ID_CACHE_KEY)
            .remove(ACCENT_PENDING_CACHE_KEY)
            .apply()
    }
}

internal class InMemoryThemeCache : SyncThemeCache {
    @Volatile private var appearance: CachedThemeEntry<Appearance>? = null
    @Volatile private var accent: CachedThemeEntry<AccentColor>? = null

    override fun readAppearance(): CachedThemeEntry<Appearance>? = appearance

    override fun writeAppearance(value: Appearance, writeId: String?, pending: Boolean) {
        appearance = CachedThemeEntry(value, writeId, pending)
    }

    override fun readAccent(): CachedThemeEntry<AccentColor>? = accent

    override fun writeAccent(value: AccentColor, writeId: String?, pending: Boolean) {
        accent = CachedThemeEntry(value, writeId, pending)
    }

    override fun clear() {
        appearance = null
        accent = null
    }
}

/**
 * One live selection per field and backing store. A token identifies the latest local
 * choice even after edit returns, so a delayed older snapshot cannot roll it back.
 * Reset detaches existing controllers from the next test environment.
 */
internal class FieldWriteTracker<T> {
    private var state: MutableStateFlow<T>? = null
    private var latest: WriteToken? = null
    private var writing = false

    @Synchronized
    fun state(initial: T): StateFlow<T> =
        (state ?: MutableStateFlow(initial).also { state = it }).asStateFlow()

    @Synchronized
    fun begin(value: T, save: (WriteToken) -> Unit): WriteToken {
        val token = WriteToken()
        latest = token
        writing = true
        save(token)
        checkNotNull(state).value = value
        return token
    }

    @Synchronized
    fun resumePending(read: () -> CachedThemeEntry<T>?): Pair<T, WriteToken>? {
        if (writing) return null
        val entry = read()?.takeIf { it.pending } ?: return null
        val token = entry.writeId?.let(::WriteToken) ?: WriteToken()
        latest = token
        writing = true
        return entry.value to token
    }

    @Synchronized
    fun accept(value: T, writeId: String?, save: () -> Unit) {
        if (latest != null && latest?.writeId != writeId) return
        save()
        state?.value = value
    }

    @Synchronized
    fun isLatest(token: WriteToken) = latest === token

    @Synchronized
    fun hasInFlight() = writing

    @Synchronized
    fun finish(token: WriteToken, committed: Boolean, save: () -> Unit) {
        if (latest !== token) return
        writing = false
        if (committed) save()
    }

    @Synchronized
    fun reset() {
        state = null
        latest = null
        writing = false
    }
}

internal class ThemeWriteTracker {
    val appearance = FieldWriteTracker<Appearance>()
    val accent = FieldWriteTracker<AccentColor>()

    fun reset() {
        appearance.reset()
        accent.reset()
    }
}

private fun defaultRetryBackoffMillis(attempt: Long): Long =
    minOf(100L shl attempt.coerceAtMost(6L).toInt(), 5_000L)

internal class ThemePreferenceController(
    private val dataStore: DataStore<Preferences>,
    private val cache: SyncThemeCache,
    private val tracker: ThemeWriteTracker,
    private val retryDelayMillis: (attempt: Long) -> Long = ::defaultRetryBackoffMillis,
) {
    val appearance = tracker.appearance.state(cache.readAppearance()?.value ?: Appearance.SYSTEM)
    val accent = tracker.accent.state(cache.readAccent()?.value ?: AccentColor.DEFAULT)

    private val snapshots = dataStore.data.retryWhen { cause, attempt ->
        if (cause !is IOException) return@retryWhen false
        delay(retryDelayMillis(attempt))
        true
    }

    // A previous process may have stopped after caching a choice but before committing it.
    // Retry once per observation session with the same bounded policy as a user edit.
    private suspend fun <T> recover(
        field: FieldWriteTracker<T>,
        read: () -> CachedThemeEntry<T>?,
        persist: suspend (T, WriteToken) -> PersistOutcome,
    ) {
        val (value, token) = field.resumePending(read) ?: return
        try {
            persist(value, token)
        } catch (_: IOException) {
            // Keep the pending cache for the next open. Reads can still proceed.
        }
    }

    fun observeAppearance(): Flow<Appearance> = snapshots
        .onStart { recover(tracker.appearance, cache::readAppearance, ::persistAppearanceSelection) }
        .map { prefs ->
            val value = parseCachedAppearance(prefs[themePrefKey]) ?: Appearance.SYSTEM
            val id = prefs[themeWriteIdPrefKey]
            tracker.appearance.accept(value, id) {
                if (cache.readAppearance() != CachedThemeEntry(value, id)) {
                    cache.writeAppearance(value, id, pending = false)
                }
            }
            appearance.value
        }

    fun observeAccent(): Flow<AccentColor> = snapshots
        .onStart { recover(tracker.accent, cache::readAccent, ::persistAccentSelection) }
        .map { prefs ->
            val value = parseCachedAccent(prefs[accentPrefKey]) ?: AccentColor.DEFAULT
            val id = prefs[accentWriteIdPrefKey]
            tracker.accent.accept(value, id) {
                if (cache.readAccent() != CachedThemeEntry(value, id)) {
                    cache.writeAccent(value, id, pending = false)
                }
            }
            accent.value
        }

    fun beginAppearanceSelection(value: Appearance) = tracker.appearance.begin(value) {
        cache.writeAppearance(value, it.writeId, pending = true)
    }

    fun beginAccentSelection(value: AccentColor) = tracker.accent.begin(value) {
        cache.writeAccent(value, it.writeId, pending = true)
    }

    suspend fun persistAppearanceSelection(value: Appearance, token: WriteToken) =
        persist(tracker.appearance, token, { cache.writeAppearance(value, token.writeId, false) }) {
            it[themePrefKey] = value.name
            it[themeWriteIdPrefKey] = token.writeId
            it.remove(legacyThemeSeqPrefKey)
        }

    suspend fun persistAccentSelection(value: AccentColor, token: WriteToken) =
        persist(tracker.accent, token, { cache.writeAccent(value, token.writeId, false) }) {
            it[accentPrefKey] = value.storageKey
            it[accentWriteIdPrefKey] = token.writeId
            it.remove(legacyAccentSeqPrefKey)
        }

    private suspend fun persist(
        field: FieldWriteTracker<*>,
        token: WriteToken,
        markCommitted: () -> Unit,
        update: (MutablePreferences) -> Unit,
    ): PersistOutcome {
        var committed = false
        try {
            var attempt = 0L
            while (field.isLatest(token)) {
                try {
                    var applied = false
                    dataStore.edit { prefs ->
                        if (field.isLatest(token)) {
                            update(prefs)
                            applied = true
                        }
                    }
                    committed = applied
                    break
                } catch (error: IOException) {
                    if (attempt >= 3) throw error
                    delay(retryDelayMillis(attempt++))
                }
            }
        } finally {
            field.finish(token, committed, markCommitted)
        }
        if (!committed) return PersistOutcome.SUPERSEDED
        cache.flush()
        return PersistOutcome.WRITTEN
    }
}
