package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(viewModel: OrganizerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = state.today
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("Today") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (today.overdueTasks.isEmpty() && today.dueTodayTasks.isEmpty() && today.todayEvents.isEmpty() && today.upcomingTasks.isEmpty() && today.upcomingEvents.isEmpty()) item { Text("Nothing scheduled. Your day is clear.") }
            if (today.overdueTasks.isNotEmpty()) { item { Text("Overdue", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error) }; items(today.overdueTasks.size) { i -> TaskTodayRow(today.overdueTasks[i], viewModel) } }
            if (today.dueTodayTasks.isNotEmpty()) { item { Text("Due today", style = MaterialTheme.typography.titleLarge) }; items(today.dueTodayTasks.size) { i -> TaskTodayRow(today.dueTodayTasks[i], viewModel) } }
            if (today.todayEvents.isNotEmpty()) { item { Text("Today's events", style = MaterialTheme.typography.titleLarge) }; items(today.todayEvents.size) { i -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text(today.todayEvents[i].title); Text(formatOrganizerTime(today.todayEvents[i].startAt)) } } } }
            if (today.upcomingTasks.isNotEmpty() || today.upcomingEvents.isNotEmpty()) item { Text("Coming up", style = MaterialTheme.typography.titleLarge) }
            items(today.upcomingTasks.size) { i -> Text("Task: ${today.upcomingTasks[i].title} — ${formatOrganizerTime(today.upcomingTasks[i].dueAt)}") }
            items(today.upcomingEvents.size) { i -> Text("Event: ${today.upcomingEvents[i].title} — ${formatOrganizerTime(today.upcomingEvents[i].startAt)}") }
        }
    }
}

@Composable
private fun TaskTodayRow(task: com.example.nestyourdailyemotionalcompanion.data.local.entity.Task, viewModel: OrganizerViewModel) {
    Card(Modifier.fillMaxWidth()) { Row(Modifier.padding(10.dp)) { Checkbox(task.isCompleted, { viewModel.toggleTask(task) }); Column { Text(task.title); task.dueAt?.let { Text(formatOrganizerTime(it)) } } } }
}
