package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(viewModel: OrganizerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Task?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Task?>(null) }
    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = { Text("Tasks") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Add task") } }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.tasks.isEmpty()) item { Text("No tasks yet. Brain Dump or add one manually.") }
            items(state.tasks, key = { it.id }) { task ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Row { Checkbox(task.isCompleted, { viewModel.toggleTask(task) }); Column {
                        Text(task.title, style = MaterialTheme.typography.titleMedium)
                        if (task.description.isNotBlank()) Text(task.description)
                        Text(task.dueAt?.let { "Due ${formatOrganizerTime(it)}" } ?: "No due date")
                    } }
                    OrganizerActions({ editing = task }, { pendingDelete = task })
                } }
            }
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
private fun TaskEditor(existing: Task?, create: (String, String, Long?) -> Task?, dismiss: () -> Unit, save: (Task) -> Unit) {
    var values by remember(existing) { mutableStateOf(listOf(existing?.title.orEmpty(), existing?.description.orEmpty(), formatOrganizerTime(existing?.dueAt))) }
    var error by remember { mutableStateOf<String?>(null) }
    OrganizerDialog("${if (existing == null) "New" else "Edit"} task", listOf("Title" to values[0], "Description" to values[1], "Due (yyyy-MM-dd HH:mm, optional)" to values[2]), error,
        { i, v -> values = values.toMutableList().also { it[i] = v } }, {
            val due = parseOrganizerTime(values[2])
            when { values[0].isBlank() -> error = "Title is required"; values[2].isNotBlank() && due == null -> error = "Use yyyy-MM-dd HH:mm in device time"; existing != null -> save(existing.copy(title = values[0].trim(), description = values[1].trim(), dueAt = due)); else -> create(values[0], values[1], due)?.let(save) ?: run { error = "Sign in to create a task" } }
        }, dismiss)
}
