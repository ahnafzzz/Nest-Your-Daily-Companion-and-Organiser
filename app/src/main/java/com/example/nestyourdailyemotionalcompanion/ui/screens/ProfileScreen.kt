package com.example.nestyourdailyemotionalcompanion.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.repository.AppearanceMode
import com.example.nestyourdailyemotionalcompanion.domain.repository.Availability
import com.example.nestyourdailyemotionalcompanion.ui.components.NestPrimaryCard
import com.example.nestyourdailyemotionalcompanion.ui.components.NestSectionTitle
import com.example.nestyourdailyemotionalcompanion.ui.components.ProfileAvatar
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.*
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    profileViewModel: ProfileViewModel,
    dashboardViewModel: DashboardViewModel,
    runtimeViewModel: RuntimeConfigViewModel,
    appearanceMode: AppearanceMode,
    onAppearanceMode: (AppearanceMode) -> Unit,
    onBack: () -> Unit
) {
    val profile by profileViewModel.state.collectAsStateWithLifecycle()
    val backendUrl by runtimeViewModel.backendUrl.collectAsStateWithLifecycle()
    val health by runtimeViewModel.health.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<ProfileEditor?>(null) }
    var draftText by remember { mutableStateOf("") }
    var developerExpanded by rememberSaveable { mutableStateOf(false) }
    var editedUrl by remember(backendUrl) { mutableStateOf(backendUrl) }
    var urlError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var exportData by remember { mutableStateOf("") }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            profileViewModel.updatePhoto(it.toString())
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> out.write(exportData.toByteArray()) } }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Profile") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        ProfileAvatar(profile.photoUri, 92.dp)
                        Surface(
                            modifier = Modifier.align(Alignment.BottomEnd),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = "Change profile picture",
                                modifier = Modifier.padding(7.dp).size(18.dp),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(profile.effectiveName ?: profile.accountDisplayName ?: "Nest member", style = MaterialTheme.typography.titleLarge)
                    profile.email?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    profile.joinedAt?.let {
                        Text("Member since ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { photoPicker.launch(arrayOf("image/*")) }) {
                            Text(if (profile.photoUri == null) "Add photo" else "Change photo")
                        }
                        if (profile.photoUri != null) {
                            TextButton(onClick = { profileViewModel.updatePhoto(null) }) { Text("Remove") }
                        }
                    }
                }
            }
            item { NestSectionTitle("Profile") }
            item {
                ProfileValueRow(
                    title = "Name",
                    value = profile.preferredName.ifBlank { profile.accountDisplayName ?: "Not set" },
                    action = "Edit"
                ) { draftText = profile.preferredName; editor = ProfileEditor.NAME }
            }
            item {
                ProfileValueRow(
                    title = "Personal goals",
                    value = profile.goals.ifBlank { "No goals added" },
                    action = "Edit"
                ) { draftText = profile.goals; editor = ProfileEditor.GOALS }
            }
            item { NestSectionTitle("Preferences") }
            item {
                NestPrimaryCard {
                    Text("Appearance", fontWeight = FontWeight.SemiBold)
                    AppearanceMode.entries.forEach { mode ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = appearanceMode == mode, onClick = { onAppearanceMode(mode) })
                            Text(if (mode == AppearanceMode.SYSTEM) "Follow system" else mode.name.lowercase().replaceFirstChar(Char::uppercase))
                        }
                    }
                }
            }
            item {
                ProfileValueRow(
                    title = "Daily planning time",
                    value = formatProfileTime(profile.planningTime),
                    action = "Change"
                ) { editor = ProfileEditor.TIME }
            }
            item {
                NestPrimaryCard {
                    Text("Notifications", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("Daily planning reminder", style = MaterialTheme.typography.bodyLarge)
                    Text("Task and event reminders use local Android notifications.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (profile.saved) item { Text("Saved", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
            item { NestSectionTitle("Data & privacy") }
            item {
                OutlinedButton(
                    onClick = {
                        dashboardViewModel.getCsvData { csv -> exportData = csv; export.launch("nest-export.csv") }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Export local data") }
            }
            item {
                ListItem(
                    headlineContent = { Text("Developer") },
                    supportingContent = { Text("Local runtime status") },
                    leadingContent = { Icon(Icons.Default.DeveloperMode, null) },
                    trailingContent = { Icon(if (developerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background)
                )
                TextButton(onClick = { developerExpanded = !developerExpanded }) {
                    Text(if (developerExpanded) "Hide developer settings" else "Open developer settings")
                }
            }
            if (developerExpanded) item {
                NestPrimaryCard {
                    Text("Backend ${health.backend.label()} · Companion ${health.companion.label()}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(editedUrl, { editedUrl = it }, label = { Text("Backend URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    urlError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = runtimeViewModel::refreshHealth) { Text("Check status") }
                        TextButton(onClick = { runtimeViewModel.saveUrl(editedUrl) { urlError = it } }) { Text("Save URL") }
                    }
                }
            }
            item { NestSectionTitle("Account") }
            item {
                OutlinedButton(onClick = dashboardViewModel::logout, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null); Spacer(Modifier.width(8.dp)); Text("Logout")
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    fun closeEditor() {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        editor = null
    }
    when (editor) {
        ProfileEditor.NAME, ProfileEditor.GOALS -> {
            val editingName = editor == ProfileEditor.NAME
            val original = if (editingName) profile.preferredName else profile.goals
            AlertDialog(
                onDismissRequest = ::closeEditor,
                title = { Text(if (editingName) "Edit name" else "Edit personal goals") },
                text = {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it.take(if (editingName) 60 else 2_000) },
                        label = { Text(if (editingName) "Preferred name" else "Personal goals") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = editingName,
                        minLines = if (editingName) 1 else 3,
                        maxLines = if (editingName) 1 else 6
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = draftText.trim() != original.trim(),
                        onClick = {
                            if (editingName) profileViewModel.save(draftText.trim(), profile.goals, profile.planningTime)
                            else profileViewModel.save(profile.preferredName, draftText.trim(), profile.planningTime)
                            closeEditor()
                        }
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = ::closeEditor) { Text("Cancel") } }
            )
        }
        ProfileEditor.TIME -> {
            val parts = profile.planningTime.split(':').mapNotNull(String::toIntOrNull)
            val picker = rememberTimePickerState(
                initialHour = parts.getOrElse(0) { 9 }.coerceIn(0, 23),
                initialMinute = parts.getOrElse(1) { 0 }.coerceIn(0, 59)
            )
            AlertDialog(
                onDismissRequest = ::closeEditor,
                title = { Text("Daily planning time") },
                text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(picker) } },
                confirmButton = {
                    val selectedTime = "%02d:%02d".format(picker.hour, picker.minute)
                    TextButton(enabled = selectedTime != profile.planningTime, onClick = {
                        profileViewModel.save(profile.preferredName, profile.goals, selectedTime)
                        closeEditor()
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = ::closeEditor) { Text("Cancel") } }
            )
        }
        null -> Unit
    }
}

private enum class ProfileEditor { NAME, GOALS, TIME }

@Composable
private fun ProfileValueRow(title: String, value: String, action: String, onEdit: () -> Unit) {
    NestPrimaryCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 4)
            }
            TextButton(onClick = onEdit) { Text(action) }
        }
    }
}

internal fun formatProfileTime(value: String): String {
    val parts = value.split(':').mapNotNull(String::toIntOrNull)
    if (parts.size != 2) return value
    val hour = parts[0]
    val minute = parts[1]
    val displayHour = when (hour % 12) { 0 -> 12; else -> hour % 12 }
    return "%d:%02d %s".format(displayHour, minute, if (hour < 12) "AM" else "PM")
}

private fun Availability.label() = name.lowercase().replaceFirstChar(Char::uppercase)
