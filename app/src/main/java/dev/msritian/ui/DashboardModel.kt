package dev.msritian.ui

import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs

import android.app.Application
import android.content.Context
import android.net.Uri
import dev.msritian.R
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import dev.msritian.backup.BackupException
import dev.msritian.backup.BackupExportSummary
import dev.msritian.backup.BackupRestoreSummary
import dev.msritian.backup.LocalBackupStorage
import dev.msritian.data.*
import dev.msritian.export.AndroidPdfExporter
import dev.msritian.export.PdfExportSummary
import dev.msritian.export.PdfReportOptions
import dev.msritian.portal.PortalAccount
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.reminders.PlannerReminderManager
import dev.msritian.reminders.PlannerReminderPrefs
import dev.msritian.reminders.SystemNotificationStatus
import dev.msritian.reminders.checkSystemNotificationStatus
import dev.msritian.reminders.ensureReminderNotificationChannel
import dev.msritian.widget.HomeWidgetManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID

internal val Context.prodDashboardPreferences: DataStore<Preferences> by preferencesDataStore("dashboard")
private val activeProfile = stringPreferencesKey("active_profile")
private val tourAccount = stringPreferencesKey("pending_tour_account")
private val tourProfile = stringPreferencesKey("pending_tour_profile")
private val onboardingDismissedKey = booleanPreferencesKey("onboarding_dismissed")

