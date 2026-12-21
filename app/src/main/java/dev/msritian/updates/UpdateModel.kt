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
    data class Available(val release: Release) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val file: File, val version: String) : UpdateState
    data class Failure(val message: String) : UpdateState
}

internal class UpdateModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val prefs = app.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private var task: Job? = null
    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    init {
        // Remove stale downloads after replacement or process death.
        viewModelScope.launch(Dispatchers.IO) {
            val root = File(app.cacheDir, "updates")
            for (dir in listOf(root, File(root, "verified"))) {
                dir.listFiles()?.filter { it.isFile && it.extension == "apk" }?.forEach { it.delete() }
            }
        }
    }

    fun check(automatic: Boolean) {
        if (state != UpdateState.Idle) return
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
        if (state != UpdateState.Available(release)) return
        state = UpdateState.Downloading(0)
        task = viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    downloadUpdate(app, release) { percent ->
                        launch(Dispatchers.Main) { state = UpdateState.Downloading(percent) }
                    }
                }
                state = UpdateState.Ready(file, release.version)
            } catch (e: CancellationException) {
                throw e
            } catch (_: InvalidUpdate) {
                state = UpdateState.Failure("The APK failed verification. Nothing was installed.")
            } catch (_: Exception) {
                state = UpdateState.Failure("Download failed. Check your connection and free storage, then try again.")
            }
        }
    }

    fun installerFailed() {
        state = UpdateState.Failure("Couldn’t open the Android installer. Check your installation settings and try again.")
    }

    fun dismiss() {
        task?.cancel()
        if (state is UpdateState.Available || state is UpdateState.Ready) {
            prefs.edit { putLong("checked", System.currentTimeMillis()) }
        }
        state = UpdateState.Idle
    }
}
