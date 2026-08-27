package com.example.nestyourdailyemotionalcompanion.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Conversation
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationMessage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationRole
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationType
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.DashboardViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.nestyourdailyemotionalcompanion.ui.components.NestEmptyState
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionCandidateDto
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    viewModel: DashboardViewModel,
    onBack: () -> Unit
) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val messages by viewModel.selectedConversationMessages.collectAsStateWithLifecycle()
    val candidates by viewModel.pendingCandidates.collectAsStateWithLifecycle()
    val candidateStatus by viewModel.candidateStatus.collectAsStateWithLifecycle()
    var selectedId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }
    val selected = conversations.firstOrNull { it.id == selectedId }

    fun closeDetailOrScreen() {
        if (selectedId != null) {
            selectedId = null
            viewModel.selectConversation(null)
        } else {
            onBack()
        }
    }

    BackHandler(enabled = selectedId != null) {
        closeDetailOrScreen()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (selected == null) "Conversations" else "Chat Details") },
                navigationIcon = {
                    IconButton(onClick = ::closeDetailOrScreen) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (selected == null) {
                ConversationList(
                    conversations = conversations,
                    onSelect = {
                        selectedId = it.id
                        viewModel.selectConversation(it.id)
                    },
                    onDelete = { pendingDelete = it }
                )
            } else {
                ConversationDetail(
                    conversation = selected,
                    messages = messages,
                    candidates = candidates,
                    candidateStatus = candidateStatus,
                    onApprove = viewModel::approveCandidates,
                    onApproveEvent = viewModel::approveEventCandidate,
                    onDismiss = viewModel::dismissCandidates,
                    onReanalyze = { viewModel.reanalyzeConversation(selected) }
                )
            }
        }
    }
    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this conversation?") },
            text = { Text("The transcript and saved recording will be removed from this device.") },
            confirmButton = { Button(onClick = {
                viewModel.deleteConversation(conversation)
                pendingDelete = null
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ConversationList(
    conversations: List<Conversation>,
    onSelect: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit
) {
    if (conversations.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            NestEmptyState("No conversations yet", "Talk or chat with Nest and your history will appear here.", Icons.AutoMirrored.Filled.Chat)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(conversations, key = { it.id }) { conversation ->
            ConversationCard(
                conversation = conversation,
                onClick = { onSelect(conversation) },
                onLongClick = { onDelete(conversation) }
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ConversationCard(conversation: Conversation, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (conversation.type == ConversationType.VOICE) Icons.Default.Mic
                    else Icons.AutoMirrored.Filled.Chat,
                    contentDescription = conversation.type
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    conversation.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(formatTimestamp(conversation.startedAt))
                        if (conversation.type == ConversationType.VOICE) append(" · ${formatDuration(conversation.duration)}")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                conversation.summary?.let {
                    Text(
                        "“$it”",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (conversation.audioUri != null) RecordingPlayback(conversation.audioUri)
            else Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun ConversationDetail(
    conversation: Conversation,
    messages: List<ConversationMessage>,
    candidates: List<SessionCandidateDto>,
    candidateStatus: String?,
    onApprove: (List<SessionCandidateDto>) -> Unit,
    onApproveEvent: (SessionCandidateDto, Long) -> Unit,
    onDismiss: (List<SessionCandidateDto>) -> Unit,
    onReanalyze: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(conversation.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${formatTimestamp(conversation.startedAt)} · ${formatDuration(conversation.duration)} · ${conversation.type}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (conversation.audioUri != null) RecordingPlayback(conversation.audioUri)
                conversation.summary?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        item {
            CandidateReview(
                candidates,
                candidateStatus,
                onApprove,
                onApproveEvent,
                onDismiss,
                onReanalyze
            )
        }
        items(messages, key = { it.id }) { ChatBubble(it) }
    }
}

@Composable
private fun CandidateReview(
    candidates: List<SessionCandidateDto>,
    status: String?,
    onApprove: (List<SessionCandidateDto>) -> Unit,
    onApproveEvent: (SessionCandidateDto, Long) -> Unit,
    onDismiss: (List<SessionCandidateDto>) -> Unit,
    onReanalyze: () -> Unit
) {
    val context = LocalContext.current
    var selected by remember(candidates.map { it.id }) { mutableStateOf(emptySet<String>()) }
    fun chooseEventTime(candidate: SessionCandidateDto) {
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        calendar.set(year, month, day, hour, minute, 0)
                        calendar.set(Calendar.MILLISECOND, 0)
                        onApproveEvent(candidate, calendar.timeInMillis)
                    },
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                    false
                ).show()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nest found something useful", style = MaterialTheme.typography.titleMedium)
            if (candidates.isEmpty()) {
                Text("No pending suggestions", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else candidates.forEach { candidate ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (candidate.candidateType != "EVENT") {
                        Checkbox(
                            checked = candidate.id in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + candidate.id else selected - candidate.id
                            }
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(candidate.content, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            candidate.candidateType.lowercase().replaceFirstChar(Char::uppercase),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (candidate.candidateType == "EVENT") {
                        TextButton(onClick = { chooseEventTime(candidate) }) { Text("Schedule") }
                        TextButton(onClick = { onDismiss(listOf(candidate)) }) { Text("Dismiss") }
                    }
                }
            }
            val selectedCandidates = candidates.filter { it.id in selected }
            if (candidates.any { it.candidateType != "EVENT" }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onApprove(selectedCandidates) },
                        enabled = selectedCandidates.isNotEmpty()
                    ) { Text("Add selected") }
                    TextButton(
                        onClick = { onDismiss(selectedCandidates) },
                        enabled = selectedCandidates.isNotEmpty()
                    ) { Text("Dismiss") }
                }
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = onReanalyze, Modifier.fillMaxWidth()) {
                Text("Analyze this conversation")
            }
        }
    }
}

@Composable
private fun RecordingPlayback(audioUri: String) {
    val context = LocalContext.current
    var player by remember(audioUri) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(audioUri) { mutableStateOf(false) }

    DisposableEffect(audioUri) {
        onDispose {
            player?.release()
            player = null
        }
    }

    IconButton(onClick = {
        val active = player
        if (active?.isPlaying == true) {
            active.pause()
            isPlaying = false
        } else {
            runCatching {
                val prepared = active ?: MediaPlayer().also { mediaPlayer ->
                    if (audioUri.contains("://")) mediaPlayer.setDataSource(context, Uri.parse(audioUri))
                    else mediaPlayer.setDataSource(File(audioUri).absolutePath)
                    mediaPlayer.prepare()
                    mediaPlayer.setOnCompletionListener { isPlaying = false }
                    player = mediaPlayer
                }
                prepared.start()
                isPlaying = true
            }.onFailure {
                player?.release()
                player = null
                isPlaying = false
            }
        }
    }) {
        Icon(
            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "Pause recording" else "Play recording"
        )
    }
}

@Composable
private fun ChatBubble(log: ConversationMessage) {
    val isUser = log.role.equals(ConversationRole.USER, ignoreCase = true)
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Text(
            text = log.content,
            modifier = Modifier.widthIn(max = 280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isUser) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondaryContainer
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            color = if (isUser) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun formatTimestamp(timestamp: Long): String =
    SimpleDateFormat("MMM dd, yyyy - hh:mm a", Locale.getDefault()).format(Date(timestamp))
