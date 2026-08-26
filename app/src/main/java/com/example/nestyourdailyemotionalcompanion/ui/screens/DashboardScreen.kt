package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.DashboardViewModel
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerViewModel
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.RuntimeConfigViewModel
import com.example.nestyourdailyemotionalcompanion.domain.repository.Availability

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onStartSurvey: () -> Unit,
    onTalkToAI: () -> Unit,
    onTextChat: () -> Unit,
    onBrainDump: () -> Unit,
    organizerViewModel: OrganizerViewModel,
    runtimeConfigViewModel: RuntimeConfigViewModel,
    onToday: () -> Unit,
    onTasks: () -> Unit,
    onEvents: () -> Unit,
    onMemories: () -> Unit,
    onNavigateToConversations: () -> Unit
) {
    val records by viewModel.emotionRecords.collectAsStateWithLifecycle()
    val organizer by organizerViewModel.uiState.collectAsStateWithLifecycle()
    val backendUrl by runtimeConfigViewModel.backendUrl.collectAsStateWithLifecycle()
    val health by runtimeConfigViewModel.health.collectAsStateWithLifecycle()
    var showBackendSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current
    
    var exportData by remember { mutableStateOf("") }
    var exportType by remember { mutableStateOf("text/csv") }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(exportType)
    ) { uri ->
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { outputStream ->
                outputStream.write(exportData.toByteArray())
            }
        }
    }

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text("Your Wellness Nest", fontWeight = FontWeight.Bold) },
                actions = {
                    var showExportMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { showExportMenu = true }) {
                            Icon(Icons.Default.Download, contentDescription = "Export Data")
                        }
                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Export CSV") },
                                onClick = {
                                    showExportMenu = false
                                    exportType = "text/csv"
                                    viewModel.getCsvData { 
                                        exportData = it
                                        createDocumentLauncher.launch("nest_data.csv")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export JSON") },
                                onClick = {
                                    showExportMenu = false
                                    exportType = "application/json"
                                    viewModel.getJsonData { 
                                        exportData = it
                                        createDocumentLauncher.launch("nest_data.json")
                                    }
                                }
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.logout() }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Text(
                "Welcome home. Here's how you've been doing.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.secondary
            )

            Card(onClick = onToday, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Today", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${organizer.today.dueTodayTasks.size} due · ${organizer.today.overdueTasks.size} overdue · ${organizer.today.todayEvents.size} events")
                }
            }

            Card(onClick = { showBackendSettings = true }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Local AI runtime", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Backend: ${health.backend.label()}")
                    if (health.backend == Availability.AVAILABLE) {
                        Text("Companion: ${health.companion.label()} · Organizer: ${health.organizer.label()}")
                    }
                    Text(backendUrl, style = MaterialTheme.typography.bodySmall)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Mood Trends", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(16.dp))
                    if (records.isNotEmpty()) {
                        WellnessLineChart(
                            data = records.take(7).reversed().map { it.mood },
                            label = "Last 7 entries",
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text("No data yet. Start your first check-in!", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Stress Levels", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(16.dp))
                    if (records.isNotEmpty()) {
                        WellnessLineChart(
                            data = records.take(7).reversed().map { it.stress },
                            label = "Last 7 entries",
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text("No data yet.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Button(
                    onClick = onStartSurvey,
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = MaterialTheme.shapes.large
                ) {
                    Text("Quick Survey", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onTalkToAI,
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = MaterialTheme.shapes.large
                ) {
                    Text("Chat with AI", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = onTextChat,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.large
            ) {
                Text("Text with Nest", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onBrainDump,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.large
            ) {
                Text("Brain Dump", fontWeight = FontWeight.Bold)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTasks, modifier = Modifier.weight(1f)) { Text("Tasks") }
                OutlinedButton(onClick = onEvents, modifier = Modifier.weight(1f)) { Text("Events") }
                OutlinedButton(onClick = onMemories, modifier = Modifier.weight(1f)) { Text("Memories") }
            }

            Button(
                onClick = onNavigateToConversations,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Text("Conversations", fontWeight = FontWeight.Bold)
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
    if (showBackendSettings) BackendSettingsDialog(
        initialUrl = backendUrl,
        healthText = "Backend ${health.backend.label()}, Companion ${health.companion.label()}, Organizer ${health.organizer.label()}",
        onRefresh = runtimeConfigViewModel::refreshHealth,
        onSave = runtimeConfigViewModel::saveUrl,
        onDismiss = { showBackendSettings = false }
    )
}

private fun Availability.label() = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
private fun BackendSettingsDialog(
    initialUrl: String,
    healthText: String,
    onRefresh: () -> Unit,
    onSave: (String, (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialUrl) { mutableStateOf(initialUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backend connection") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(healthText)
            OutlinedTextField(value, { value = it }, label = { Text("Backend URL") }, singleLine = true)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = onRefresh) { Text("Check now") }
        } },
        confirmButton = { Button(onClick = { onSave(value) { issue -> error = issue; if (issue == null) onDismiss() } }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
