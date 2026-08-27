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
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen(viewModel: OrganizerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Memory?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Memory?>(null) }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { CenterAlignedTopAppBar(title = { Text("Memories") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Add memory") } }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.memories.isEmpty()) item { Text("No memories yet.") }
            items(state.memories, key = { it.id }) { memory ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    Text(memory.content, style = MaterialTheme.typography.bodyLarge)
                    Text(memory.category, color = MaterialTheme.colorScheme.secondary)
                    OrganizerActions({ editing = memory }, { pendingDelete = memory })
                } }
            }
        }
    }
    if (creating || editing != null) MemoryEditor(editing, viewModel::newMemory, { creating = false; editing = null }) {
        viewModel.saveMemory(it); creating = false; editing = null
    }
    pendingDelete?.let { memory ->
        ConfirmOrganizerDelete("memory", { viewModel.deleteMemory(memory); pendingDelete = null }, { pendingDelete = null })
    }
}

@Composable
private fun MemoryEditor(existing: Memory?, create: (String, String) -> Memory?, dismiss: () -> Unit, save: (Memory) -> Unit) {
    var values by remember(existing) { mutableStateOf(listOf(existing?.content.orEmpty(), existing?.category ?: "general")) }
    var error by remember { mutableStateOf<String?>(null) }
    OrganizerDialog("${if (existing == null) "New" else "Edit"} memory", listOf("Memory" to values[0], "Category" to values[1]), error,
        { i, v -> values = values.toMutableList().also { it[i] = v } }, {
            when { values[0].isBlank() -> error = "Memory text is required"; existing != null -> save(existing.copy(content = values[0].trim(), category = values[1].trim().ifBlank { "general" })); else -> create(values[0], values[1])?.let(save) ?: run { error = "Sign in to create a memory" } }
        }, dismiss)
}
