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
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(viewModel: OrganizerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Event?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Event?>(null) }
    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = { Text("Events") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Add event") } }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.events.isEmpty()) item { Text("No events yet.") }
            items(state.events, key = { it.id }) { event ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Text(event.title, style = MaterialTheme.typography.titleMedium)
                    if (event.description.isNotBlank()) Text(event.description)
                    Text("Starts ${formatOrganizerTime(event.startAt)}")
                    event.endAt?.let { Text("Ends ${formatOrganizerTime(it)}") }
                    OrganizerActions({ editing = event }, { pendingDelete = event })
                } }
            }
        }
    }
    if (creating || editing != null) EventEditor(editing, viewModel::newEvent, { creating = false; editing = null }) {
        viewModel.saveEvent(it); creating = false; editing = null
    }
    pendingDelete?.let { event ->
        ConfirmOrganizerDelete("event", { viewModel.deleteEvent(event); pendingDelete = null }, { pendingDelete = null })
    }
}

@Composable
private fun EventEditor(existing: Event?, create: (String, String, Long, Long?) -> Event?, dismiss: () -> Unit, save: (Event) -> Unit) {
    var values by remember(existing) { mutableStateOf(listOf(existing?.title.orEmpty(), existing?.description.orEmpty(), formatOrganizerTime(existing?.startAt), formatOrganizerTime(existing?.endAt))) }
    var error by remember { mutableStateOf<String?>(null) }
    OrganizerDialog("${if (existing == null) "New" else "Edit"} event", listOf("Title" to values[0], "Description" to values[1], "Start (yyyy-MM-dd HH:mm)" to values[2], "End (optional)" to values[3]), error,
        { i, v -> values = values.toMutableList().also { it[i] = v } }, {
            val start = parseOrganizerTime(values[2]); val end = parseOrganizerTime(values[3])
            when { values[0].isBlank() -> error = "Title is required"; start == null -> error = "A valid start is required"; values[3].isNotBlank() && end == null -> error = "Use yyyy-MM-dd HH:mm in device time"; end != null && end < start -> error = "End cannot be before start"; existing != null -> save(existing.copy(title = values[0].trim(), description = values[1].trim(), startAt = start, endAt = end)); else -> create(values[0], values[1], start, end)?.let(save) ?: run { error = "Sign in to create an event" } }
        }, dismiss)
}
