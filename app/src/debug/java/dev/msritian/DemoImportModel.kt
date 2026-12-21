package dev.msritian

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.msritian.data.AcademicBatch
import dev.msritian.data.applyDemo
import dev.msritian.ui.DashboardModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class DemoImportState(
    val saved: Boolean = false,
    val saving: Boolean = false,
    val message: String = "",
)

internal class DemoImportModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf(DemoImportState())
        private set

    fun save(batch: AcademicBatch) {
        if (state.saving) return
        state = DemoImportState(saving = true, message = "Saving semester…")
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val repository = DashboardModel.sharedRepository(app)
                val previous = repository.courses(batch.profile.id).first()
                if (!repository.applyDemo(batch)) {
                    state = DemoImportState(message = "Newer demo marks are already saved.")
                    return@launch
                }
                DashboardModel.selectActiveProfile(app, batch.profile.id)
                val changes = batch.courses.flatMap { snapshot ->
                    val old = previous.find { it.course.id == snapshot.course.id }
                    snapshot.assessments.filter { item ->
                        old != null && old.assessments.firstOrNull { it.key == item.key } != item
                    }.map { "${snapshot.course.code} ${it.label}" }
                }
                val result = when {
                    previous.isEmpty() -> "Synced ${batch.courses.size} courses"
                    changes.isEmpty() && batch.courses.any { row ->
                        previous.none { it.course.copy(savedAt = 0) == row.course && it.slots.toSet() == row.slots.toSet() }
                    } -> "Semester updated"
                    changes.isEmpty() -> "Up to date"
                    else -> "Updated " + changes.joinToString()
                }
                state = DemoImportState(saved = true, message = result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state = DemoImportState(message = "Demo sync failed. Try again.")
            }
        }
    }
}
