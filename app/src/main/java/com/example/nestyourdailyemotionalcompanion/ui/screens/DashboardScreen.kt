package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.repository.AppearanceMode
import com.example.nestyourdailyemotionalcompanion.domain.repository.Availability
import com.example.nestyourdailyemotionalcompanion.ui.components.*
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.*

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
    appearanceMode: AppearanceMode,
    onAppearanceMode: (AppearanceMode) -> Unit,
    onToday: () -> Unit,
    onTasks: () -> Unit,
    onEvents: () -> Unit,
    onMemories: () -> Unit,
    onInsights: () -> Unit,
    onNavigateToConversations: () -> Unit,
    preferredName: String?,
    profilePhotoUri: String?,
    onProfile: () -> Unit
) {
    val records by viewModel.emotionRecords.collectAsStateWithLifecycle()
    val organizer by organizerViewModel.uiState.collectAsStateWithLifecycle()
    val backendUrl by runtimeConfigViewModel.backendUrl.collectAsStateWithLifecycle()
    val health by runtimeConfigViewModel.health.collectAsStateWithLifecycle()
    val stats = remember(records) { WellnessStatisticsCalculator.calculate(records) }
    val backendSuggestion by viewModel.feedSuggestion.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val conversationInsights by viewModel.conversationInsights.collectAsStateWithLifecycle()
    LaunchedEffect(conversations.size) {
        viewModel.refreshNestContext()
        if (conversations.isNotEmpty()) {
            viewModel.refreshNestContext(15_000)
            viewModel.refreshNestContext(45_000)
        }
    }
    var settingsOpen by remember { mutableStateOf(false) }
    val topTask = organizer.dailyPlan.priorityTasks.firstOrNull()
    val nextEvent = organizer.dailyPlan.upcomingEvents.firstOrNull()
    val feedContext = remember(organizer, conversationInsights, stats.summary) {
        FeedContextBuilder.build(organizer.today, organizer.dailyPlan, conversationInsights, stats.summary)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Column {
                    Text("Nest", style = MaterialTheme.typography.headlineSmall)
                    Text("Your daily life companion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } },
                actions = {
                    IconButton(onClick = onToday) { Icon(Icons.Default.NotificationsNone, "Reminders") }
                    IconButton(onClick = onProfile) {
                        ProfileAvatar(profilePhotoUri, 36.dp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            NestBottomBar(NestTab.HOME) { tab ->
                when (tab) {
                    NestTab.HOME -> Unit; NestTab.TALK -> onTalkToAI(); NestTab.NOTEBOOK -> onBrainDump()
                    NestTab.PLAN -> onToday(); NestTab.INSIGHTS -> onInsights()
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            Column {
                val greeting = organizer.dailyPlan.greeting.replace(".", "")
                Text(if (preferredName == null) "$greeting 👋" else "$greeting, $preferredName 👋", style = MaterialTheme.typography.headlineMedium)
                Text("Let's make today feel manageable.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            NestPrimaryCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Text("TODAY", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TodayCount("Task", organizer.today.dueTodayTasks.size + organizer.today.overdueTasks.size)
                    TodayCount("Event", organizer.today.todayEvents.size)
                    TodayCount("Reminder", if (topTask != null || nextEvent != null) 1 else 0)
                }
                topTask?.let {
                    Spacer(Modifier.height(16.dp)); Text("Top priority", style = MaterialTheme.typography.bodySmall)
                    Text(it.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                }
                nextEvent?.let { Text("Next · ${it.title}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.height(16.dp))
                Button(onClick = onToday) { Text("View today") }
            }

            NestPrimaryCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp)); Text("Nest suggests", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(8.dp)); Text(backendSuggestion ?: feedContext.deterministicSuggestion, style = MaterialTheme.typography.bodyLarge)
                if (topTask != null) TextButton(onClick = onTasks, contentPadding = PaddingValues(0.dp)) { Text("Start") }
            }

            Button(onClick = onTalkToAI, Modifier.fillMaxWidth().height(58.dp), shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Default.Mic, null); Spacer(Modifier.width(10.dp)); Text("Talk to Nest")
            }
            TextButton(onClick = onTextChat, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.Default.ChatBubbleOutline, null)
                Spacer(Modifier.width(8.dp))
                Text("Prefer typing? Chat with Nest")
            }

            NestSectionTitle("Quick actions")
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NestActionTile("Notebook", Icons.Default.EditNote, onBrainDump, Modifier.weight(1f))
                    NestActionTile("Tasks", Icons.Default.CheckCircleOutline, onTasks, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NestActionTile("Check-in", Icons.Default.FavoriteBorder, onStartSurvey, Modifier.weight(1f))
                    NestActionTile("Conversations", Icons.AutoMirrored.Filled.Chat, onNavigateToConversations, Modifier.weight(1f))
                }
            }

            NestSectionTitle("Your week", "View insights", onInsights)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Mood", "Stress", "Energy").forEach { name ->
                    val metric = stats.metrics.getValue(name)
                    NestMetricCard(name, metric.displayValue, metric.shortTrend(), Modifier.weight(1f))
                }
            }
            Text("${stats.checkIns} check-ins this week", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (settingsOpen) NestSettingsSheet(
        appearanceMode, onAppearanceMode, backendUrl,
        "Backend ${health.backend.label()} · Companion ${health.companion.label()}",
        runtimeConfigViewModel::refreshHealth, runtimeConfigViewModel::saveUrl,
        viewModel, onLogout = viewModel::logout, onDismiss = { settingsOpen = false }
    )
}

@Composable private fun TodayCount(singular: String, value: Int) {
    Column {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall)
        Text(pluralLabel(value, singular), style = MaterialTheme.typography.bodySmall)
    }
}
internal fun pluralLabel(value: Int, singular: String): String = if (value == 1) singular else "${singular}s"
private fun WellnessMetric.shortTrend() = percentageChange?.let { "${if (it >= 0) "↑" else "↓"}${kotlin.math.abs(it).toInt()}%" } ?: "No trend"
private fun Availability.label() = name.lowercase().replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NestSettingsSheet(
    appearance: AppearanceMode,
    onAppearance: (AppearanceMode) -> Unit,
    backendUrl: String,
    health: String,
    onRefresh: () -> Unit,
    onSaveUrl: (String, (String?) -> Unit) -> Unit,
    viewModel: DashboardViewModel,
    onLogout: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var developerExpanded by remember { mutableStateOf(false) }
    var url by remember(backendUrl) { mutableStateOf(backendUrl) }
    var urlError by remember { mutableStateOf<String?>(null) }
    var exportMenu by remember { mutableStateOf(false) }
    var exportData by remember { mutableStateOf("") }
    var exportType by remember { mutableStateOf("text/csv") }
    val context = LocalContext.current
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(exportType)) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { stream -> stream.write(exportData.toByteArray()) } }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp)); SettingsTitle("Appearance")
            AppearanceMode.entries.forEach { mode ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(appearance == mode, { onAppearance(mode) })
                    Text(if (mode == AppearanceMode.SYSTEM) "Follow system" else mode.name.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
            HorizontalDivider(); SettingsTitle("Notifications")
            StaticSetting("Daily planning reminder", Icons.Default.WbSunny)
            StaticSetting("Task reminders", Icons.Default.CheckCircleOutline)
            StaticSetting("Event reminders", Icons.Default.Event)
            HorizontalDivider(); SettingsTitle("Data & privacy")
            Box {
                NestSettingsRow("Export data", "Save your local wellness history", Icons.Default.Download) { exportMenu = true }
                DropdownMenu(exportMenu, { exportMenu = false }) {
                    DropdownMenuItem({ Text("Export CSV") }, onClick = { exportMenu = false; exportType = "text/csv"; viewModel.getCsvData { exportData = it; createDocument.launch("nest_data.csv") } })
                    DropdownMenuItem({ Text("Export JSON") }, onClick = { exportMenu = false; exportType = "application/json"; viewModel.getJsonData { exportData = it; createDocument.launch("nest_data.json") } })
                }
            }
            HorizontalDivider();
            ListItem(
                headlineContent = { Text("Developer") }, supportingContent = { Text("Local runtime and backend") },
                leadingContent = { Icon(Icons.Default.Code, null) },
                trailingContent = { Icon(if (developerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            )
            TextButton(onClick = { developerExpanded = !developerExpanded }) { Text(if (developerExpanded) "Hide developer settings" else "Open developer settings") }
            if (developerExpanded) {
                Text(health, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Backend URL") }, singleLine = true)
                urlError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row { TextButton(onClick = onRefresh) { Text("Check status") }; TextButton(onClick = { onSaveUrl(url) { urlError = it } }) { Text("Save URL") } }
            }
            HorizontalDivider(); SettingsTitle("Account")
            NestSettingsRow("Logout", null, Icons.AutoMirrored.Filled.Logout, onLogout)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable private fun SettingsTitle(value: String) { Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)) }
@Composable private fun StaticSetting(label: String, icon: ImageVector) { ListItem(headlineContent = { Text(label) }, leadingContent = { Icon(icon, null) }, trailingContent = { Switch(true, {}, enabled = false) }) }
