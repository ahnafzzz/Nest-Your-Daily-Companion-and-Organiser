package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.google.accompanist.permissions.rememberPermissionState
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun CompanionScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
    isTextMode: Boolean = false
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionState = rememberPermissionState(android.Manifest.permission.RECORD_AUDIO)

    BackHandler {
        if (!state.isFinalizing) viewModel.finalizeConversation(onBack)
    }
    
    val orbitalColor by animateColorAsState(
        targetValue = when {
            state.isThinking -> MaterialTheme.colorScheme.secondary
            state.isSpeaking -> MaterialTheme.colorScheme.tertiary
            state.isListening -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(500),
        label = "OrbitalColor"
    )

    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f))) {
        FullScreenGlow(
            color = orbitalColor,
            isListening = state.isListening,
            amplitude = state.rmsAmplitude
        )

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Nest", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = {
                            viewModel.finalizeConversation(onBack)
                        }, enabled = !state.isFinalizing) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            },
            containerColor = Color.Transparent
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(40.dp))

                // State Indicator
                Text(
                    text = when {
                        state.isFinalizing -> "Saving conversation..."
                        !isTextMode && state.voiceStage == VoiceStage.TRANSCRIBING -> "Transcribing locally..."
                        !isTextMode && state.voiceStage == VoiceStage.SENDING -> "Sending transcript..."
                        state.isThinking -> "Nest is thinking..."
                        state.isSpeaking -> "Nest is speaking"
                        state.isListening -> "Listening to you..."
                        else -> if (isTextMode) "Ready to chat" else "Ready to listen"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = orbitalColor,
                    fontWeight = FontWeight.Medium
                )

                state.error?.let { error ->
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
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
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

                    // Waveform Visualizer (Only visible when listening or speaking)
                    if (state.isListening || state.isSpeaking) {
                        WaveformVisualizer(
                            amplitude = state.rmsAmplitude,
                            color = orbitalColor
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                    }

                    if (state.lastUserText.isNotBlank()) {
                        Text("You: ${state.lastUserText}", modifier = Modifier.fillMaxWidth(), color = Color.White)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (state.lastAiText.isNotBlank()) {
                        Text("Nest: ${state.lastAiText}", modifier = Modifier.fillMaxWidth(), color = Color.White)
                        Spacer(Modifier.height(12.dp))
                    }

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
                        if (permissionState.status.isGranted) {
                            if (state.isListening) viewModel.stopListening()
                            else if (state.isSpeaking) viewModel.stopSpeaking()
                            else viewModel.startListening()
                        } else {
                            viewModel.microphonePermissionDenied()
                            permissionState.launchPermissionRequest()
                        }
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
                        val icon = if (!permissionState.status.isGranted) Icons.Default.Mic 
                                   else if (state.isListening || state.isSpeaking) Icons.Default.Stop
                                   else Icons.Default.Mic
                        
                        val text = if (!permissionState.status.isGranted) "Grant Microphone Permission"
                                   else if (state.isListening) "Stop and transcribe"
                                   else if (state.isSpeaking) "Stop speaking"
                                   else "Record a voice turn"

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
    modifier: Modifier = Modifier
) {
    var input by rememberSaveable { mutableStateOf("") }

    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(state.textMessages) { message ->
                val isUser = message.role == ConversationRole.USER
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Surface(
                        color = if (isUser) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Text(
                            message.content,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            if (state.isThinking) {
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CircularProgressIndicator(modifier = Modifier.size(24.dp)); Text("Starting or thinking…") } }
            }
            if (state.canRetry && !state.isThinking) item { Button(onClick = onRetry) { Text("Retry last message") } }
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
                maxLines = 4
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
    @Suppress("UNUSED_PARAMETER") isSpeaking: Boolean,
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

    val scaleBase = if (isListening) (1f + (amplitude.coerceIn(0f, 15f) / 15f)) else 1f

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
