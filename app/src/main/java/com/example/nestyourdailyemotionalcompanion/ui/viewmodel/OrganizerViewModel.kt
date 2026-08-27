package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class OrganizerState(
    val tasks: List<Task> = emptyList(),
    val events: List<Event> = emptyList(),
    val memories: List<Memory> = emptyList(),
    val today: TodayItems = TodayItems(),
    val dailyPlan: DailyPlan = DailyPlan()
)

@OptIn(ExperimentalCoroutinesApi::class)
class OrganizerViewModel(
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {
    private val tasks = authRepository.authState.flatMapLatest { userId ->
        userId?.let(repository::getAllTasks) ?: flowOf(emptyList())
    }
    private val events = authRepository.authState.flatMapLatest { userId ->
        userId?.let(repository::getAllEvents) ?: flowOf(emptyList())
    }
    private val memories = authRepository.authState.flatMapLatest { userId ->
        userId?.let(repository::getAllMemories) ?: flowOf(emptyList())
    }

    val uiState = combine(tasks, events, memories) { taskList, eventList, memoryList ->
        val todayItems = OrganizerDateLogic.derive(taskList, eventList, clock)
        OrganizerState(
            tasks = taskList,
            events = eventList,
            memories = memoryList,
            today = todayItems,
            dailyPlan = DailyPlanLogic.derive(taskList, todayItems, clock)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OrganizerState())

    fun saveTask(task: Task) = mutate {
        if (task.id == 0L) repository.saveTask(task) else repository.updateTask(task)
    }

    fun toggleTask(task: Task) = mutate {
        repository.updateTask(task.copy(isCompleted = !task.isCompleted))
    }

    fun deleteTask(task: Task) = mutate { repository.deleteTask(task) }

    fun saveEvent(event: Event) = mutate {
        if (event.id == 0L) repository.saveEvent(event) else repository.updateEvent(event)
    }

    fun deleteEvent(event: Event) = mutate { repository.deleteEvent(event) }

    fun saveMemory(memory: Memory) = mutate {
        if (memory.id == 0L) repository.saveMemory(memory) else repository.updateMemory(memory)
    }

    fun deleteMemory(memory: Memory) = mutate { repository.deleteMemory(memory) }

    fun newTask(title: String, description: String, dueAt: Long?): Task? =
        currentUser()?.let { Task(userId = it, title = title.trim(), description = description.trim(), dueAt = dueAt) }

    fun newEvent(title: String, description: String, startAt: Long, endAt: Long?): Event? =
        currentUser()?.let { Event(userId = it, title = title.trim(), description = description.trim(), startAt = startAt, endAt = endAt) }

    fun newMemory(content: String, category: String): Memory? =
        currentUser()?.let { Memory(userId = it, content = content.trim(), category = category.trim().ifBlank { "general" }) }

    private fun currentUser() = authRepository.currentUserUid
    private fun mutate(block: suspend () -> Unit) { viewModelScope.launch { block() } }
}
