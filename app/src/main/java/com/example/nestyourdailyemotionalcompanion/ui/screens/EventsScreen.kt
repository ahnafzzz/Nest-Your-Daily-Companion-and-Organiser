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
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CenterAlignedTopAppBar(title = { Text("Events") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Add event") } }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.events.isEmpty()) item { Text("No events yet.") }
            items(state.events, key = { it.id }) { event ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Text(event.title, style = MaterialTheme.typography.titleMedium)
                    if (event.description.isNotBlank()) Text(event.description)
                    Text("Starts ${formatOrganizerDateTime(event.startAt)}")
                    event.endAt?.let { Text("Ends ${formatOrganizerDateTime(it)}") }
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
internal fun EventEditor(existing: Event?, create: (String, String, Long, Long?) -> Event?, dismiss: () -> Unit, save: (Event) -> Unit) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }
    var startAt by remember(existing) { mutableStateOf(existing?.startAt) }
    var startHasTime by remember(existing) { mutableStateOf(existing != null) }
    var endAt by remember(existing) { mutableStateOf(existing?.endAt) }
    var endHasTime by remember(existing) { mutableStateOf(existing?.endAt != null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("${if (existing == null) "New" else "Edit"} event") },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OrganizerDateTimeField("Start", startAt, startHasTime, { value, time -> startAt = value; startHasTime = time }, allowClear = false)
                OrganizerDateTimeField("End (optional)", endAt, endHasTime, { value, time -> endAt = value; endHasTime = time })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = {
            val start = startAt
            when {
                title.isBlank() -> error = "Title is required"
                start == null || !startHasTime -> error = "Select a start date and time"
                endAt != null && !endHasTime -> error = "Select an end time or clear the end date"
                endAt != null && endAt!! < start -> error = "End cannot be before start"
                existing != null -> save(existing.copy(title = title.trim(), description = description.trim(), startAt = start, endAt = endAt))
                else -> create(title, description, start, endAt)?.let(save) ?: run { error = "Sign in to create an event" }
            }
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}
