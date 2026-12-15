package dev.msritian.geckocourse

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.Publication
import dev.msritian.geckocourse.PrivateCoursePolicy.CheckResult
import dev.msritian.geckocourse.PrivateCoursePolicy.DbScope
import dev.msritian.geckocourse.PrivateCoursePolicy.FailureReason
import dev.msritian.geckocourse.PrivateCoursePolicy.RosterEntry
import dev.msritian.geckocourse.PrivateCoursePolicy.SessionMode
import dev.msritian.geckocourse.PrivateCoursePolicy.SyntheticFixture
import dev.msritian.portal.ImportFailure
import dev.msritian.portal.PortalPreview
import dev.msritian.portal.parsePreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Isolated Phase 2 Activity supporting:
 * 1) Offline Room readback without network activity,
 * 2) Isolated synthetic loopback one-course and full-semester end-to-end validation, and
 * 3) User-initiated live one-course or full-semester retrieval on fixed official HTTPS portal after manual login.
 */
class GeckoCourseActivity : Activity() {
    private enum class ReadMode {
        SINGLE,
        SEMESTER,
    }

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val totalTimeoutRunnable = Runnable { onReadTimedOut() }
    private val stepStallTimeoutRunnable = Runnable { onReadTimedOut() }

    private lateinit var modeLabel: TextView
    private lateinit var statusView: TextView

    private lateinit var savedPanel: View
    private lateinit var scopeLiveButton: Button
    private lateinit var scopeFixtureButton: Button
    private lateinit var deleteSavedButton: Button
    private lateinit var savedContentView: TextView

    private lateinit var browserPanel: View
    private lateinit var courseSpinner: Spinner
    private lateinit var readCourseButton: Button
    private lateinit var readSemesterButton: Button
    private lateinit var readProgressRow: View
    private lateinit var readProgressBar: ProgressBar
    private lateinit var readProgressText: TextView
    private lateinit var cancelReadButton: Button
    private lateinit var geckoView: GeckoView

    private lateinit var reviewPanel: View
    private lateinit var reviewSummaryView: TextView
    private lateinit var semesterSpinner: Spinner
    private lateinit var futureDatesBox: View
    private lateinit var futureDatesText: TextView
    private lateinit var futureDatesConfirm: CheckBox
    private lateinit var reviewErrorView: TextView
    private lateinit var saveCourseButton: Button

    private var runtime: GeckoRuntime? = null
    private var session: GeckoSession? = null
    private var promptHandler: GeckoPromptHandler? = null
    private var registeredExtension: WebExtension? = null
    private var activePort: WebExtension.Port? = null
    private var fixtureServer: SyntheticFixtureServer? = null
    private var lastServerPaths: List<String> = emptyList()

    private var sessionMode = SessionMode.SAVED
    private var viewingDbScope = DbScope.LIVE
    private var activeBrowserDbScope = DbScope.LIVE
    private var currentFixture = SyntheticFixture.STANDARD

    private var expectedSyntheticUrl: String? = null
    private var syntheticLoadPermitted = false
    private var syntheticLocationReached = false
    private var lastLocationUrl: String? = null
    private var canGoBackInSession = false

    private var currentRoster: List<RosterEntry> = emptyList()
    private var currentRosterIncomplete = false
    private var readingInProgress = false
    private var pendingReadMode: ReadMode? = null
    private var pendingReadId = 0L
    private var nextReadId = 1L
    private var pendingReadRoster: List<RosterEntry> = emptyList()
    private var lastProgressCurrent = 0
    private var browserFailedClosed = false

    private var pendingPreview: PortalPreview? = null
    private var pendingReviewIsSemester = false
    private var savingInProgress = false
    private var currentSavedProfiles: List<SavedProfileRecords> = emptyList()

