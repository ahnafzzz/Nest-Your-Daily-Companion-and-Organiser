package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel
import com.example.nestyourdailyemotionalcompanion.ui.components.NestEmptyState
import com.example.nestyourdailyemotionalcompanion.ui.components.NestSectionTitle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(viewModel: OrganizerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Task?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Task?>(null) }
    val today = LocalDate.now()
    fun Task.dueDate() = dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    fun Task.isToday() = dueDate() == today
    val dueToday = state.tasks.filter { !it.isCompleted && it.isToday() }
    val overdue = state.tasks.filter { !it.isCompleted && it.dueDate()?.isBefore(today) == true }
    val upcoming = state.tasks.filter { !it.isCompleted && !it.isToday() && it !in overdue }
    val completed = state.tasks.filter { it.isCompleted }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CenterAlignedTopAppBar(title = { Text("Tasks") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Add task") } }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.tasks.isEmpty()) item { NestEmptyState("No tasks yet", "Add one here or capture it in Notebook.") }
            if (overdue.isNotEmpty()) { item { NestSectionTitle("Overdue") }; items(overdue, key = { it.id }) { task -> TaskCard(task, viewModel, { editing = task }, { pendingDelete = task }) } }
            if (dueToday.isNotEmpty()) { item { NestSectionTitle("Today") }; items(dueToday, key = { it.id }) { task -> TaskCard(task, viewModel, { editing = task }, { pendingDelete = task }) } }
            if (upcoming.isNotEmpty()) { item { NestSectionTitle("Upcoming") }; items(upcoming, key = { it.id }) { task -> TaskCard(task, viewModel, { editing = task }, { pendingDelete = task }) } }
            if (completed.isNotEmpty()) { item { NestSectionTitle("Completed") }; items(completed, key = { it.id }) { task -> TaskCard(task, viewModel, { editing = task }, { pendingDelete = task }) } }
        }
    }
    if (creating || editing != null) TaskEditor(editing, viewModel::newTask, { creating = false; editing = null }) { task ->
        viewModel.saveTask(task); creating = false; editing = null
    }
    pendingDelete?.let { task ->
        ConfirmOrganizerDelete("task", { viewModel.deleteTask(task); pendingDelete = null }, { pendingDelete = null })
    }
}

@Composable
private fun TaskCard(task: Task, viewModel: OrganizerViewModel, onEdit: () -> Unit, onDelete: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(task.isCompleted, { viewModel.toggleTask(task) })
                Column(Modifier.weight(1f)) {
                    Text(task.title, style = MaterialTheme.typography.titleMedium)
                    if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodyMedium)
                    Text(task.dueAt?.let { "Due ${formatOrganizerDateTime(it, includeTime = hasMeaningfulTime(it))}" } ?: "No due date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OrganizerActions(onEdit, onDelete)
        }
    }
}

@Composable
internal fun TaskEditor(existing: Task?, create: (String, String, Long?) -> Task?, dismiss: () -> Unit, save: (Task) -> Unit) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }
    var dueAt by remember(existing) { mutableStateOf(existing?.dueAt) }
    var hasTime by remember(existing) { mutableStateOf(existing?.dueAt?.let(::hasMeaningfulTime) == true) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("${if (existing == null) "New" else "Edit"} task") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OrganizerDateTimeField("Due date", dueAt, hasTime, { value, time -> dueAt = value; hasTime = time })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = {
            when {
                title.isBlank() -> error = "Title is required"
                existing != null -> save(existing.copy(title = title.trim(), description = description.trim(), dueAt = dueAt))
                else -> create(title, description, dueAt)?.let(save) ?: run { error = "Sign in to create a task" }
            }
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}

internal fun hasMeaningfulTime(value: Long): Boolean =
    Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()).toLocalTime() != java.time.LocalTime.MIDNIGHT
