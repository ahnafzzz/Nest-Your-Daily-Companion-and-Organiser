package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.OrganizerPersistenceResult
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendTimeoutException
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.InvalidModelOutputException
import com.example.nestyourdailyemotionalcompanion.domain.repository.ModelUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.MalformedBackendResponseException

data class BrainDumpState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val response: BrainDumpResponse? = null,
    val persistence: OrganizerPersistenceResult? = null,
    val unresolved: List<String> = emptyList()
)

data class MappedOrganizerItems(
    val tasks: List<Task>,
    val events: List<Event>,
    val memories: List<Memory>,
    val unresolved: List<String>
)

object BrainDumpErrorMapper {
    fun message(error: Exception): String = when (error) {
        is ModelUnavailableException -> "FastAPI is available, but the Organizer model is unavailable. Your text was not changed."
        is InvalidModelOutputException, is MalformedBackendResponseException -> "Organizer returned invalid data, so nothing was saved."
        is BackendTimeoutException -> "The Organizer timed out while starting or processing. Your text is still here."
        is BackendUnavailableException, is IOException -> "Cannot reach FastAPI. Check the backend URL and server. Your text is still here."
        else -> "Brain Dump could not be organized. Nothing was saved."
    }
}

object BrainDumpMapper {
    fun map(response: BrainDumpResponse, userId: String): MappedOrganizerItems {
        require(userId.isNotBlank()) { "A signed-in user is required" }
        val unresolved = response.unresolved.mapNotNull { it.trim().ifBlank { null } }.toMutableList()
        val tasks = response.tasks.mapNotNull { item ->
            val title = item.title.trim()
            if (title.isBlank()) {
                unresolved += "A task with an empty title was ignored."
                null
            } else {
                Task(
                    userId = userId,
                    title = title,
                    description = combineMetadata(item.description, "Priority", item.priority),
                    dueAt = item.dueAt?.takeIf { it > 0 }
                )
            }
        }
        val events = response.events.mapNotNull { item ->
            val title = item.title.trim()
            val startAt = item.startAt
            when {
                title.isBlank() -> {
                    unresolved += "An event with an empty title was ignored."
                    null
                }
                startAt == null || startAt <= 0 -> {
                    unresolved += "Event '$title' was not saved because its date/time is unresolved."
                    null
                }
                item.endAt != null && item.endAt < startAt -> {
                    unresolved += "Event '$title' was not saved because its end is before its start."
                    null
                }
                else -> Event(
                    userId = userId,
                    title = title,
                    description = combineMetadata(item.description, "Location", item.location),
                    startAt = startAt,
                    endAt = item.endAt
                )
            }
        }
        val memories = response.memories.mapNotNull { item ->
            val content = item.content.trim()
            if (content.isBlank()) {
                unresolved += "An empty memory was ignored."
                null
            } else {
                Memory(
                    userId = userId,
                    content = content,
                    category = item.category?.trim()?.ifBlank { null } ?: "general"
                )
            }
        }
        return MappedOrganizerItems(tasks, events, memories, unresolved.distinct())
    }

    private fun combineMetadata(description: String?, label: String, value: String?): String {
        val cleanDescription = description?.trim().orEmpty()
        val cleanValue = value?.trim().orEmpty()
        return listOfNotNull(
            cleanDescription.ifBlank { null },
            cleanValue.ifBlank { null }?.let { "$label: $it" }
        ).joinToString("\n")
    }
}

class BrainDumpViewModel(
    private val wellnessRepository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val nestRepository: NestRepository
) : ViewModel() {
    private val requestInProgress = AtomicBoolean(false)
    private val _uiState = MutableStateFlow(BrainDumpState())
    val uiState: StateFlow<BrainDumpState> = _uiState.asStateFlow()

    fun submit(sourceText: String) {
        val clean = sourceText.trim()
        if (clean.isBlank() || !requestInProgress.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _uiState.value = BrainDumpState(isLoading = true)
                val userId = authRepository.currentUserUid
                    ?: error("Sign in before organizing a brain dump")
                val response = nestRepository.organizeBrainDump(clean).getOrThrow()
                check(response.sourceText == clean) { "Organizer returned different source text" }
                val mapped = BrainDumpMapper.map(response, userId)
                val persistence = wellnessRepository.saveOrganizerItems(
                    mapped.tasks,
                    mapped.events,
                    mapped.memories
                )
                _uiState.value = BrainDumpState(
                    response = response,
                    persistence = persistence,
                    unresolved = mapped.unresolved
                )
            } catch (error: Exception) {
                _uiState.value = BrainDumpState(
                    error = BrainDumpErrorMapper.message(error)
                )
            } finally {
                requestInProgress.set(false)
                _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }
}