    private val backCallback = OnBackInvokedCallback {
        when {
            reviewPanel.visibility == View.VISIBLE -> discardReview()
            browserPanel.visibility == View.VISIBLE && readingInProgress -> cancelActiveRead()
            browserPanel.visibility == View.VISIBLE && canGoBackInSession -> session?.goBack()
            browserPanel.visibility == View.VISIBLE -> showSavedPanel(activeBrowserDbScope)
            else -> finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        buildViews()

        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback,
        )

        val startMode = intent.getStringExtra(EXTRA_START_MODE)
        val initialScope = when (intent.getStringExtra(EXTRA_DB_SCOPE)) {
            "fixture" -> DbScope.FIXTURE
            else -> DbScope.LIVE
        }
        val fixture = SyntheticFixture.fromKey(intent.getStringExtra(EXTRA_FIXTURE))

        when (startMode) {
            "synthetic" -> startBrowserSession(SessionMode.SYNTHETIC, fixture)
            else -> showSavedPanel(initialScope)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runtime?.configurationChanged(newConfig)
    }

    private fun buildViews() {
        modeLabel = TextView(this).apply {
            id = R.id.mode_label
            textSize = 12f
            setTextColor(Color.parseColor("#37474F"))
        }

        statusView = TextView(this).apply {
            id = R.id.bridge_status
            textSize = 14f
            setTextColor(Color.DKGRAY)
        }

        val statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(modeLabel)
            addView(statusView)
        }

        val closeButton = Button(this).apply {
            id = R.id.action_close
            setText(R.string.action_close)
            isAllCaps = false
            minWidth = 0
            setOnClickListener { finish() }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
            setPadding(24, 12, 16, 12)
            addView(statusBox)
            addView(closeButton)
        }

        savedPanel = buildSavedPanel()
        browserPanel = buildBrowserPanel()
        reviewPanel = buildReviewPanel()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            addView(header)
            addView(
                savedPanel,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            addView(
                browserPanel,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            addView(
                reviewPanel,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.ime(),
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(root)
    }

    private fun buildSavedPanel(): View {
        scopeLiveButton = Button(this).apply {
            id = R.id.action_scope_live
            setText(R.string.action_scope_live)
            isAllCaps = false
            minWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showSavedPanel(DbScope.LIVE) }
        }
        scopeFixtureButton = Button(this).apply {
            id = R.id.action_scope_fixture
            setText(R.string.action_scope_fixture)
            isAllCaps = false
            minWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showSavedPanel(DbScope.FIXTURE) }
        }
        val scopeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(scopeLiveButton)
            addView(scopeFixtureButton)
        }

        val openLiveButton = Button(this).apply {
            id = R.id.action_open_live
            setText(R.string.action_open_live)
            isAllCaps = false
            minWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { startBrowserSession(SessionMode.LIVE, SyntheticFixture.STANDARD) }
        }
        val openSyntheticButton = Button(this).apply {
            id = R.id.action_open_synthetic
            setText(R.string.action_open_synthetic)
            isAllCaps = false
            minWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                startBrowserSession(SessionMode.SYNTHETIC, SyntheticFixture.SEMESTER_STANDARD)
            }
        }
        deleteSavedButton = Button(this).apply {
            id = R.id.action_delete_saved
            setText(R.string.action_delete_saved)
            isAllCaps = false
            setOnClickListener {
                android.app.AlertDialog.Builder(this@GeckoCourseActivity)
                    .setMessage(R.string.confirm_delete)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.action_delete_saved) { _, _ -> deleteSavedProfiles() }
                    .show()
            }
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(openLiveButton)
            addView(openSyntheticButton)
        }

        savedContentView = TextView(this).apply {
            id = R.id.saved_content
            textSize = 14f
            setTextColor(Color.parseColor("#1C2833"))
            setPadding(0, 16, 0, 16)
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 20)
            addView(scopeRow)
            addView(actionRow)
            addView(deleteSavedButton)
            addView(savedContentView)
        }

        return ScrollView(this).apply {
            id = R.id.saved_panel
            visibility = View.GONE
            addView(inner)
        }
    }

    private fun buildBrowserPanel(): View {
        courseSpinner = Spinner(this).apply {
            id = R.id.course_spinner
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        readCourseButton = Button(this).apply {
            id = R.id.action_read_course
            setText(R.string.action_read_course)
            isAllCaps = false
            minWidth = 0
            isEnabled = false
            setOnClickListener { triggerSelectedCourseRead() }
        }
        val singleCourseRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(courseSpinner)
            addView(readCourseButton)
        }

        readSemesterButton = Button(this).apply {
            id = R.id.action_read_semester
            setText(R.string.action_read_semester)
            isAllCaps = false
            minWidth = 0
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { triggerSemesterRead() }
        }
        val backSavedButton = Button(this).apply {
            id = R.id.action_back_saved
            setText(R.string.action_back_saved)
            isAllCaps = false
            minWidth = 0
            setOnClickListener { showSavedPanel(activeBrowserDbScope) }
        }
        val semesterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(readSemesterButton)
            addView(backSavedButton)
        }

        readProgressText = TextView(this).apply {
            id = R.id.read_progress_text
            textSize = 12f
            setTextColor(Color.parseColor("#263238"))
            maxLines = 2
        }
        readProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            id = R.id.read_progress_bar
            isIndeterminate = false
            max = 1
            progress = 0
        }
        val progressMeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, 12, 0)
            addView(readProgressText)
            addView(readProgressBar)
        }
        cancelReadButton = Button(this).apply {
            id = R.id.action_cancel_read
            setText(R.string.action_cancel_read)
            isAllCaps = false
            minWidth = 0
            setOnClickListener { cancelActiveRead() }
        }
        readProgressRow = LinearLayout(this).apply {
            id = R.id.read_progress_row
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(4, 6, 0, 2)
            addView(progressMeta)
            addView(cancelReadButton)
        }

        val controlBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#ECEFF1"))
            setPadding(16, 8, 16, 8)
            addView(singleCourseRow)
            addView(semesterRow)
            addView(readProgressRow)
        }

        geckoView = GeckoView(this).apply {
            id = R.id.gecko_view
            setAutofillEnabled(false)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        return LinearLayout(this).apply {
            id = R.id.browser_panel
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(controlBar)
            addView(geckoView)
        }
    }

    private fun buildReviewPanel(): View {
        reviewSummaryView = TextView(this).apply {
            id = R.id.review_summary
            textSize = 14f
            setTextColor(Color.parseColor("#1C2833"))
        }

        val semLabel = TextView(this).apply {
            setText(R.string.label_semester)
            textSize = 13f
            setPadding(0, 16, 0, 4)
        }
        val semChoices = listOf(getString(R.string.semester_prompt)) +
            (1..12).map { getString(R.string.semester_option, it) }
        semesterSpinner = Spinner(this).apply {
            id = R.id.semester_spinner
            adapter = ArrayAdapter(
                this@GeckoCourseActivity,
                android.R.layout.simple_spinner_dropdown_item,
                semChoices,
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    updateSaveButtonState()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {
                    updateSaveButtonState()
                }
            }
        }

        futureDatesText = TextView(this).apply {
            id = R.id.future_dates_text
            textSize = 13f
            setTextColor(Color.parseColor("#8D4E00"))
        }
        futureDatesConfirm = CheckBox(this).apply {
            id = R.id.future_dates_confirm
            setText(R.string.future_dates_checkbox)
            setOnCheckedChangeListener { _, _ -> updateSaveButtonState() }
        }
        futureDatesBox = LinearLayout(this).apply {
            id = R.id.future_dates_box
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#FFF8E1"))
            setPadding(20, 16, 20, 16)
            visibility = View.GONE
            addView(futureDatesText)
            addView(futureDatesConfirm)
        }

        reviewErrorView = TextView(this).apply {
            id = R.id.review_error
            textSize = 14f
            setTextColor(Color.parseColor("#B71C1C"))
            visibility = View.GONE
            setPadding(0, 12, 0, 8)
        }

        saveCourseButton = Button(this).apply {
            id = R.id.action_save_course
            setText(R.string.action_save_course)
            isAllCaps = false
            minWidth = 0
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 12
            }
            setOnClickListener { saveReviewedPreview() }
        }
        val discardButton = Button(this).apply {
            id = R.id.action_discard_review
            setText(R.string.action_discard_review)
            isAllCaps = false
            minWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { discardReview() }
        }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 0)
            addView(saveCourseButton)
            addView(discardButton)
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 24)
            addView(reviewSummaryView)
            addView(semLabel)
            addView(semesterSpinner)
            addView(futureDatesBox)
            addView(reviewErrorView)
            addView(buttons)
        }

        return ScrollView(this).apply {
            id = R.id.review_panel
            visibility = View.GONE
            addView(inner)
        }
    }

    private fun showSavedPanel(scope: DbScope, statusOverrideRes: Int? = null) {
        teardownBrowserSession()
        pendingPreview = null
        pendingReviewIsSemester = false
        sessionMode = SessionMode.SAVED
        viewingDbScope = scope

        savedPanel.visibility = View.VISIBLE
        browserPanel.visibility = View.GONE
        reviewPanel.visibility = View.GONE

        modeLabel.setText(
            if (scope == DbScope.LIVE) R.string.mode_saved_live else R.string.mode_saved_fixture,
        )
        scopeLiveButton.isEnabled = scope != DbScope.LIVE
        scopeFixtureButton.isEnabled = scope != DbScope.FIXTURE
        deleteSavedButton.isEnabled = false
        savedContentView.setText(R.string.saved_loading)

        activityScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                CourseStore.loadAll(applicationContext, scope)
            }
            if (sessionMode != SessionMode.SAVED || viewingDbScope != scope) return@launch
            currentSavedProfiles = loaded
            deleteSavedButton.isEnabled = loaded.isNotEmpty()
            if (loaded.isEmpty()) {
                setNeutralStatus(statusOverrideRes ?: R.string.status_saved_empty)
                savedContentView.text = getString(R.string.saved_none_in_db, CourseStore.dbNameFor(scope))
            } else {
                setSuccessStatus(statusOverrideRes ?: R.string.status_saved_ready)
                savedContentView.text = formatSavedRecords(scope, loaded)
            }
        }
    }

    private fun deleteSavedProfiles() {
        val scope = viewingDbScope
        val toDelete = currentSavedProfiles.map { it.profile.id }
        if (toDelete.isEmpty()) return
        deleteSavedButton.isEnabled = false
        activityScope.launch {
            withContext(Dispatchers.IO) {
                for (profileId in toDelete) {
                    CourseStore.deleteProfile(applicationContext, scope, profileId)
                }
            }
            if (sessionMode == SessionMode.SAVED && viewingDbScope == scope) {
                showSavedPanel(scope, R.string.status_saved_deleted)
            }
        }
    }

    private fun startBrowserSession(mode: SessionMode, fixture: SyntheticFixture) {
        teardownBrowserSession()
        pendingPreview = null
        pendingReviewIsSemester = false
        sessionMode = mode
        currentFixture = fixture
        activeBrowserDbScope = if (mode == SessionMode.LIVE) DbScope.LIVE else DbScope.FIXTURE
        viewingDbScope = activeBrowserDbScope
        browserFailedClosed = false
        clearReadState()
        syntheticLoadPermitted = false
        syntheticLocationReached = false
        lastLocationUrl = null
        canGoBackInSession = false
        currentRoster = emptyList()
        currentRosterIncomplete = false
        lastServerPaths = emptyList()
        clearRosterUi()

        savedPanel.visibility = View.GONE
        reviewPanel.visibility = View.GONE
        browserPanel.visibility = View.VISIBLE

        modeLabel.setText(
            if (mode == SessionMode.LIVE) R.string.mode_live else R.string.mode_synthetic,
        )
        setNeutralStatus(R.string.status_starting)

        val geckoRuntime = getOrCreateRuntime(applicationContext)
        runtime = geckoRuntime
        geckoRuntime.settings.setAllowInsecureConnections(
            if (mode == SessionMode.LIVE) {
                GeckoRuntimeSettings.HTTPS_ONLY
            } else {
                GeckoRuntimeSettings.ALLOW_ALL
            },
        )

        val newSession = GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(true)
                .build(),
        )
        session = newSession
        if (!newSession.settings.usePrivateMode) {
            failClosed(FailureReason.NOT_PRIVATE_SESSION)
            return
        }

        configureSessionDelegates(newSession, mode)
        newSession.open(geckoRuntime)
        geckoView.setSession(newSession)

        preparePrivateExtension(geckoRuntime, newSession, mode, fixture)
    }

    private fun preparePrivateExtension(
        geckoRuntime: GeckoRuntime,
        activeSession: GeckoSession,
        mode: SessionMode,
        fixture: SyntheticFixture,
    ) {
        geckoRuntime.webExtensionController.ensureBuiltIn(
            PrivateCoursePolicy.EXTENSION_ASSET_URI,
            PrivateCoursePolicy.EXTENSION_ID,
        ).accept(
            { installed ->
                if (isFinishing || isDestroyed || session !== activeSession || browserFailedClosed) {
                    return@accept
                }
                if (installed == null) {
                    failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                    return@accept
                }
                setNeutralStatus(R.string.status_preparing_extension)
                if (installed.id == PrivateCoursePolicy.EXTENSION_ID &&
                    installed.isBuiltIn &&
                    installed.metaData.allowedInPrivateBrowsing &&
                    installed.metaData.enabled
                ) {
                    attachExtensionAndLoad(activeSession, installed, mode, fixture)
                    return@accept
                }
                geckoRuntime.webExtensionController
                    .setAllowedInPrivateBrowsing(installed, true)
                    .accept(
                        { permitted ->
                            if (isFinishing || isDestroyed || session !== activeSession || browserFailedClosed) {
                                return@accept
                            }
                            if (permitted == null ||
                                permitted.id != PrivateCoursePolicy.EXTENSION_ID ||
                                !permitted.isBuiltIn ||
                                !permitted.metaData.allowedInPrivateBrowsing ||
                                !permitted.metaData.enabled
                            ) {
                                failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                                return@accept
                            }
                            attachExtensionAndLoad(activeSession, permitted, mode, fixture)
                        },
                        {
                            if (!isFinishing && !isDestroyed && session === activeSession) {
                                failClosed(FailureReason.PRIVATE_PERMISSION_DENIED)
                            }
                        },
                    )
            },
            {
                if (!isFinishing && !isDestroyed && session === activeSession) {
                    failClosed(FailureReason.EXTENSION_INSTALL_FAILED)
                }
            },
        )
    }

    private fun attachExtensionAndLoad(
        activeSession: GeckoSession,
        extension: WebExtension,
        mode: SessionMode,
        fixture: SyntheticFixture,
    ) {
        registeredExtension = extension
        val delegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender,
            ): GeckoResult<Any>? {
                runOnMainThread {
                    if (session === activeSession && !browserFailedClosed) {
                        handleValidatedExtensionMessage(
                            nativeApp = nativeApp,
                            message = message,
                            sender = sender,
                            fromPort = null,
                        )
                    }
                }
                return null
            }

            override fun onConnect(port: WebExtension.Port) {
                runOnMainThread {
                    if (session === activeSession && !browserFailedClosed) {
                        handleNativePortConnect(port)
                    } else {
                        port.disconnect()
                    }
                }
            }
        }
        activeSession.webExtensionController.setMessageDelegate(
            extension,
            delegate,
            PrivateCoursePolicy.NATIVE_APP_NAME,
        )

        if (mode == SessionMode.SYNTHETIC) {
            val server = SyntheticFixtureServer(assets, fixture) {
                runOnMainThread {
                    if (session === activeSession && sessionMode == SessionMode.SYNTHETIC) {
                        failClosed(FailureReason.SERVER_ERROR)
                    }
                }
            }
            val url = try {
                server.start()
            } catch (_: Exception) {
                failClosed(FailureReason.SERVER_ERROR)
                return
            }
            fixtureServer = server
            expectedSyntheticUrl = url
            setNeutralStatus(R.string.status_synthetic_waiting)
            activeSession.loadUri(url)
        } else {
            expectedSyntheticUrl = null
            setNeutralStatus(R.string.status_live_waiting)
            activeSession.loadUri(PrivateCoursePolicy.LIVE_PORTAL_URL)
        }
    }

    private fun handleNativePortConnect(port: WebExtension.Port) {
        val activeSession = session ?: run {
            port.disconnect()
            return
        }
        val sender = port.sender
        val senderMeta = sender.webExtension.metaData
        val check = PrivateCoursePolicy.validateSender(
            mode = sessionMode,
            nativeApp = port.name,
            sessionPrivateMode = activeSession.settings.usePrivateMode,
            senderSameSession = sender.session === activeSession,
            senderSessionPrivateMode = sender.session?.settings?.usePrivateMode == true,
            senderExtensionId = sender.webExtension.id,
            senderExtensionBuiltIn = sender.webExtension.isBuiltIn,
            senderExtensionPrivateAllowed = senderMeta.allowedInPrivateBrowsing,
            senderExtensionEnabled = senderMeta.enabled,
            senderEnvironmentType = sender.environmentType,
            senderIsTopLevel = sender.isTopLevel,
            senderUrl = sender.url,
            expectedSyntheticUrl = expectedSyntheticUrl,
            payloadInIncognitoContext = true,
            payloadIsTopWindow = true,
        )
        if (check is CheckResult.Fail) {
            port.disconnect()
            failClosed(check.reason)
            return
        }
        val previousPort = activePort
        activePort = port
        previousPort?.disconnect()
        port.setDelegate(object : WebExtension.PortDelegate {
            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                runOnMainThread {
                    if (session === activeSession && !browserFailedClosed && activePort === port) {
                        handleValidatedExtensionMessage(
                            nativeApp = port.name,
                            message = message,
                            sender = port.sender,
                            fromPort = port,
                        )
                    }
                }
            }

            override fun onDisconnect(disconnected: WebExtension.Port) {
                runOnMainThread {
                    if (activePort === disconnected) {
                        activePort = null
                        if (session === activeSession && readingInProgress && !browserFailedClosed) {
                            clearReadState()
                            failClosed(FailureReason.REDIRECT_OR_NETWORK)
                        } else {
                            updateReadButtonState()
                        }
                    }
                }
            }
        })
        updateReadButtonState()
    }

    private fun handleValidatedExtensionMessage(
        nativeApp: String,
        message: Any,
        sender: WebExtension.MessageSender,
        fromPort: WebExtension.Port?,
    ) {
        val activeSession = session ?: return
        val json = message as? JSONObject ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val envelopeKeys = json.keys().asSequence().toList()
        if (PrivateCoursePolicy.hasDisallowedEnvelopeKey(envelopeKeys)) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val senderMeta = sender.webExtension.metaData
        val senderCheck = PrivateCoursePolicy.validateSender(
            mode = sessionMode,
            nativeApp = nativeApp,
            sessionPrivateMode = activeSession.settings.usePrivateMode,
            senderSameSession = sender.session === activeSession,
            senderSessionPrivateMode = sender.session?.settings?.usePrivateMode == true,
            senderExtensionId = sender.webExtension.id,
            senderExtensionBuiltIn = sender.webExtension.isBuiltIn,
            senderExtensionPrivateAllowed = senderMeta.allowedInPrivateBrowsing,
            senderExtensionEnabled = senderMeta.enabled,
            senderEnvironmentType = sender.environmentType,
            senderIsTopLevel = sender.isTopLevel,
            senderUrl = sender.url,
            expectedSyntheticUrl = expectedSyntheticUrl,
            payloadInIncognitoContext = json.opt("inIncognitoContext") as? Boolean,
            payloadIsTopWindow = json.opt("isTopWindow") as? Boolean,
        )
        if (senderCheck is CheckResult.Fail) {
            failClosed(senderCheck.reason)
            return
        }

        val type = json.optString("type")
        if (fromPort != null) {
            when (type) {
                "roster" -> handleRosterMessage(json)
                "readProgress" -> handleReadProgressMessage(json)
                "readError" -> handleReadErrorMessage(json)
                "coursePayload" -> handleCoursePayloadMessage(json)
                "semesterPayload" -> handleSemesterPayloadMessage(json)
                "readCancelled" -> Unit
                else -> failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            }
        } else {
            when (type) {
                "contextError" -> failClosed(FailureReason.NOT_INCOGNITO_CONTEXT)
                // A rejected dashboard has no active port or pending read ID yet.
                "pageNotice", "readError" -> failClosed(PrivateCoursePolicy.mapReadErrorCode(json.optString("code")))
                else -> failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            }
        }
    }

    private fun handleRosterMessage(json: JSONObject) {
        if (json.has("incomplete") && json.opt("incomplete") !is Boolean) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val list = json.optJSONArray("courses") ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val entries = ArrayList<RosterEntry>(list.length())
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: run {
                failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                return
            }
            val keys = item.keys().asSequence().toList()
            if (PrivateCoursePolicy.hasDisallowedEnvelopeKey(keys)) {
                failClosed(FailureReason.UNEXPECTED_PAYLOAD)
                return
            }
            val code = item.optString("code", "")
            val name = item.optString("name", "")
            val percent = item.optDouble("percent", Double.NaN)
            entries.add(RosterEntry(code, name, percent))
        }
        val semester = json.optInt("semester", 0)
        val validation = PrivateCoursePolicy.validateRosterEntries(entries, semester)
        if (validation is CheckResult.Fail) {
            failClosed(validation.reason)
            return
        }

        val incomplete = json.optBoolean("incomplete", false)
        currentRoster = entries
        currentRosterIncomplete = incomplete
        val labels = entries.map { "${it.code} · ${it.name} (${formatNum(it.percent)}%)" }
        courseSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
        updateReadButtonState()
        if (incomplete) {
            statusView.setText(R.string.status_roster_partial)
            statusView.setTextColor(Color.parseColor("#8D4E00"))
        } else {
            statusView.text = getString(R.string.status_roster_ready_count, entries.size)
            statusView.setTextColor(Color.DKGRAY)
        }
    }

    private fun handleReadProgressMessage(json: JSONObject) {
        if (!readingInProgress || pendingReadMode != ReadMode.SEMESTER) {
            return
        }
        val msgReadId = json.optLong("readId", -1L)
        if (msgReadId != pendingReadId) {
            return
        }
        val current = json.optInt("current", -1)
        val total = json.optInt("total", -1)
        val code = json.optString("code", "")
        val stage = json.optString("stage", "")
        if (total != pendingReadRoster.size ||
            current !in 1..total ||
            current < lastProgressCurrent ||
            pendingReadRoster.getOrNull(current - 1)?.code != code ||
            stage !in setOf("Attendance", "CIE")
        ) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        lastProgressCurrent = current
        mainHandler.removeCallbacks(stepStallTimeoutRunnable)
        mainHandler.postDelayed(stepStallTimeoutRunnable, PrivateCoursePolicy.STEP_STALL_TIMEOUT_MS)

        val stepsTotal = total * 2
        val stepProgress = ((current - 1) * 2 + if (stage == "CIE") 1 else 0).coerceIn(0, stepsTotal)
        readProgressBar.isIndeterminate = false
        readProgressBar.max = stepsTotal
        readProgressBar.progress = stepProgress
        val text = getString(R.string.progress_reading_semester, current, total, code, stage)
        readProgressText.text = text
        statusView.text = text
        statusView.setTextColor(Color.DKGRAY)
    }

    private fun handleReadErrorMessage(json: JSONObject) {
        val reason = PrivateCoursePolicy.mapReadErrorCode(json.optString("code"))
        val hasReadId = json.has("readId")
        val msgReadId = json.optLong("readId", -1L)
        val isFatalPortalStop = reason == FailureReason.ACCESS_DENIED ||
            reason == FailureReason.RATE_LIMITED ||
            reason == FailureReason.VERIFICATION_REQUIRED

        if (!isFatalPortalStop) {
            if (!readingInProgress) return
            if (hasReadId && msgReadId != pendingReadId) return
        }
        clearReadState()
        failClosed(reason)
    }

    private fun handleCoursePayloadMessage(json: JSONObject) {
        val msgReadId = if (json.has("readId")) json.optLong("readId", -1L) else pendingReadId
        if (!readingInProgress || pendingReadMode != ReadMode.SINGLE || msgReadId != pendingReadId) {
            if (json.has("readId") && msgReadId in 1 until nextReadId) return
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val requestedRoster = pendingReadRoster
        clearReadState()

        val (_, preview) = parseValidatedPayload(
            encoded = json.opt("payload"),
            maxChars = PrivateCoursePolicy.MAX_SINGLE_PAYLOAD_CHARS,
            expectedCount = 1,
        ) ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val returnedRoster = preview.courses.map {
            RosterEntry(
                code = it.course.code,
                name = it.course.name,
                percent = it.course.reportedPercent ?: Double.NaN,
            )
        }
        if (PrivateCoursePolicy.verifyBatchCoursesMatchRoster(requestedRoster, returnedRoster) is CheckResult.Fail) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        showReviewPanel(preview, isSemester = false)
    }

    private fun handleSemesterPayloadMessage(json: JSONObject) {
        val msgReadId = json.optLong("readId", -1L)
        if (!readingInProgress || pendingReadMode != ReadMode.SEMESTER || msgReadId != pendingReadId) {
            if (msgReadId in 1 until nextReadId) return
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }
        val requestedRoster = pendingReadRoster
        clearReadState()

        val (_, preview) = parseValidatedPayload(
            encoded = json.opt("payload"),
            maxChars = PrivateCoursePolicy.MAX_BATCH_PAYLOAD_CHARS,
            expectedCount = requestedRoster.size,
        ) ?: run {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        val returnedRoster = preview.courses.map {
            RosterEntry(
                code = it.course.code,
                name = it.course.name,
                percent = it.course.reportedPercent ?: Double.NaN,
            )
        }
        if (PrivateCoursePolicy.verifyBatchCoursesMatchRoster(requestedRoster, returnedRoster) is CheckResult.Fail) {
            failClosed(FailureReason.UNEXPECTED_PAYLOAD)
            return
        }

        showReviewPanel(preview, isSemester = true)
    }

    private fun parseValidatedPayload(
        encoded: Any?,
        maxChars: Int,
        expectedCount: Int,
    ): Pair<JSONObject, PortalPreview>? {
        val str = encoded as? String ?: return null
        if (str.length !in 1..maxChars) return null
        val payload = runCatching { JSONObject(str) }.getOrNull() ?: return null
        if (PrivateCoursePolicy.hasDisallowedEnvelopeKey(payload.keys().asSequence().toList())) {
            return null
        }
        val expected = payload.optInt("expected", -1)
        val coursesArr = payload.optJSONArray("courses")
        if (expected != expectedCount || coursesArr == null || coursesArr.length() != expectedCount) {
            return null
        }
        for (i in 0 until coursesArr.length()) {
            val obj = coursesArr.optJSONObject(i) ?: return null
            if (PrivateCoursePolicy.hasDisallowedEnvelopeKey(obj.keys().asSequence().toList())) {
                return null
            }
        }
        val preview = try {
            parsePreview(payload)
        } catch (_: ImportFailure) {
            return null
        } catch (_: Exception) {
            return null
        }
        if (preview.courses.size != expectedCount) return null
        return payload to preview
    }

    private fun triggerSelectedCourseRead() {
        if (readingInProgress || browserFailedClosed) return
        val port = activePort ?: return
        val idx = courseSpinner.selectedItemPosition
        val entry = currentRoster.getOrNull(idx) ?: return

        val readId = nextReadId++
        readingInProgress = true
        pendingReadMode = ReadMode.SINGLE
        pendingReadId = readId
        pendingReadRoster = listOf(entry)
        lastProgressCurrent = 0
        readProgressBar.isIndeterminate = true
        readProgressText.text = getString(R.string.status_reading_course_code, entry.code)
        updateReadButtonState()
        setNeutralStatus(R.string.status_reading_course)

        clearReadTimers()
        mainHandler.postDelayed(totalTimeoutRunnable, PrivateCoursePolicy.READ_TIMEOUT_MS)

        port.postMessage(
            JSONObject()
                .put("type", "readCourse")
                .put("readId", readId)
                .put("code", entry.code),
        )
    }

    private fun triggerSemesterRead() {
        if (readingInProgress || browserFailedClosed) return
        val port = activePort ?: return
        if (!PrivateCoursePolicy.canReadSemester(currentRoster, currentRosterIncomplete, 0)) {
            return
        }
        val rosterSnapshot = currentRoster.toList()
        val readId = nextReadId++
        readingInProgress = true
        pendingReadMode = ReadMode.SEMESTER
        pendingReadId = readId
        pendingReadRoster = rosterSnapshot
        lastProgressCurrent = 0
        readProgressBar.isIndeterminate = false
        readProgressBar.max = rosterSnapshot.size * 2
        readProgressBar.progress = 0
        val startingText = resources.getQuantityString(
            R.plurals.status_reading_semester_starting,
            rosterSnapshot.size,
            rosterSnapshot.size,
        )
        readProgressText.text = startingText
        updateReadButtonState()
        statusView.text = startingText
        statusView.setTextColor(Color.DKGRAY)

        clearReadTimers()
        mainHandler.postDelayed(
            totalTimeoutRunnable,
            PrivateCoursePolicy.semesterReadTimeoutMs(rosterSnapshot.size),
        )
        mainHandler.postDelayed(stepStallTimeoutRunnable, PrivateCoursePolicy.STEP_STALL_TIMEOUT_MS)

        port.postMessage(
            JSONObject()
                .put("type", "readSemester")
                .put("readId", readId)
                .put("codes", JSONArray(rosterSnapshot.map { it.code })),
        )
    }

    private fun cancelActiveRead() {
        if (!readingInProgress || browserFailedClosed) return
        val cancelledId = pendingReadId
        clearReadState()
        updateReadButtonState()
        activePort?.postMessage(
            JSONObject()
                .put("type", "cancelRead")
                .put("readId", cancelledId),
        )
        setNeutralStatus(R.string.status_read_cancelled)
    }

    private fun onReadTimedOut() {
        if (!readingInProgress) return
        clearReadState()
        failClosed(FailureReason.TIMEOUT)
    }

    private fun clearReadTimers() {
        mainHandler.removeCallbacks(totalTimeoutRunnable)
        mainHandler.removeCallbacks(stepStallTimeoutRunnable)
    }

    private fun clearReadState() {
        clearReadTimers()
        readingInProgress = false
        pendingReadMode = null
        pendingReadId = 0L
        pendingReadRoster = emptyList()
        lastProgressCurrent = 0
    }

    private fun showReviewPanel(preview: PortalPreview, isSemester: Boolean) {
        pendingPreview = preview
        pendingReviewIsSemester = isSemester
        savingInProgress = false
        reviewErrorView.visibility = View.GONE
        reviewErrorView.text = ""

        browserPanel.visibility = View.GONE
        savedPanel.visibility = View.GONE
        reviewPanel.visibility = View.VISIBLE

        modeLabel.setText(
            when {
                isSemester && activeBrowserDbScope == DbScope.LIVE -> R.string.mode_review_live_semester
                isSemester -> R.string.mode_review_fixture_semester
                activeBrowserDbScope == DbScope.LIVE -> R.string.mode_review_live
                else -> R.string.mode_review_fixture
            },
        )
        if (isSemester) {
            statusView.text = resources.getQuantityString(
                R.plurals.status_review_semester_ready,
                preview.courses.size,
                preview.courses.size,
            )
            statusView.setTextColor(Color.DKGRAY)
        } else {
            setNeutralStatus(R.string.status_review_ready)
        }

        saveCourseButton.setText(
            if (isSemester) R.string.action_save_semester else R.string.action_save_course,
        )
        reviewSummaryView.text = formatReviewSummary(preview, isSemester)

        val suggested = preview.suggestedSemester.takeIf { it in 1..12 } ?: 0
        semesterSpinner.setSelection(suggested)

        if (preview.excludedDates.isNotEmpty()) {
            val allDates = preview.excludedDates.entries.joinToString("\n") { (code, dates) ->
                "$code: ${dates.distinct().joinToString()}"
            }
            futureDatesText.text = getString(R.string.future_dates_warning, allDates)
            futureDatesConfirm.isChecked = false
            futureDatesBox.visibility = View.VISIBLE
        } else {
            futureDatesConfirm.isChecked = false
            futureDatesBox.visibility = View.GONE
        }
        updateSaveButtonState()
    }

    private fun updateSaveButtonState() {
        val preview = pendingPreview
        val semester = semesterSpinner.selectedItemPosition
        val datesOk = preview != null &&
            (preview.excludedDates.isEmpty() || futureDatesConfirm.isChecked)
        semesterSpinner.isEnabled = !savingInProgress
        futureDatesConfirm.isEnabled = !savingInProgress
        reviewPanel.findViewById<Button>(R.id.action_discard_review).isEnabled = !savingInProgress
        saveCourseButton.isEnabled = !savingInProgress && semester in 1..12 && datesOk
    }

    private fun saveReviewedPreview() {
        if (savingInProgress) return
        val preview = pendingPreview ?: return
        val isSemester = pendingReviewIsSemester
        val semester = semesterSpinner.selectedItemPosition
        if (semester !in 1..12) return
        if (preview.excludedDates.isNotEmpty() && !futureDatesConfirm.isChecked) return

        savingInProgress = true
        updateSaveButtonState()
        reviewErrorView.visibility = View.GONE

        val targetScope = activeBrowserDbScope
        activityScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    CourseStore.savePortalPreview(
                        context = applicationContext,
                        scope = targetScope,
                        preview = preview,
                        semester = semester,
                        isSemester = isSemester,
                    )
                }
            }
            if (isFinishing || isDestroyed) return@launch
            savingInProgress = false
            outcome.fold(
                onSuccess = {
                    showSavedPanel(targetScope, R.string.status_saved_confirmed)
                },
                onFailure = { err ->
                    val message = (err as? IllegalArgumentException)?.message
                        ?.replace("Refresh this preview in Firefox.", "Preview expired. Read again before saving.")
                        ?: (err as? ImportFailure)?.reason
                        ?: getString(R.string.review_save_error_generic)
                    reviewErrorView.text = message
                    reviewErrorView.visibility = View.VISIBLE
                    updateSaveButtonState()
                },
            )
        }
    }

    private fun discardReview() {
        if (savingInProgress) return
        pendingPreview = null
        pendingReviewIsSemester = false
        savingInProgress = false
        reviewPanel.visibility = View.GONE
        if (session != null && !browserFailedClosed && sessionMode != SessionMode.SAVED) {
            browserPanel.visibility = View.VISIBLE
            modeLabel.setText(
                if (sessionMode == SessionMode.LIVE) R.string.mode_live else R.string.mode_synthetic,
            )
            updateReadButtonState()
            when {
                currentRosterIncomplete -> {
                    statusView.setText(R.string.status_roster_partial)
                    statusView.setTextColor(Color.parseColor("#8D4E00"))
                }
                currentRoster.isNotEmpty() -> {
                    statusView.text = getString(R.string.status_roster_ready_count, currentRoster.size)
                    statusView.setTextColor(Color.DKGRAY)
                }
                else -> setNeutralStatus(R.string.status_live_waiting)
            }
        } else {
            showSavedPanel(activeBrowserDbScope)
        }
    }

    private fun configureSessionDelegates(targetSession: GeckoSession, mode: SessionMode) {
        targetSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                canGoBackInSession = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val allowed = PrivateCoursePolicy.isAllowedTopLevelLoad(
                    mode = mode,
                    candidateUri = request.uri,
                    expectedSyntheticUrl = expectedSyntheticUrl,
                    target = request.target,
                    isRedirect = request.isRedirect,
                    isDirectNavigation = request.isDirectNavigation,
                    syntheticAlreadyConsumed = syntheticLoadPermitted,
                )
                if (!allowed) {
                    failClosed(FailureReason.BLOCKED_NAVIGATION)
                    return GeckoResult.deny()
                }
                if (mode == SessionMode.SYNTHETIC) {
                    syntheticLoadPermitted = true
                }
                return GeckoResult.allow()
            }

            override fun onSubframeLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val allowed = PrivateCoursePolicy.isAllowedSubframeLoad(mode, request.uri)
                if (!allowed) {
                    if (mode == SessionMode.SYNTHETIC) {
                        failClosed(FailureReason.BLOCKED_SUBFRAME)
                    } else {
                        setErrorStatus(R.string.status_fail_blocked_subframe)
                    }
                    return GeckoResult.deny()
                }
                return GeckoResult.allow()
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                failClosed(FailureReason.BLOCKED_WINDOW)
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                failClosed(FailureReason.LOAD_ERROR)
                return GeckoResult.fromValue(null)
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url != lastLocationUrl) {
                    lastLocationUrl = url
                    clearRosterUi()
                }
                if (mode == SessionMode.SYNTHETIC) {
                    val expected = expectedSyntheticUrl
                    if (expected != null && url == expected) {
                        syntheticLocationReached = true
                        return
                    }
                    val initialBlank = !syntheticLocationReached && url == "about:blank"
                    if (url != null && !initialBlank) {
                        failClosed(FailureReason.BLOCKED_NAVIGATION)
                    }
                } else if (mode == SessionMode.LIVE) {
                    val allowed = url == "about:blank" || PrivateCoursePolicy.isAllowedLivePortalUri(url)
                    if (url != null && !allowed) {
                        failClosed(FailureReason.BLOCKED_NAVIGATION)
                    }
                }
            }
        }

        targetSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (!success && !browserFailedClosed) {
                    failClosed(FailureReason.PAGE_STOPPED)
                }
            }
        }

        targetSession.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                failClosed(FailureReason.BLOCKED_DOWNLOAD)
            }

            override fun onCrash(session: GeckoSession) {
                failClosed(FailureReason.SESSION_CRASHED)
            }

            override fun onKill(session: GeckoSession) {
                failClosed(FailureReason.SESSION_CRASHED)
            }
        }

        targetSession.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                callback.reject()
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int> {
                return GeckoResult.fromValue(
                    GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                )
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                callback.reject()
            }
        }

        val handler = GeckoPromptHandler(this)
        promptHandler = handler
        targetSession.promptDelegate = handler
    }

    private fun failClosed(reason: FailureReason) {
        if (browserFailedClosed) return
        browserFailedClosed = true
        clearReadState()
        closeFixtureServer()
        clearExtensionChannel()
        clearRosterUi()
        session?.let { s ->
            if (s.isOpen) s.stop()
        }
        setErrorStatus(failureStringRes(reason))
    }

    private fun clearRosterUi() {
        clearReadState()
        currentRoster = emptyList()
        currentRosterIncomplete = false
        val portToClose = activePort
        activePort = null
        portToClose?.disconnect()
        courseSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            emptyList<String>(),
        )
        updateReadButtonState()
    }

    private fun updateReadButtonState() {
        val portReady = !browserFailedClosed && !readingInProgress && activePort != null
        courseSpinner.isEnabled = portReady && currentRoster.isNotEmpty()
        readCourseButton.isEnabled = portReady && currentRoster.isNotEmpty()
        val canReadSemester = PrivateCoursePolicy.canReadSemester(
            entries = currentRoster,
            incomplete = currentRosterIncomplete,
            semester = 0,
        )
        readSemesterButton.isEnabled = portReady && canReadSemester
        readSemesterButton.text = if (canReadSemester) {
            getString(R.string.action_read_semester_count, currentRoster.size)
        } else {
            getString(R.string.action_read_semester)
        }
        readProgressRow.visibility = if (readingInProgress && !browserFailedClosed) View.VISIBLE else View.GONE
        cancelReadButton.isEnabled = readingInProgress && !browserFailedClosed
    }

    private fun clearExtensionChannel() {
        val portToClose = activePort
        activePort = null
        portToClose?.disconnect()
        val ext = registeredExtension ?: return
        registeredExtension = null
        session?.webExtensionController?.setMessageDelegate(
            ext,
            null,
            PrivateCoursePolicy.NATIVE_APP_NAME,
        )
    }

    private fun closeFixtureServer() {
        fixtureServer?.let { server ->
            lastServerPaths = server.requestedPaths
            server.close()
        }
        fixtureServer = null
    }

    private fun teardownBrowserSession() {
        clearReadState()
        lastLocationUrl = null
        closeFixtureServer()
        clearExtensionChannel()
        promptHandler?.dismissActiveDialog()
        promptHandler = null
        if (::geckoView.isInitialized) {
            geckoView.releaseSession()
        }
        val activeSession = session
        session = null
        activeSession?.let { s ->
            s.navigationDelegate = null
            s.progressDelegate = null
            s.contentDelegate = null
            s.permissionDelegate = null
            s.promptDelegate = null
            if (s.isOpen) {
                s.stop()
                s.close()
            }
        }
        if (activeSession != null) {
            runtime?.storageController?.clearData(
                StorageController.ClearFlags.COOKIES or
                    StorageController.ClearFlags.ALL_CACHES or
                    StorageController.ClearFlags.DOM_STORAGES or
                    StorageController.ClearFlags.AUTH_SESSIONS,
            )
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            runOnUiThread(action)
        }
    }

    private fun setNeutralStatus(resId: Int) {
        statusView.setText(resId)
        statusView.setTextColor(Color.DKGRAY)
    }

    private fun setSuccessStatus(resId: Int) {
        statusView.setText(resId)
        statusView.setTextColor(Color.parseColor("#1B5E20"))
    }

    private fun setErrorStatus(resId: Int) {
        statusView.setText(resId)
        statusView.setTextColor(Color.parseColor("#B71C1C"))
    }

    private fun failureStringRes(reason: FailureReason): Int = when (reason) {
        FailureReason.NOT_PRIVATE_SESSION -> R.string.status_fail_private_session
        FailureReason.EXTENSION_INSTALL_FAILED -> R.string.status_fail_extension_install
        FailureReason.PRIVATE_PERMISSION_DENIED -> R.string.status_fail_private_permission
        FailureReason.NOT_INCOGNITO_CONTEXT -> R.string.status_fail_not_incognito_context
        FailureReason.UNTRUSTED_SENDER -> R.string.status_fail_untrusted_sender
        FailureReason.UNEXPECTED_PAYLOAD -> R.string.status_fail_unexpected_payload
        FailureReason.BLOCKED_NAVIGATION -> R.string.status_fail_blocked_navigation
        FailureReason.BLOCKED_SUBFRAME -> R.string.status_fail_blocked_subframe
        FailureReason.BLOCKED_WINDOW -> R.string.status_fail_blocked_window
        FailureReason.BLOCKED_DOWNLOAD -> R.string.status_fail_blocked_download
        FailureReason.LOAD_ERROR -> R.string.status_fail_load_error
        FailureReason.PAGE_STOPPED -> R.string.status_fail_page_stopped
        FailureReason.SESSION_CRASHED -> R.string.status_fail_session_crashed
        FailureReason.SERVER_ERROR -> R.string.status_fail_server_error
        FailureReason.ACCESS_DENIED -> R.string.status_fail_access_denied
        FailureReason.RATE_LIMITED -> R.string.status_fail_rate_limited
        FailureReason.REDIRECT_OR_NETWORK -> R.string.status_fail_redirect_or_network
        FailureReason.VERIFICATION_REQUIRED -> R.string.status_fail_verification_required
        FailureReason.TIMEOUT -> R.string.status_fail_timeout
    }

    private fun formatReviewSummary(preview: PortalPreview, isSemester: Boolean): String = buildString {
        if (isSemester) {
            append("Semester batch · ").append(preview.courses.size).append(" courses\n")
            append("Read timestamp: ").append(formatInstant(preview.readAt)).append(" (").append(preview.readAt).append(")\n")
        }
        preview.courses.forEachIndexed { index, snapshot ->
            val c = snapshot.course
            if (isSemester) {
                append("\n----------------------------------------\n")
                append("Course ").append(index + 1).append(" of ").append(preview.courses.size).append(": ")
            }
            append(c.code).append(" · ").append(c.name).append('\n')
            append("Reported attendance: ").append(c.reportedPercent?.let { "${formatNum(it)}%" } ?: "Unavailable").append('\n')
            if (c.present == null) {
                append("Completed attendance: No completed attendance entries\n")
            } else {
                append("Completed attendance: ")
                    .append("${c.present} present · ${c.absent} absent (${c.conducted} conducted)\n")
            }
            val finalLabel = c.finalCie?.let { "${formatNum(it)} / ${formatNum(c.maxCie)}" } ?: "Unavailable"
            append("Final CIE: ").append(finalLabel).append('\n')
            if (!isSemester) {
                append("Read timestamp: ").append(formatInstant(preview.readAt)).append(" (").append(preview.readAt).append(")\n")
            }
            val excludedForCourse = preview.excludedDates[c.code].orEmpty()
            if (excludedForCourse.isNotEmpty()) {
                append("Excluded future dates (${excludedForCourse.size}): ")
                    .append(excludedForCourse.distinct().joinToString()).append('\n')
            }
            append("\nAssessments (${snapshot.assessments.size}):\n")
            for (a in snapshot.assessments) {
                val scoreText = when (a.publication) {
                    Publication.PUBLISHED -> "${formatNum(a.marks)} / ${formatNum(a.maximum)}"
                    else -> a.publication.label
                }
                append("• ").append(a.label).append(": ").append(scoreText)
                    .append(" [").append(a.publication.name).append("]\n")
            }
            append("\nCompleted attendance slots (${snapshot.slots.size}):\n")
            if (snapshot.slots.isEmpty()) {
                append("• None\n")
            } else {
                for (slot in snapshot.slots) {
                    val duration = slot.endMinute - slot.startMinute
                    append("• ").append(slot.date).append(' ')
                        .append(formatMinute(slot.startMinute)).append('–').append(formatMinute(slot.endMinute))
                        .append(" (${duration}m) · ")
                        .append(if (slot.present) "Present" else "Absent")
                        .append('\n')
                }
            }
        }
    }.trimEnd()

    private fun formatSavedRecords(scope: DbScope, records: List<SavedProfileRecords>): String = buildString {
        append("Database: ").append(CourseStore.dbNameFor(scope)).append('\n')
        for ((profile, courses) in records) {
            append('\n').append("Profile: ").append(profile.id)
                .append(" · ").append(profile.name)
                .append(" · Semester ").append(profile.semester).append('\n')
            if (courses.isEmpty()) {
                append("(No courses saved in this profile)\n")
            }
            for (snapshot in courses) {
                val c = snapshot.course
                append("----------------------------------------\n")
                append(c.code).append(" · ").append(c.name).append('\n')
                append("Reported: ").append(c.reportedPercent?.let { "${formatNum(it)}%" } ?: "Unavailable").append('\n')
                if (c.present == null) {
                    append("Completed: No completed attendance entries\n")
                } else {
                    append("Completed: ${c.present} present · ${c.absent} absent (${c.conducted} conducted)\n")
                }
                val finalLabel = c.finalCie?.let { "${formatNum(it)} / ${formatNum(c.maxCie)}" } ?: "Unavailable"
                append("Final CIE: ").append(finalLabel).append('\n')
                append("Saved at: ").append(formatInstant(c.savedAt)).append(" (").append(c.savedAt).append(")\n")
                append("Assessments (${snapshot.assessments.size}):\n")
                for (a in snapshot.assessments) {
                    val scoreText = when (a.publication) {
                        Publication.PUBLISHED -> "${formatNum(a.marks)} / ${formatNum(a.maximum)}"
                        else -> a.publication.label
                    }
                    append("  • ").append(a.label).append(": ").append(scoreText)
                        .append(" [").append(a.publication.name).append("]\n")
                }
                append("Slots (${snapshot.slots.size}):\n")
                for (slot in snapshot.slots) {
                    val duration = slot.endMinute - slot.startMinute
                    append("  • ").append(slot.date).append(' ')
                        .append(formatMinute(slot.startMinute)).append('–').append(formatMinute(slot.endMinute))
                        .append(" (${duration}m) · ")
                        .append(if (slot.present) "Present" else "Absent")
                        .append('\n')
                }
            }
        }
    }.trimEnd()

    private fun formatNum(value: Double?): String {
        if (value == null) return "Unavailable"
        val text = if (value % 1.0 == 0.0) {
            value.toLong().toString()
        } else {
            value.toString()
        }
        return text
    }

    private fun formatMinute(totalMinutes: Int): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    private fun formatInstant(epochMillis: Long): String {
        return Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(TIME_FORMATTER)
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        activityScope.cancel()
        teardownBrowserSession()
        if (isFinishing) {
            CourseStore.closeAll()
        }
        super.onDestroy()
    }

    internal fun currentServerPathsForTest(): List<String> =
        fixtureServer?.requestedPaths ?: lastServerPaths

    internal fun currentRuntimeSettingsForTest(): GeckoRuntimeSettings? = runtime?.settings

    companion object {
        const val EXTRA_START_MODE = "dev.msritian.geckocourse.START_MODE"
        const val EXTRA_DB_SCOPE = "dev.msritian.geckocourse.DB_SCOPE"
        const val EXTRA_FIXTURE = "dev.msritian.geckocourse.FIXTURE"

        private val TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

        @Volatile
        private var sharedRuntime: GeckoRuntime? = null

        private fun getOrCreateRuntime(context: Context): GeckoRuntime {
            sharedRuntime?.let { return it }
            return synchronized(this) {
                sharedRuntime ?: GeckoRuntime.create(
                    context,
                    GeckoRuntimeSettings.Builder()
                        .loginAutofillEnabled(false)
                        .consoleOutput(false)
                        .debugLogging(false)
                        .remoteDebuggingEnabled(false)
                        .aboutConfigEnabled(false)
                        .translationsOfferPopup(false)
                        .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY)
                        .build(),
                ).also { sharedRuntime = it }
            }
        }
    }
}
