package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.CompanionViewModel
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.CompanionState
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.VoiceStage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationRole
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.shouldShowRationale
import com.google.accompanist.permissions.rememberPermissionState
import kotlin.math.sin
import com.example.nestyourdailyemotionalcompanion.ui.components.NestBottomBar
import com.example.nestyourdailyemotionalcompanion.ui.components.NestTab

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun CompanionScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
    isTextMode: Boolean = false,
    onTab: ((NestTab) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    val permissionState = rememberPermissionState(android.Manifest.permission.RECORD_AUDIO) { granted ->
        permissionRequested = true
        if (!granted) viewModel.microphonePermissionDenied()
    }
    val permanentlyDenied = permissionRequested && !permissionState.status.isGranted &&
        !permissionState.status.shouldShowRationale
    val transcriptListState = rememberLazyListState()
    LaunchedEffect(state.textMessages.size) {
        if (state.textMessages.isNotEmpty()) {
            transcriptListState.animateScrollToItem(state.textMessages.lastIndex)
        }
    }

    BackHandler {
        onBack()
    }
    
    val orbitalColor by animateColorAsState(
        targetValue = when {
            state.isThinking -> MaterialTheme.colorScheme.secondary
            state.isSpeaking -> MaterialTheme.colorScheme.tertiary
            state.isListening -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(500),
        label = "OrbitalColor"
    )

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!isTextMode) FullScreenGlow(
            color = orbitalColor, isListening = state.isListening, amplitude = state.rmsAmplitude
        )

        Scaffold(
            modifier = Modifier.imePadding(),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(if (isTextMode) "Nest" else "Nest Voice", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            },
            containerColor = Color.Transparent,
            bottomBar = { if (onTab != null) NestBottomBar(NestTab.TALK, onTab) }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(if (isTextMode) 8.dp else 32.dp))

                // State Indicator
                Text(
                    text = when {
                        state.isFinalizing -> "Saving conversation..."
                        state.error != null -> "Error"
                        state.voiceStage == VoiceStage.CONNECTING -> "Nest Voice is getting ready…"
                        !isTextMode && state.voiceStage in setOf(VoiceStage.TRANSCRIBING, VoiceStage.SENDING, VoiceStage.THINKING) -> "Thinking"
                        state.isSpeaking -> "Nest is speaking"
                        state.isListening -> "Listening"
                        isTextMode && state.isThinking -> "Thinking..."
                        else -> if (isTextMode) "Chat" else "Ready to listen"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Medium
                )

                if (!isTextMode) state.error?.let { error ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(if (isTextMode) 16.dp else 48.dp))

                if (isTextMode) {
                    TextCompanionContent(
                        state = state,
                        onSend = viewModel::sendTextMessage,
                        onRetry = viewModel::retryLastTextMessage,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        listState = transcriptListState
                    )
                } else if (!permissionState.status.isGranted) {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(56.dp), tint = orbitalColor)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Nest needs microphone access for voice conversations.",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (permanentlyDenied) {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                })
                            } else {
                                permissionRequested = true
                                permissionState.launchPermissionRequest()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (permanentlyDenied) "Open Settings" else "Allow microphone") }
                    Spacer(Modifier.weight(1f))
                } else {
                    // Central Visualizer Area
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        OrbitalVisualizer(
                            isListening = state.isListening,
                            isThinking = state.isThinking,
                            isSpeaking = state.isSpeaking,
                            amplitude = state.rmsAmplitude,
                            color = orbitalColor
                        )
                    }

                    // Waveform Visualizer (Reserved space to prevent jumping)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isListening || state.isSpeaking) {
                            WaveformVisualizer(
                                amplitude = state.rmsAmplitude,
                                color = orbitalColor
                            )
                        }
                    }

                    Text("TRANSCRIPT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        if (state.textMessages.isEmpty()) {
                            Text(
                                "Your conversation will appear here.",
                                Modifier.padding(14.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else LazyColumn(
                            state = transcriptListState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.textMessages) { message ->
                                Column {
                                    Text(
                                        if (message.role == ConversationRole.USER) "You" else "Nest",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (message.role == ConversationRole.USER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                    )
                                    Text(message.content, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    if (state.canRetry && state.voiceStage == VoiceStage.IDLE) {
                        OutlinedButton(onClick = viewModel::retryLastVoiceMessage, modifier = Modifier.fillMaxWidth()) {
                            Text("Retry recognized message")
                        }
                    }
                    if (state.canReplaySpeech && state.voiceStage == VoiceStage.IDLE) {
                        TextButton(onClick = viewModel::speakAgain) { Text("Speak again") }
                    }



                // Action Button
                    Button(
                    onClick = { 
                        if (state.isListening) viewModel.stopListening()
                        else if (state.isSpeaking) viewModel.stopSpeaking()
                        else viewModel.startListening()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 32.dp)
                        .height(64.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                    enabled = !state.isFinalizing && state.voiceStage in setOf(VoiceStage.IDLE, VoiceStage.RECORDING, VoiceStage.SPEAKING)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        val icon = if (state.isListening || state.isSpeaking) Icons.Default.Stop
                                   else Icons.Default.Mic
                        
                        val text = if (state.isListening) "Stop"
                                   else if (state.isSpeaking) "Stop speaking"
                                   else if (state.voiceConversationStarted) "Tell me more"
                                   else "Tell me what's on your mind"

                        Icon(imageVector = icon, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        }
                    }
                    if (state.voiceStage !in setOf(VoiceStage.IDLE, VoiceStage.SPEAKING)) {
                        OutlinedButton(
                            onClick = viewModel::cancelVoiceTurn,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        ) { Text("Cancel voice turn") }
                    }
                    TextButton(
                        onClick = { viewModel.finalizeConversation(onBack) },
                        enabled = !state.isFinalizing,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    ) { Text("End conversation") }
                }
            }
        }
    }
}

@Composable
private fun TextCompanionContent(
    state: CompanionState,
    onSend: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    var input by rememberSaveable { mutableStateOf("") }

    Column(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            state.error?.let { error ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                            if (state.canRetry && !state.isThinking) TextButton(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
            }
            items(state.textMessages) { message ->
                val isUser = message.role == ConversationRole.USER
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Surface(
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Text(
                            message.content,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            if (state.isThinking) {
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CircularProgressIndicator(modifier = Modifier.size(24.dp)); Text("Nest is thinking…") } }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message Nest") },
                enabled = !state.isThinking && !state.isFinalizing,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            IconButton(
                onClick = {
                    val message = input.trim()
                    if (message.isNotEmpty()) {
                        input = ""
                        onSend(message)
                    }
                },
                enabled = input.isNotBlank() && !state.isThinking && !state.isFinalizing
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
fun FullScreenGlow(
    color: Color,
    isListening: Boolean,
    amplitude: Float
) {
    val infiniteTransition = rememberInfiniteTransition(label = "FullScreenGlow")
    val scaleBase = if (isListening) (1f + (amplitude.coerceIn(0f, 15f) / 15f)) else 1f
    val pulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "GlowPulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .scale(scaleBase * pulse)
            .blur(100.dp)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = Offset.Unspecified,
                    radius = 2000f // Large radius for full screen coverage
                )
            )
    )
}

@Composable
fun OrbitalVisualizer(
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    amplitude: Float,
    color: Color
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Orbital")
    
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isThinking) 1500 else 6000, easing = LinearEasing)
        ),
        label = "Rotation"
    )

    val scaleBase = if (isListening || isSpeaking) (1f + (amplitude.coerceIn(0f, 15f) / 15f)) else 1f

    Box(contentAlignment = Alignment.Center) {
        // The Orb
        Canvas(modifier = Modifier.size(140.dp).scale(scaleBase)) {
            val center = Offset(size.width / 2, size.height / 2)
            
            // Core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, color.copy(alpha = 0.3f)),
                    center = center,
                    radius = size.width / 2
                ),
                radius = size.width / 2.5f
            )

            // Orbital Rings
            rotate(rotation) {
                drawCircle(
                    color = color,
                    radius = size.width / 2,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
                
                // Orbital Particle
                drawCircle(
                    color = color,
                    radius = 6.dp.toPx(),
                    center = Offset(size.width, size.height / 2)
                )
            }

            if (isThinking) {
                rotate(-rotation * 1.5f) {
                    drawCircle(
                        color = color.copy(alpha = 0.5f),
                        radius = size.width / 1.5f,
                        style = Stroke(width = 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 20f)))
                    )
                }
            }
        }
    }
}

@Composable
fun WaveformVisualizer(
    amplitude: Float,
    color: Color
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2 * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(animation = tween(1000, easing = LinearEasing)),
        label = "Phase"
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
    ) {
        val width = size.width
        val height = size.height
        val centerY = height / 2
        val count = 40
        val spacing = width / count
        
        // Normalize amplitude: SpeechRecognizer RMS typically -2 to 12
        val normalizedAmp = ((amplitude + 2).coerceIn(0f, 15f) / 15f) * (height / 2)

        for (i in 0 until count) {
            val x = i * spacing
            val variation = sin(phase + i * 0.5f)
            val barHeight = (normalizedAmp * (0.5f + 0.5f * variation)).coerceAtLeast(4.dp.toPx())
            
            drawLine(
                color = color.copy(alpha = 0.7f),
                start = Offset(x, centerY - barHeight),
                end = Offset(x, centerY + barHeight),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
