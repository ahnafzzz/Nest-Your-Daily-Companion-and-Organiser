package com.example.nestyourdailyemotionalcompanion.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    viewModel: DashboardViewModel,
    onBack: () -> Unit
) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val messages by viewModel.selectedConversationMessages.collectAsStateWithLifecycle()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = conversations.firstOrNull { it.id == selectedId }

    fun closeDetailOrScreen() {
        if (selectedId != null) {
            selectedId = null
            viewModel.selectConversation(null)
        } else {
            onBack()
        }
    }

    Scaffold(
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
                    }
                )
            } else {
                ConversationDetail(conversation = selected, messages = messages)
            }
        }
    }
}

@Composable
private fun ConversationList(
    conversations: List<Conversation>,
    onSelect: (Conversation) -> Unit
) {
    if (conversations.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.outline
                )
                Text("No conversations yet.", color = MaterialTheme.colorScheme.outline)
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(conversations, key = { it.id }) { conversation ->
            ConversationCard(conversation = conversation, onClick = { onSelect(conversation) })
        }
    }
}

@Composable
private fun ConversationCard(conversation: Conversation, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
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
                    "${formatTimestamp(conversation.startedAt)} · ${formatDuration(conversation.duration)} · ${conversation.type}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline
                )
                conversation.summary?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun ConversationDetail(
    conversation: Conversation,
    messages: List<ConversationMessage>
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
                    color = MaterialTheme.colorScheme.outline
                )
                if (conversation.audioUri != null) RecordingPlayback(conversation.audioUri)
                conversation.summary?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        items(messages, key = { it.id }) { ChatBubble(it) }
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
