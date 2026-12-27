package dev.msritian.updates

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Current(val version: String) : UpdateState
    data class Available(val release: Release, val resume: Boolean = false) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val file: File, val version: String) : UpdateState
    data class Failure(val message: String) : UpdateState
}

internal class UpdateModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val prefs = app.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private var task: Job? = null
    private var local by mutableStateOf<UpdateState>(UpdateState.Idle)
    var state: UpdateState
        get() = Transfer.state.value ?: local
        private set(value) { local = value }

    init {
        if (Transfer.state.value == null) {
            Transfer.pending(app)?.let { local = UpdateState.Available(it, resume = true) }
        }
    }

    fun check(automatic: Boolean) {
        if (state != UpdateState.Idle) return
        if (!automatic) Transfer.pending(app)?.let {
            local = UpdateState.Available(it, resume = true)
            return
        }
        if (automatic && (task?.isActive == true ||
                app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 ||
                !checkDue(prefs.getLong("checked", 0), System.currentTimeMillis()))) return

        task?.cancel()
        if (!automatic) state = UpdateState.Checking
        task = viewModelScope.launch {
            try {
                val (version, release) = withContext(Dispatchers.IO) {
                    val installed = requireNotNull(app.installedApp().versionName)
                    installed to checkGitHub(installed)
                }
                prefs.edit { putLong("checked", System.currentTimeMillis()) }
                state = when {
                    release != null -> UpdateState.Available(release)
                    automatic -> UpdateState.Idle
                    else -> UpdateState.Current(version)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (!automatic) state = UpdateState.Failure("Couldn’t reach or verify the GitHub release. Check your connection and try again.")
            }
        }
    }

    fun download(release: Release) {
        if ((state as? UpdateState.Available)?.release != release) return
        local = UpdateState.Idle
        Transfer.start(app, release)
    }

    fun installerFailed() {
        Transfer.dismiss(app)
        state = UpdateState.Failure("Couldn’t open the Android installer. Check your installation settings and try again.")
    }

    fun dismiss() {
        val previous = state
        Transfer.dismiss(app, paused = previous is UpdateState.Downloading)
        task?.cancel()
        if (previous is UpdateState.Available || previous is UpdateState.Ready) {
            prefs.edit { putLong("checked", System.currentTimeMillis()) }
        }
        state = UpdateState.Idle
    }
}
