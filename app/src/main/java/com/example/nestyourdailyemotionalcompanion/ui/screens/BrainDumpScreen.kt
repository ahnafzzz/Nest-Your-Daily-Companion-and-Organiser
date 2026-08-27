package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.BrainDumpViewModel
import com.example.nestyourdailyemotionalcompanion.ui.components.NestSectionTitle
import com.example.nestyourdailyemotionalcompanion.ui.components.NestBottomBar
import com.example.nestyourdailyemotionalcompanion.ui.components.NestTab

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrainDumpScreen(viewModel: BrainDumpViewModel, onBack: () -> Unit, onTab: (NestTab) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Notebook") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = { NestBottomBar(NestTab.NOTEBOOK, onTab) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("What's on your mind?", style = MaterialTheme.typography.headlineSmall)
            Text("Write freely. Nest can help organize what matters.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().height(220.dp),
                placeholder = { Text("A thought, plan, reminder, or something you need to do…") },
                enabled = !state.isLoading
            )
            Button(
                onClick = { viewModel.submit(input) },
                modifier = Modifier.fillMaxWidth(),
                enabled = input.isNotBlank() && !state.isLoading
            ) {
                if (state.isLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.height(20.dp))
                        Spacer(Modifier.padding(4.dp))
                        Text("Organizing…")
                    }
                } else {
                    Text("Organize")
                }
            }
            Text("Try writing about", style = MaterialTheme.typography.labelLarge)
            listOf("Something I need to remember", "Things I need to do", "What's on my mind").forEach { prompt ->
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                    Text("• $prompt", Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            state.persistence?.let { saved ->
                NestSectionTitle("Recent result")
                Text("Saved locally", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${saved.tasksInserted} tasks, ${saved.eventsInserted} events, ${saved.memoriesInserted} memories added.")
                val extracted = state.response
                if (extracted != null) {
                    if (extracted.tasks.isNotEmpty()) {
                        Text("Tasks", fontWeight = FontWeight.Bold)
                        extracted.tasks.forEach { Text("• ${it.title}") }
                    }
                    if (extracted.events.isNotEmpty()) {
                        Text("Events", fontWeight = FontWeight.Bold)
                        extracted.events.forEach { Text("• ${it.title}") }
                    }
                    if (extracted.memories.isNotEmpty()) {
                        Text("Notes", fontWeight = FontWeight.Bold)
                        extracted.memories.forEach { Text("• ${it.content}") }
                    }
                }
            }
            if (state.unresolved.isNotEmpty()) {
                Text("Needs clarification", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                state.unresolved.forEach { Text("• $it") }
            }
        }
    }
}
