package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.ui.components.*
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: OrganizerViewModel,
    onBack: () -> Unit,
    onTab: (NestTab) -> Unit,
    nestSuggestion: String? = null,
    onTasks: () -> Unit,
    onEvents: () -> Unit,
    onMemories: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = state.today
    var menuExpanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var addMenuOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var creatingTask by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var creatingEvent by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Plan") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, "Plan options") }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Tasks") }, onClick = { menuExpanded = false; onTasks() })
                        DropdownMenuItem(text = { Text("Events") }, onClick = { menuExpanded = false; onEvents() })
                        DropdownMenuItem(text = { Text("Memories") }, onClick = { menuExpanded = false; onMemories() })
                    }
                }
            )
        },
        bottomBar = { NestBottomBar(NestTab.PLAN, onTab) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text(state.dailyPlan.greeting, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                NestPrimaryCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Nest suggests", style = MaterialTheme.typography.labelLarge)
                    Text(nestSuggestion ?: state.dailyPlan.suggestion)
                }
            }
            item {
                Button(onClick = { addMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add to plan")
                }
            }
            if (today.overdueTasks.isEmpty() && today.dueTodayTasks.isEmpty() && today.todayEvents.isEmpty() && today.upcomingTasks.isEmpty() && today.upcomingEvents.isEmpty()) item {
                NestEmptyState("Your day is clear", "Add a task or capture a thought in Notebook.")
            }
            if (today.overdueTasks.isNotEmpty()) {
                item { NestSectionTitle("Overdue") }
                items(today.overdueTasks.size) { TaskPlanRow(today.overdueTasks[it], viewModel, true) }
            }
            if (today.dueTodayTasks.isNotEmpty() || today.todayEvents.isNotEmpty()) {
                item { NestSectionTitle("Today") }
                items(today.dueTodayTasks.size) { TaskPlanRow(today.dueTodayTasks[it], viewModel, false) }
                items(today.todayEvents.size) { index ->
                    val event = today.todayEvents[index]
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Event, null, tint = MaterialTheme.colorScheme.tertiary); Spacer(Modifier.width(12.dp))
                            Column { Text(event.title, style = MaterialTheme.typography.titleMedium); Text(formatOrganizerDateTime(event.startAt), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
            if (today.upcomingTasks.isNotEmpty() || today.upcomingEvents.isNotEmpty()) {
                item { NestSectionTitle("Upcoming") }
                items(today.upcomingTasks.size) { TaskPlanRow(today.upcomingTasks[it], viewModel, false) }
                items(today.upcomingEvents.size) { index ->
                    val event = today.upcomingEvents[index]
                    ListItem(headlineContent = { Text(event.title) }, supportingContent = { Text(formatOrganizerDateTime(event.startAt)) }, leadingContent = { Icon(Icons.Default.Event, null) })
                }
            }
        }
    }

    if (addMenuOpen) {
        AlertDialog(
            onDismissRequest = { addMenuOpen = false },
            title = { Text("Add to plan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ListItem(
                        headlineContent = { Text("Add task") },
                        modifier = Modifier.clickable { addMenuOpen = false; creatingTask = true }
                    )
                    ListItem(
                        headlineContent = { Text("Add event") },
                        modifier = Modifier.clickable { addMenuOpen = false; creatingEvent = true }
                    )
                    ListItem(
                        headlineContent = { Text("Add reminder") },
                        supportingContent = { Text("Create a dated task reminder") },
                        modifier = Modifier.clickable { addMenuOpen = false; creatingTask = true }
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addMenuOpen = false }) { Text("Cancel") } }
        )
    }
    if (creatingTask) {
        TaskEditor(null, viewModel::newTask, { creatingTask = false }) { task ->
            viewModel.saveTask(task)
            creatingTask = false
        }
    }
    if (creatingEvent) {
        EventEditor(null, viewModel::newEvent, { creatingEvent = false }) { event ->
            viewModel.saveEvent(event)
            creatingEvent = false
        }
    }
}

@Composable private fun TaskPlanRow(task: Task, viewModel: OrganizerViewModel, overdue: Boolean) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(task.isCompleted, { viewModel.toggleTask(task) })
            Column(Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.titleMedium)
                Text(task.dueAt?.let { "${if (overdue) "Overdue · " else ""}${formatOrganizerDateTime(it, includeTime = hasMeaningfulTime(it))}" } ?: "No due date", style = MaterialTheme.typography.bodySmall, color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