enum class Appearance(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

internal fun parseAppearance(raw: String?): Appearance =
    Appearance.entries.firstOrNull { it.name == raw } ?: Appearance.SYSTEM

internal fun parseCachedAppearance(raw: String?): Appearance? =
    raw?.let { value -> Appearance.entries.firstOrNull { it.name == value } }

internal fun resolveDarkTheme(appearance: Appearance, systemDark: Boolean): Boolean = when (appearance) {
    Appearance.SYSTEM -> systemDark
    Appearance.LIGHT -> false
    Appearance.DARK -> true
}

// Intentionally not a data class; credentials must never appear in toString().
class AccountSummary internal constructor(
    val id: String,
    internal val account: PortalAccount,
) {
    internal val usn: String get() = account.usn
    internal val dob: LocalDate get() = account.dob

    fun maskedUsn(): String {
        val raw = account.usn
        return when {
            raw.length <= 4 -> "•".repeat(raw.length)
            raw.length <= 7 -> raw.take(2) + "•".repeat(raw.length - 4) + raw.takeLast(2)
            else -> raw.take(3) + "•".repeat(raw.length - 6) + raw.takeLast(3)
        }
    }

    override fun equals(other: Any?): Boolean =
        other is AccountSummary && id == other.id && account.usn == other.account.usn && account.dob == other.account.dob &&
            account.verification?.method == other.account.verification?.method &&
            account.verification?.digits == other.account.verification?.digits

    override fun hashCode(): Int = 31 * (31 * id.hashCode() + account.usn.hashCode()) + account.dob.hashCode()

    override fun toString(): String = "AccountSummary(id=$id)"
}

private data class AccountLoadState(
    val summary: AccountSummary? = null,
    val loaded: Boolean = false,
    val loadError: Boolean = false,
)

private data class NotificationUiPrefs(
    val status: SystemNotificationStatus,
    val deniedHint: Boolean,
)

private data class ThemeSelectionState(
    val appearance: Appearance,
    val accent: AccentColor,
)

private data class CombinedPrefState(
    val prefValues: Preferences,
    val accountState: AccountLoadState,
    val notificationStatus: SystemNotificationStatus,
    val deniedHint: Boolean,
    val appearance: Appearance,
    val accent: AccentColor,
)

data class PlannerReminderUiState(
    val optedIn: Boolean = false,
    val permissionGranted: Boolean = false,
    val systemNotificationsEnabled: Boolean = true,
    val channelEnabled: Boolean = true,
    val permissionRequested: Boolean = false,
    val deniedHint: Boolean = false,
    val scheduledCount: Int = 0,
    val nextTriggerAtMillis: Long? = null,
) {
    val canPostNotifications: Boolean
        get() = permissionGranted && systemNotificationsEnabled && channelEnabled
    val isActive: Boolean
        get() = optedIn && canPostNotifications
    val needsSystemSettings: Boolean
        get() = optedIn && !canPostNotifications
}

data class DashboardState(
    val profiles: List<Profile> = emptyList(),
    val profile: Profile? = null,
    val courses: List<CourseSnapshot> = emptyList(),
    val timetable: List<TimetableEntry> = emptyList(),
    val plans: List<PlanItem> = emptyList(),
    val portalSyncStatus: PortalSyncStatus? = null,
    val appearance: Appearance = Appearance.SYSTEM,
    val accent: AccentColor = AccentColor.DEFAULT,
    val lastSyncAt: Long? = null,
    val loaded: Boolean = false,
    val loadError: Boolean = false,
    val account: AccountSummary? = null,
    val accountLoaded: Boolean = false,
    val accountLoadError: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val pendingTourProfile: String? = null,
    val plannerReminders: PlannerReminderUiState = PlannerReminderUiState(),
)

private data class AccountSemesterData(
    val visible: List<Profile>,
    val active: Profile?,
    val courses: List<CourseSnapshot>,
    val timetable: List<TimetableEntry>,
    val plans: List<PlanItem> = emptyList(),
    val portalSyncStatus: PortalSyncStatus? = null,
)

private val USN_REGEX = Regex("[A-Z0-9]{5,20}")
private val SCOPED_PORTAL_ID_REGEX = Regex("^portal-([a-f0-9]{32})-([1-9]|1[0-2])$")
private val LEGACY_PORTAL_ID_REGEX = Regex("^portal-([1-9]|1[0-2])$")
private val DOB_DISPLAY_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
private val DOB_INPUT_FORMATTERS = listOf(
    DOB_DISPLAY_FORMATTER,
    DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
    DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
    DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
    DateTimeFormatter.ofPattern("d-M-uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
)

internal fun normalizeUsn(raw: String): String = raw.trim().uppercase(Locale.ROOT)

internal fun isValidUsn(normalizedUsn: String): Boolean = USN_REGEX.matches(normalizedUsn)

internal fun parseDobInput(raw: String, today: LocalDate = LocalDate.now()): LocalDate? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parsed = DOB_INPUT_FORMATTERS.firstNotNullOfOrNull { formatter ->
        runCatching { LocalDate.parse(trimmed, formatter) }.getOrNull()
    } ?: return null
    return parsed.takeIf { it.year >= 1900 && it.isBefore(today) }
}

internal fun formatDobInput(dob: LocalDate): String = DOB_DISPLAY_FORMATTER.format(dob)

internal fun portalAccountId(profileId: String): String? =
    SCOPED_PORTAL_ID_REGEX.matchEntire(profileId)?.groupValues?.get(1)

internal fun Profile.isLegacyPortal(): Boolean = LEGACY_PORTAL_ID_REGEX.matches(id)

internal fun Profile.belongsToAccount(accountId: String?): Boolean {
    if (!isPortal || accountId == null) return false
    return portalAccountId(id) == accountId
}

internal fun Profile.isForeignPortalFor(accountId: String?): Boolean {
    if (!isPortal || accountId == null) return false
    return portalAccountId(id) != accountId
}

internal fun Profile.realPortalName(): String? {
    val trimmed = name.trim()
    if (!isPortal) return trimmed.takeIf { it.isNotEmpty() }
    if (trimmed.isEmpty() || trimmed.equals("MSRIT", ignoreCase = true)) return null
    return trimmed
}

internal fun visibleProfilesForAccount(profiles: List<Profile>, accountId: String?): List<Profile> {
    if (accountId == null) return emptyList()
    return profiles.filter { !it.demo && it.belongsToAccount(accountId) }
}

internal fun activeProfileForAccount(visibleProfiles: List<Profile>, selectedId: String?): Profile? =
    visibleProfiles.firstOrNull { it.id == selectedId } ?: visibleProfiles.maxByOrNull { it.semester }

internal fun syncWaitSeconds(lastSuccess: Long?, now: Long, freshLogin: Boolean = false): Int {
    if (freshLogin) return 0
    if (lastSuccess == null || lastSuccess <= 0L) return 0
    val elapsed = now - lastSuccess
    // A clock correction must not lock out an account indefinitely.
    if (elapsed !in 0L until 900_000L) return 0
    return ((900_000L - elapsed + 999) / 1000).toInt()
}

internal fun effectiveLastSyncAt(
    accountId: String?,
    recordedSyncAt: Long?,
    courses: List<CourseSnapshot>,
): Long? {
    if (accountId == null) return null
    val recorded = recordedSyncAt?.takeIf { it > 0L }
    val lastSaved = courses.maxOfOrNull { it.course.savedAt }?.takeIf { it > 0L }
    return when {
        recorded != null && lastSaved != null -> maxOf(recorded, lastSaved)
        else -> recorded ?: lastSaved
    }
}

internal fun resolveProfileDisplayName(usn: String, syncedName: String?): String =
    syncedName?.takeIf { it.isNotBlank() } ?: usn

internal fun activeAccountDisplayName(
    account: AccountSummary?,
    active: Profile?,
    profiles: List<Profile>,
): String? {
    return syncedStudentName(account?.id, active, profiles)
}

internal fun syncedStudentName(accountId: String?, active: Profile?, profiles: List<Profile>): String? {
    if (accountId == null) return null
    val preferred = active?.takeIf { !it.demo && it.belongsToAccount(accountId) }?.realPortalName()
    if (preferred != null) return preferred
    return profiles
        .filter { !it.demo && it.belongsToAccount(accountId) }
        .sortedByDescending { it.semester }
        .firstNotNullOfOrNull { it.realPortalName() }
}

internal fun isKeystoreOrCryptoFailure(error: Throwable): Boolean {
    val seen = HashSet<Throwable>()
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth++ < 16 && seen.add(current)) {
        if (current is ProviderException ||
            current is GeneralSecurityException ||
            current.javaClass.name == "android.security.KeyStoreException"
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

internal fun resolveAccountSaveErrorMessage(
    error: Throwable,
    isDeviceLocked: Boolean?,
    isDeviceSecure: Boolean?,
    noScreenLockMessage: String,
    lockedMessage: String,
    genericMessage: String,
): String = when {
    isDeviceLocked == true -> lockedMessage
    isDeviceLocked == false && isDeviceSecure == false && isKeystoreOrCryptoFailure(error) -> noScreenLockMessage
    isDeviceLocked == null && isKeystoreOrCryptoFailure(error) -> lockedMessage
    else -> genericMessage
}

class DashboardModel(application: Application) : AndroidViewModel(application) {
    internal val refresh = androidx.compose.runtime.mutableStateOf<dev.msritian.portal.RefreshHandle?>(null)
    private val repository = sharedRepository(application)

    companion object {
        private var database: AcademicDatabase? = null
        private var instance: AcademicRepository? = null
        private var instanceDbName: String? = null

        @Synchronized
        internal fun sharedRepository(app: Application): AcademicRepository {
            val dbName = PortalSyncEnvironment.databaseName()
            val clock = PortalSyncEnvironment.clock()
            val existing = instance
            if (existing != null && instanceDbName == dbName) return existing
            database?.close()
            val db = Room.databaseBuilder(app, AcademicDatabase::class.java, dbName)
                .addMigrations(*AcademicDatabase.ALL_MIGRATIONS)
                .build()
            database = db
            instanceDbName = dbName
            return AcademicRepository(db, clock).also { instance = it }
        }

        @Synchronized
        internal fun sharedDatabase(app: Application): AcademicDatabase {
            sharedRepository(app)
            return requireNotNull(database)
        }

        @Synchronized
        internal fun closeSharedDatabase() {
            instance = null
            instanceDbName = null
            database?.close()
            database = null
        }

        internal suspend fun selectActiveProfile(context: Context, id: String) {
            PlannerReminderManager.mutate {
                PortalSyncEnvironment.preferences(context).edit { it[activeProfile] = id }
            }
        }

        internal suspend fun recordPortalSync(
            context: Context,
            accountId: String?,
            profileId: String,
            syncedAt: Long,
        ) {
            PlannerReminderManager.mutate {
                PortalSyncEnvironment.preferences(context).edit { prefs ->
                    prefs[activeProfile] = profileId
                    if (accountId != null) {
                        if (prefs[tourAccount] == accountId) {
                            prefs.remove(tourAccount)
                            prefs[tourProfile] = profileId
                        }
                        prefs[onboardingDismissedKey] = true
                        prefs[PlannerReminderPrefs.activeAccountId] = accountId
                    }
                    if (accountId != null && syncedAt > 0L) {
                        val key = lastPortalSyncKey(accountId)
                        val previous = prefs[key] ?: 0L
                        prefs[key] = maxOf(previous, syncedAt)
                    }
                }
            }
            PlannerReminderManager.reconcile(context)
            HomeWidgetManager.refresh(context)
        }
    }

    private fun accountStore(): PortalAccountStore = PortalAccountStore(getApplication())

    private val store = PortalSyncEnvironment.preferences(application)
    private val prefs = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    internal suspend fun claimForegroundSync(accountId: String, window: Long, lastSuccess: Long) =
        ForegroundSyncWindow.claim(store, accountId, window, PortalSyncEnvironment.clock(), lastSuccess)

    // A fresh login bypasses old successes, but still respects recent failures.
    internal suspend fun remainingSyncWait(accountId: String, freshLogin: Boolean): Int {
        val last = store.data.first()[lastPortalSyncKey(accountId)]
        val now = PortalSyncEnvironment.clock().millis()
        return maxOf(syncWaitSeconds(last, now, freshLogin),
            dev.msritian.portal.FailedSync.waitSeconds(getApplication(), accountId, now))
    }

    private val accountMutex = Mutex()
    private val accountRetryDelays = longArrayOf(200, 500, 1000, 2000)
    private var accountReadGeneration = 0L
    private val _accountState = MutableStateFlow(AccountLoadState())
    private val _systemNotificationStatus = MutableStateFlow(checkSystemNotificationStatus(application))
    private val _reminderDeniedHint = MutableStateFlow(false)
    private val themePreferences = ThemePreferenceController(
        dataStore = store,
        cache = PortalSyncEnvironment.themeCache(application),
        tracker = PortalSyncEnvironment.themeWriteTracker(),
    )
    val appearance: StateFlow<Appearance> = themePreferences.appearance
    val accent: StateFlow<AccentColor> = themePreferences.accent
    @Volatile private var enableRemindersOnSettingsReturn = false

    init {
        dev.msritian.history.AcademicChangeManager.attachContext(application)
        reloadAccount()
        viewModelScope.launch {
            themePreferences.observeAppearance().collect { }
        }
        viewModelScope.launch {
            themePreferences.observeAccent().collect { }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state = combine(
        repository.profiles,
        prefs.map { it[activeProfile] }.distinctUntilChanged(),
        _accountState.map { it.summary?.id }.distinctUntilChanged(),
    ) { allProfiles, selectedId, accountId ->
        val visible = visibleProfilesForAccount(allProfiles, accountId)
        val active = activeProfileForAccount(visible, selectedId)
        visible to active
    }.distinctUntilChanged().flatMapLatest { (visible, active) ->
        if (active == null) {
            flowOf(AccountSemesterData(visible, null, emptyList(), emptyList()))
        } else {
            combine(
                repository.courses(active.id),
                repository.timetable(active.id),
                repository.plans(active.id),
                repository.portalSyncStatus(active.id),
            ) { courses, timetable, plans, portalSyncStatus ->
                AccountSemesterData(visible, active, courses, timetable, plans, portalSyncStatus)
            }
        }
    }.combine(
        combine(
            prefs,
            _accountState,
            combine(_systemNotificationStatus, _reminderDeniedHint, ::NotificationUiPrefs),
            combine(appearance, accent, ::ThemeSelectionState),
        ) { prefValues, accountState, notifications, themeSelection ->
            CombinedPrefState(
                prefValues = prefValues,
                accountState = accountState,
                notificationStatus = notifications.status,
                deniedHint = notifications.deniedHint,
                appearance = themeSelection.appearance,
                accent = themeSelection.accent,
            )
        },
    ) { data, (prefValues, accountState, notificationStatus, deniedHint, currentAppearance, currentAccent) ->
        val account = accountState.summary
        val accountId = account?.id
        val scopedProfiles = if (accountId == null) {
            emptyList()
        } else {
            data.visible.filter { !it.demo && it.belongsToAccount(accountId) }
        }
        val active = data.active
        val scopedActive = if (accountId != null && active != null && !active.demo && active.belongsToAccount(accountId)) {
            active
        } else {
            null
        }
        val scopedCourses = if (scopedActive != null) data.courses else emptyList()
        val scopedTimetable = if (scopedActive != null) data.timetable else emptyList()
        val appearance = currentAppearance
        val recordedSync = accountId?.let { prefValues[lastPortalSyncKey(it)] }
        val remindersOptedIn = accountId != null && prefValues[PlannerReminderPrefs.enabledForAccount(accountId)] == true
        val remindersActive = remindersOptedIn && notificationStatus.canPost
        val reminderState = if (accountId != null) {
            PlannerReminderUiState(
                optedIn = remindersOptedIn,
                permissionGranted = notificationStatus.permissionGranted,
                systemNotificationsEnabled = notificationStatus.appNotificationsEnabled,
                channelEnabled = notificationStatus.channelEnabled,
                permissionRequested = prefValues[PlannerReminderPrefs.permissionRequested] == true,
                deniedHint = deniedHint && !notificationStatus.canPost,
                scheduledCount = if (remindersActive) prefValues[PlannerReminderPrefs.scheduledCount] ?: 0 else 0,
                nextTriggerAtMillis = if (remindersActive) prefValues[PlannerReminderPrefs.nextTriggerAt] else null,
            )
        } else {
            PlannerReminderUiState()
        }
        DashboardState(
            profiles = scopedProfiles,
            profile = scopedActive,
            courses = scopedCourses,
            timetable = scopedTimetable,
            plans = if (scopedActive != null) data.plans else emptyList(),
            portalSyncStatus = if (scopedActive != null) data.portalSyncStatus else null,
            appearance = appearance,
            accent = currentAccent,
            lastSyncAt = effectiveLastSyncAt(accountId, recordedSync, scopedCourses),
            loaded = true,
            account = account,
            accountLoaded = accountState.loaded,
            accountLoadError = accountState.loadError,
            pendingTourProfile = prefValues[tourProfile],
            onboardingDismissed = prefValues[onboardingDismissedKey] == true,
            plannerReminders = reminderState,
        )
    }.catch {
        emit(DashboardState(appearance = appearance.value, accent = accent.value, loadError = true, accountLoaded = true))
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DashboardState(appearance = appearance.value, accent = accent.value),
    )

    val semesterHistory: StateFlow<List<SemesterHistorySummary>> = observeAccountSemesterHistory(
        database = sharedDatabase(getApplication()),
        accountIdFlow = _accountState.map { if (it.loadError) null else it.summary?.id }.distinctUntilChanged(),
        activeProfileIdFlow = prefs.map { it[activeProfile] }.distinctUntilChanged(),
        todayProvider = { LocalDate.now(PortalSyncEnvironment.clock()) },
    ).catch {
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _planSaving = MutableStateFlow(false)
    val planSaving = _planSaving.asStateFlow()
    private val _timetableSaving = MutableStateFlow(false)
    val timetableSaving = _timetableSaving.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _timetableError = MutableStateFlow<String?>(null)
    val timetableError = _timetableError.asStateFlow()

    fun clearError() { _error.value = null }
    fun clearTimetableError() { _timetableError.value = null }

    internal fun cancelPendingLogin() { accountStore().cancelPending() }

    private suspend fun verifiedSummary(): AccountSummary? {
        val summary = _accountState.value.takeUnless { it.loadError }?.summary ?: return null
        return summary.takeIf { withContext(Dispatchers.IO) { accountStore().current()?.id } == it.id }
    }

    private suspend fun readSavedAccount() = withContext(Dispatchers.IO) {
        if (getApplication<Application>().getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked == true) {
            return@withContext AccountLoadState(loaded = true, loadError = true)
        }
        try {
            AccountLoadState(
                summary = accountStore().current()?.let { AccountSummary(it.id, it) },
                loaded = true,
                loadError = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AccountLoadState(summary = null, loaded = true, loadError = true)
        }
    }

    internal fun reloadAccount() {
        viewModelScope.launch {
            val generation = ++accountReadGeneration
            var attempt = 0
            val result: AccountLoadState
            while (true) {
                val read = accountMutex.withLock {
                    if (generation != accountReadGeneration) return@launch
                    val value = readSavedAccount()
                    if (generation != accountReadGeneration) return@launch
                    // Hide the previous account during recovery without entering fresh setup.
                    _accountState.value = if (value.loadError && attempt < accountRetryDelays.size) {
                        AccountLoadState()
                    } else value
                    _accountState.value
                }
                if (read.loaded) {
                    result = read
                    break
                }
                // Let sign-out, account changes and a new resume supersede this retry.
                delay(accountRetryDelays[attempt++])
            }
            val app = getApplication<Application>()
            val changed = accountMutex.withLock {
                if (generation != accountReadGeneration || result.loadError) return@withLock false
                try {
                    PlannerReminderManager.bindAccount(app, result.summary?.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            }
            if (!result.loadError) PlannerReminderManager.reconcile(app)
            if (changed) HomeWidgetManager.onSignedOut(app) else HomeWidgetManager.refresh(app)
        }
    }

    internal fun configureAccount(
        rawUsn: String,
        dob: LocalDate,
        verification: dev.msritian.portal.SecondaryVerification? = null,
        fresh: Boolean,
        onSuccess: (AccountSummary, Boolean) -> Unit,
    ) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        clearError()
        viewModelScope.launch {
            try {
                val cleanUsn = normalizeUsn(rawUsn)
                require(isValidUsn(cleanUsn)) { "Enter 5 to 20 letters and numbers for your USN." }
                val today = LocalDate.now()
                require(dob.year >= 1900 && dob.isBefore(today)) {
                    "Enter a valid past date of birth from 1900."
                }
                val previousAccountId = _accountState.value.summary?.id
                val (saved, needsLogin) = accountMutex.withLock {
                    val configured = withContext(Dispatchers.IO) {
                        PlannerReminderManager.mutate { accountStore().stage(cleanUsn, dob, verification) }.also {
                            if (previousAccountId != it.id) resetHomePreferences()
                        }
                    }
                    val summary = AccountSummary(configured.id, configured)
                    accountReadGeneration++
                    _accountState.value = AccountLoadState(
                        summary = summary.takeUnless { configured.pendingLogin },
                        loaded = true,
                    )
                    summary to configured.pendingLogin
                }
                if (needsLogin) {
                    val app = getApplication<Application>()
                    PlannerReminderManager.onSignedOut(app)
                    HomeWidgetManager.onSignedOut(app)
                    dev.msritian.history.AcademicChangeManager.reconcileActiveAccount(app, null)
                    store.edit {
                        it.remove(onboardingDismissedKey)
                        it.remove(tourProfile)
                        if (fresh) it[tourAccount] = saved.id
                        else if (it[tourAccount] != saved.id) it.remove(tourAccount)
                    }
                    _reminderDeniedHint.value = false
                    enableRemindersOnSettingsReturn = false
                }
                onSuccess(saved, needsLogin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _error.value = e.message ?: "Check your USN and date of birth and try again."
            } catch (e: Exception) {
                val app = getApplication<Application>()
                val keyguard = app.getSystemService(android.app.KeyguardManager::class.java)
                _error.value = resolveAccountSaveErrorMessage(
                    error = e,
                    isDeviceLocked = keyguard?.isDeviceLocked,
                    isDeviceSecure = keyguard?.isDeviceSecure,
                    noScreenLockMessage = app.getString(R.string.account_save_error_no_screen_lock),
                    lockedMessage = app.getString(R.string.account_save_error_locked),
                    genericMessage = app.getString(R.string.account_save_error_generic),
                )
            } finally {
                _busy.value = false
            }
        }
    }

    // Batch choices are stored per semester. Clear every semester on account changes only.
    private fun resetHomePreferences() {
        val prefs = getApplication<Application>().getSharedPreferences("home_display", Context.MODE_PRIVATE)
        val editor = prefs.edit().remove("attendance_target")
        prefs.all.keys.filter { it.startsWith("lab_batch_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    internal fun forgetAccount(done: () -> Unit = {}) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        clearError()
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                enableRemindersOnSettingsReturn = false
                _reminderDeniedHint.value = false
                accountMutex.withLock {
                    PlannerReminderManager.onSignedOut(app) { accountStore().forget() }
                    withContext(Dispatchers.IO) {
                        resetHomePreferences()
                        dev.msritian.history.AcademicChangeManager.reconcileActiveAccount(app, null)
                    }
                    accountReadGeneration++
                    _accountState.value = AccountLoadState(summary = null, loaded = true, loadError = false)
                }
                store.edit { prefs ->
                    prefs.remove(activeProfile)
                    prefs.remove(onboardingDismissedKey)
                    prefs.remove(tourAccount)
                    prefs.remove(tourProfile)
                    prefs.remove(PlannerReminderPrefs.activeAccountId)
                }
                HomeWidgetManager.onSignedOut(app)
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Could not remove saved details from this device. Try again."
            } finally {
                _busy.value = false
            }
        }
    }

    internal fun consumeTour(profileId: String) {
        viewModelScope.launch {
            store.edit { if (it[tourProfile] == profileId) it.remove(tourProfile) }
        }
    }

    internal fun dismissOnboarding(done: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                store.edit { it[onboardingDismissedKey] = true }
            }
            done()
        }
    }

    fun addProfile(name: String, semester: String, section: String, done: () -> Unit) = write(done) {
        val term = semester.trim().toIntOrNull() ?: throw IllegalArgumentException("Enter a semester from 1 to 12.")
        val profile = Profile(UUID.randomUUID().toString(), name.trim(), term, section.trim().ifEmpty { null })
        require(section.trim().length <= 20) { "Enter a section up to 20 characters." }
        repository.applyBatch(AcademicBatch(profile))
        select(profile.id)
    }

    fun savePortal(batch: AcademicBatch, readAt: Long, done: () -> Unit) = write(done) {
        repository.savePortal(batch, readAt)
        select(batch.profile.id)
    }

    fun removePortal(id: String) = write { repository.removePortal(id) }

    fun chooseProfile(id: String) = switchSemester(id)

    internal fun switchSemester(targetProfileId: String, done: () -> Unit = {}) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        clearError()
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val target = accountMutex.withLock {
                    val account = verifiedSummary()
                        ?: throw IllegalArgumentException("Sign in to switch semesters.")
                    val allProfiles = repository.profiles.first()
                    resolveSafeSemesterSwitchTarget(allProfiles, account.id, targetProfileId)
                        ?: throw IllegalArgumentException("Selected semester does not belong to the active account.")
                }
                select(target.id)
                PlannerReminderManager.reconcile(app)
                HomeWidgetManager.refresh(app)
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _error.value = e.message ?: "Could not switch semesters."
            } catch (_: Exception) {
                _error.value = "Could not switch semesters. Try again."
            } finally {
                _busy.value = false
            }
        }
    }

    internal fun exportEncryptedBackup(
        uri: Uri,
        passphrase: CharArray,
        onResult: (Result<BackupExportSummary>) -> Unit,
    ) {
        if (!_busy.compareAndSet(expect = false, update = true)) {
            passphrase.fill('\u0000')
            onResult(Result.failure(IllegalStateException("Another task is in progress. Please wait.")))
            return
        }
        viewModelScope.launch {
            var result: Result<BackupExportSummary>? = null
            try {
                val app = getApplication<Application>()
                val account = accountMutex.withLock {
                    verifiedSummary()
                } ?: throw BackupException("Sign in to your portal account before exporting a backup.")
                val selectedProfileId = prefs.first()[activeProfile]
                val (bytes, summary) = withContext(Dispatchers.IO) {
                    LocalBackupStorage.sealAccountBackup(
                        context = app,
                        database = sharedDatabase(app),
                        accountId = account.id,
                        accountUsn = account.usn,
                        activeProfileId = selectedProfileId,
                        passphrase = passphrase,
                        clock = PortalSyncEnvironment.clock(),
                    )
                }
                withContext(Dispatchers.IO) {
                    val out = runCatching { app.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: app.contentResolver.openOutputStream(uri)
                        ?: throw BackupException("Could not open the chosen destination file.")
                    out.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                }
                result = Result.success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogs.event(getApplication(), AppEvent.BACKUP_EXPORT_ERROR)
                result = Result.failure(e)
            } finally {
                passphrase.fill('\u0000')
                _busy.value = false
                result?.let { onResult(it) }
            }
        }
    }

    internal fun restoreEncryptedBackup(
        uri: Uri,
        passphrase: CharArray,
        onResult: (Result<BackupRestoreSummary>) -> Unit,
    ) {
        if (!_busy.compareAndSet(expect = false, update = true)) {
            passphrase.fill('\u0000')
            onResult(Result.failure(IllegalStateException("Another task is in progress. Please wait.")))
            return
        }
        viewModelScope.launch {
            var result: Result<BackupRestoreSummary>? = null
            try {
                val app = getApplication<Application>()
                val summary = accountMutex.withLock {
                    val account = verifiedSummary()
                        ?: throw BackupException("Sign in to your portal account before restoring a backup.")
                    val db = sharedDatabase(app)
                    val restored = withContext(Dispatchers.IO) {
                        val input = app.contentResolver.openInputStream(uri)
                            ?: throw BackupException("Could not open the selected backup file.")
                        input.use { stream ->
                            LocalBackupStorage.restoreAccountBackupNonDestructive(
                                context = app,
                                database = db,
                                accountId = account.id,
                                accountUsn = account.usn,
                                passphrase = passphrase,
                                clock = PortalSyncEnvironment.clock(),
                                input = stream,
                            )
                        }
                    }
                    val allProfiles = repository.profiles.first()
                    val visible = visibleProfilesForAccount(allProfiles, account.id)
                    val currentSelectedId = store.data
                        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
                        .first()[activeProfile]
                    val currentValid = currentSelectedId?.let { id ->
                        visible.any { it.id == id }
                    } == true
                    if (!currentValid) {
                        val fallbackId = restored.selectedProfileId?.takeIf { id ->
                            visible.any { it.id == id }
                        } ?: visible.maxByOrNull { it.semester }?.id
                        if (fallbackId != null) {
                            PlannerReminderManager.mutate {
                                store.edit { it[activeProfile] = fallbackId }
                            }
                        }
                    }
                    restored
                }
                PlannerReminderManager.reconcile(app)
                HomeWidgetManager.refresh(app)
                result = Result.success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogs.event(getApplication(), AppEvent.RESTORE_ERROR)
                result = Result.failure(e)
            } finally {
                passphrase.fill('\u0000')
                _busy.value = false
                result?.let { onResult(it) }
            }
        }
    }

    internal fun exportSemesterPdf(
        uri: Uri,
        profileId: String,
        includeUsn: Boolean,
        onResult: (Result<PdfExportSummary>) -> Unit,
    ) {
        if (!_busy.compareAndSet(expect = false, update = true)) {
            onResult(Result.failure(IllegalStateException("Another task is in progress. Please wait.")))
            return
        }
        viewModelScope.launch {
            var result: Result<PdfExportSummary>? = null
            try {
                val app = getApplication<Application>()
                val account = accountMutex.withLock {
                    verifiedSummary()
                } ?: throw IllegalStateException("Sign in to your portal account before exporting a PDF.")
                val (bytes, summary) = withContext(Dispatchers.IO) {
                    AndroidPdfExporter.buildAndRenderSemesterPdfBytes(
                        database = sharedDatabase(app),
                        accountId = account.id,
                        accountUsn = account.usn,
                        profileId = profileId,
                        options = PdfReportOptions(includeUsn = includeUsn),
                        clock = PortalSyncEnvironment.clock(),
                    )
                }
                withContext(Dispatchers.IO) {
                    val out = runCatching { app.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: app.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Could not open the chosen PDF destination.")
                    out.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                }
                result = Result.success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogs.event(getApplication(), AppEvent.PDF_EXPORT_ERROR)
                result = Result.failure(e)
            } finally {
                _busy.value = false
                result?.let { onResult(it) }
            }
        }
    }

    fun chooseAppearance(value: Appearance) {
        val token = themePreferences.beginAppearanceSelection(value)
        write(saving = null, clearPreviousError = false) {
            // Finish an accepted user selection even if Activity teardown clears the ViewModel.
            withContext(NonCancellable) {
                themePreferences.persistAppearanceSelection(value, token)
            }
        }
    }

    fun chooseAccent(value: AccentColor) {
        val token = themePreferences.beginAccentSelection(value)
        write(saving = null, clearPreviousError = false) {
            // Finish an accepted user selection even if Activity teardown clears the ViewModel.
            withContext(NonCancellable) {
                themePreferences.persistAccentSelection(value, token)
            }
        }
    }

    fun saveCourse(creating: Boolean, done: () -> Unit, build: () -> Course) = write(done) {
        val course = build()
        repository.saveCourse(course.profileId, course, creating)
    }

    fun saveAssessment(done: () -> Unit, build: () -> Assessment) = write(done) {
        val assessment = build()
        repository.saveAssessment(assessment.courseId, assessment)
    }

    internal fun changePlan(item: PlanItem, delete: Boolean, done: () -> Unit) = write(done, saving = _planSaving) {
        val profile = requireNotNull(state.value.profile)
        require(profile.id == item.profileId)
        PlannerReminderManager.mutate {
            if (delete) repository.deletePlan(profile.id, item.id) else repository.savePlan(profile.id, item)
        }
        PlannerReminderManager.reconcile(getApplication())
        HomeWidgetManager.refresh(getApplication())
    }

    internal fun deletePlans(profileId: String, ids: Set<String>, done: () -> Unit) =
        write(done, saving = _planSaving) {
            require(state.value.profile?.id == profileId)
            PlannerReminderManager.mutate {
                repository.deletePlans(profileId, ids)
            }
            PlannerReminderManager.reconcile(getApplication())
            HomeWidgetManager.refresh(getApplication())
        }

    internal fun togglePlanCompleted(item: PlanItem, done: () -> Unit = {}) = write(done, saving = null) {
        val profile = requireNotNull(state.value.profile)
        require(profile.id == item.profileId)
        // Finish an accepted toggle even if Activity teardown clears the ViewModel.
        withContext(NonCancellable) {
            PlannerReminderManager.mutate {
                repository.setPlanCompleted(profile.id, item.id, !item.completed)
            }
            PlannerReminderManager.reconcile(getApplication())
            HomeWidgetManager.refresh(getApplication())
        }
    }

    internal fun refreshReminderState() {
        val status = checkSystemNotificationStatus(getApplication())
        _systemNotificationStatus.value = status
        if (status.canPost) {
            _reminderDeniedHint.value = false
        }
        val autoEnable = enableRemindersOnSettingsReturn
        enableRemindersOnSettingsReturn = false
        viewModelScope.launch {
            val accountState = _accountState.value
            if (!accountState.loaded || accountState.loadError) return@launch
            val accountId = accountState.summary?.id ?: return@launch
            if (autoEnable && status.canPost) {
                ensureReminderNotificationChannel(getApplication())
                PlannerReminderManager.setEnabled(getApplication(), accountId, true)
            }
            PlannerReminderManager.reconcile(getApplication())
        }
    }

    internal fun markNotificationPermissionRequested() {
        viewModelScope.launch {
            runCatching {
                store.edit { it[PlannerReminderPrefs.permissionRequested] = true }
            }
        }
    }

    internal fun onNotificationPermissionResult(granted: Boolean) {
        val status = checkSystemNotificationStatus(getApplication())
        _systemNotificationStatus.value = status
        if (granted) {
            _reminderDeniedHint.value = false
            setPlannerRemindersEnabled(true)
        } else {
            _reminderDeniedHint.value = true
            setPlannerRemindersEnabled(false)
        }
    }

    internal fun markReminderPermissionBlockedHint() {
        _systemNotificationStatus.value = checkSystemNotificationStatus(getApplication())
        _reminderDeniedHint.value = true
    }

    internal fun dismissReminderDeniedHint() {
        _reminderDeniedHint.value = false
    }

    internal fun prepareOpenNotificationSettings() {
        if (_accountState.value.summary != null) {
            enableRemindersOnSettingsReturn = true
        }
    }

    internal fun setPlannerRemindersEnabled(enabled: Boolean, done: () -> Unit = {}) = write(done, saving = null) {
        val accountId = _accountState.value.summary?.id ?: return@write
        if (!enabled) {
            enableRemindersOnSettingsReturn = false
        }
        val status = checkSystemNotificationStatus(getApplication())
        _systemNotificationStatus.value = status
        if (enabled && status.canPost) {
            _reminderDeniedHint.value = false
            ensureReminderNotificationChannel(getApplication())
        }
        accountMutex.withLock {
            if (_accountState.value.summary?.id != accountId) return@write
            PlannerReminderManager.setEnabled(getApplication(), accountId, enabled)
        }
        PlannerReminderManager.reconcile(getApplication())
    }

    internal fun saveTimetableEntry(
        profileId: String,
        entry: TimetableEntry,
        done: () -> Unit,
    ) {
        if (!_timetableSaving.compareAndSet(expect = false, update = true)) return
        _timetableError.value = null
        viewModelScope.launch {
            try {
                repository.saveTimetableEntry(profileId, entry)
                HomeWidgetManager.refresh(getApplication())
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _timetableError.value = e.message ?: "Check the class details and try again."
            } catch (_: Exception) {
                _timetableError.value = "Could not save the class to this device. Try again."
            } finally {
                _timetableSaving.value = false
            }
        }
    }

    internal fun deleteTimetableEntry(
        profileId: String,
        entryId: String,
        done: () -> Unit,
    ) {
        if (!_timetableSaving.compareAndSet(expect = false, update = true)) return
        _timetableError.value = null
        viewModelScope.launch {
            try {
                repository.deleteTimetableEntry(profileId, entryId)
                HomeWidgetManager.refresh(getApplication())
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _timetableError.value = e.message ?: "Could not remove this class."
            } catch (_: Exception) {
                _timetableError.value = "Could not delete the class from this device. Try again."
            } finally {
                _timetableSaving.value = false
            }
        }
    }

    private suspend fun select(id: String) { selectActiveProfile(getApplication(), id) }

    private fun write(
        done: () -> Unit = {},
        saving: MutableStateFlow<Boolean>? = _busy,
        clearPreviousError: Boolean = true,
        action: suspend () -> Unit,
    ) {
        if (saving != null && !saving.compareAndSet(expect = false, update = true)) return
        if (clearPreviousError) clearError()
        viewModelScope.launch {
            try {
                action()
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _error.value = e.message ?: "Check the values and try again."
            } catch (_: Exception) {
                _error.value = "Could not save to this device. Try again."
            } finally {
                saving?.value = false
            }
        }
    }
}
