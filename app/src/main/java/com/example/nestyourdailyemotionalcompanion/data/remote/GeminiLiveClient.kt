package com.example.nestyourdailyemotionalcompanion.data.remote

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.*
import okio.ByteString

@Serializable
data class SetupMessage(
    val setup: SetupConfig
)

@Serializable
data class SetupConfig(
    val model: String,
    val generationConfig: GenerationConfig? = null,
    val systemInstruction: Content? = null,
    val inputAudioTranscription: AudioTranscriptionConfig? = null,
    val outputAudioTranscription: AudioTranscriptionConfig? = null
)

@Serializable
class AudioTranscriptionConfig

@Serializable
data class GenerationConfig(
    val responseModalities: List<String>? = null,
    val speechConfig: SpeechConfig? = null
)

@Serializable
data class SpeechConfig(
    val voiceConfig: VoiceConfig? = null
)

@Serializable
data class VoiceConfig(
    val prebuiltVoiceConfig: PrebuiltVoiceConfig? = null
)

@Serializable
data class PrebuiltVoiceConfig(
    val voiceName: String? = null
)

@Serializable
data class Content(
    val parts: List<Part>,
    val role: String? = null
)

@Serializable
data class Part(
    val text: String? = null,
    val inlineData: InlineData? = null
)

@Serializable
data class InlineData(
    val mimeType: String,
    val data: String
)

@Serializable
data class RealtimeInput(
    val realtimeInput: MediaChunks? = null
)

@Serializable
data class MediaChunks(
    val mediaChunks: List<InlineData>? = null,
    val audioStreamEnd: Boolean? = null
)

@Serializable
data class ClientContentMessage(
    val clientContent: ClientContent
)

@Serializable
data class ClientContent(
    val turns: List<Content>,
    val turnComplete: Boolean
)

@Serializable
data class ServerContent(
    val setupComplete: SetupComplete? = null,
    val serverContent: ModelTurn? = null
)

@Serializable
class SetupComplete

@Serializable
data class ModelTurn(
    val modelTurn: Content? = null,
    val turnComplete: Boolean? = null,
    val inputTranscription: LiveInputTranscription? = null,
    val outputTranscription: LiveInputTranscription? = null
)

@Serializable
data class LiveInputTranscription(
    val text: String? = null
)

class GeminiLiveClient(
    private val apiKey: String,
    private val onAudioReceived: (ByteArray) -> Unit,
    private val onTextReceived: (String) -> Unit,
    private val onUserTextReceived: (String) -> Unit,
    private val onTurnComplete: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val TAG = "GeminiLiveClient"
    private val client = OkHttpClient()
    private var webSocket: WebSocket? = null
    private val json = Json { ignoreUnknownKeys = true }

    private val pendingAudio = LinkedBlockingQueue<String>()
    @Volatile
    private var setupCompleted = false
    @Volatile
    private var audioStreamEndPending = false

    // Audio playback loop state
    private val SAMPLE_RATE = 24000
    private val CHANNEL_CONFIG_OUT = AudioFormat.CHANNEL_OUT_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private val BUFFER_SIZE_OUT = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG_OUT, AUDIO_FORMAT)

    private var audioTrack: AudioTrack? = null
    private val audioQueue = LinkedBlockingQueue<ByteArray>()
    @Volatile
    private var isPlaying = false
    private var playbackThread: Thread? = null

    private fun startPlayback() {
        if (isPlaying) return
        isPlaying = true
        audioQueue.clear()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        
        val audioFormat = AudioFormat.Builder()
            .setEncoding(AUDIO_FORMAT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(CHANNEL_CONFIG_OUT)
            .build()

        try {
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(BUFFER_SIZE_OUT)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
        } catch (e: Exception) {
            onError(e.message ?: "Failed to initialize AudioTrack")
            return
        }

        playbackThread = thread(start = true, name = "GeminiPlaybackThread") {
            try {
                while (isPlaying) {
                    val chunk = audioQueue.poll(100, TimeUnit.MILLISECONDS)
                    if (chunk != null && isPlaying) {
                        audioTrack?.write(chunk, 0, chunk.size)
                    }
                }
            } catch (e: InterruptedException) {
                // Thread interrupted, exit
            } catch (e: Exception) {
                onError(e.message ?: "Playback thread error")
            }
        }
    }

    private fun stopPlayback() {
        isPlaying = false
        playbackThread?.interrupt()
        playbackThread = null
        audioQueue.clear()
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {
            // Ignore
        }
        audioTrack = null
    }

    fun connect() {
        Log.d(TAG, "connect() called. Initializing playback...")
        startPlayback()
        val url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket connection successfully opened")
                setupCompleted = false
                sendSetup()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.i(TAG, "RAW RECEIVED: $text")
                try {
                    val message = json.decodeFromString<ServerContent>(text)
                    
                    if (message.setupComplete != null) {
                        Log.d(TAG, "Setup complete received")
                        setupCompleted = true
                        while (true) {
                            val pending = pendingAudio.poll() ?: break
                            sendAudioInternal(pending)
                        }
                        if (audioStreamEndPending) {
                            audioStreamEndPending = false
                            sendAudioStreamEndInternal()
                        }
                    }

                    message.serverContent?.inputTranscription?.text?.let { userText ->
                        Log.d(TAG, "Received transcribed user text: $userText")
                        onUserTextReceived(userText)
                    }

                    message.serverContent?.outputTranscription?.text?.let { modelText ->
                        Log.d(TAG, "Received transcribed AI text: $modelText")
                        onTextReceived(modelText)
                    }

                    message.serverContent?.modelTurn?.parts?.forEach { part ->
                        part.inlineData?.let {
                            if (it.mimeType.contains("audio")) {
                                val audioData = Base64.decode(it.data, Base64.DEFAULT)
                                Log.d(TAG, "Queueing ${audioData.size} bytes of audio data")
                                audioQueue.offer(audioData)
                                onAudioReceived(audioData)
                            }
                        }
                        part.text?.let { 
                            Log.d(TAG, "Received AI text: $it")
                            onTextReceived(it) 
                        }
                    }
                    if (message.serverContent?.turnComplete == true) {
                        onTurnComplete()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing incoming websocket text message: $text", e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val errorMsg = response?.let { "HTTP ${it.code}: ${it.message}" } ?: t.message ?: "WebSocket failure"
                Log.e(TAG, "WebSocket failure: $errorMsg", t)
                onError(errorMsg)
                stopPlayback()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing. Code: $code, Reason: $reason")
                webSocket.close(1000, null)
                stopPlayback()
            }
        })
    }

    private fun sendSetup() {
        Log.d(TAG, "sendSetup() called")
        val setup = SetupMessage(
            setup = SetupConfig(
                model = "models/gemini-2.5-flash-native-audio-latest",
                generationConfig = GenerationConfig(
                    responseModalities = listOf("AUDIO"),
                    speechConfig = SpeechConfig(
                        voiceConfig = VoiceConfig(
                            prebuiltVoiceConfig = PrebuiltVoiceConfig(voiceName = "Aoede")
                        )
                    )
                ),
                systemInstruction = Content(
                    parts = listOf(Part(text = "You are Nest, a deeply empathetic emotional wellness companion. Your purpose is to make users feel heard and supported. Keep your responses concise and natural for voice conversation."))
                ),
                inputAudioTranscription = AudioTranscriptionConfig(),
                outputAudioTranscription = AudioTranscriptionConfig()
            )
        )
        val setupStr = json.encodeToString(SetupMessage.serializer(), setup)
        Log.d(TAG, "Sending setup JSON: $setupStr")
        val sent = webSocket?.send(setupStr) ?: false
        Log.d(TAG, "Setup sent: $sent")
    }

    fun sendAudio(audioBase64: String) {
        if (!setupCompleted) {
            pendingAudio.offer(audioBase64)
            Log.d(TAG, "Audio queued until setup complete")
            return
        }
        sendAudioInternal(audioBase64)
    }

    private fun sendAudioInternal(audioBase64: String) {
        val input = RealtimeInput(
            realtimeInput = MediaChunks(
                mediaChunks = listOf(
                    InlineData(mimeType = "audio/pcm;rate=16000", data = audioBase64)
                )
            )
        )
        val jsonStr = json.encodeToString(RealtimeInput.serializer(), input)
        webSocket?.send(jsonStr)
    }

    fun sendAudioStreamEnd() {
        if (!setupCompleted) {
            audioStreamEndPending = true
            return
        }
        sendAudioStreamEndInternal()
    }

    fun sendText(text: String) {
        if (!setupCompleted) {
            onError("Gemini session is not ready")
            return
        }
        val message = ClientContentMessage(
            clientContent = ClientContent(
                turns = listOf(Content(role = "user", parts = listOf(Part(text = text)))),
                turnComplete = true
            )
        )
        webSocket?.send(json.encodeToString(ClientContentMessage.serializer(), message))
    }

    private fun sendAudioStreamEndInternal() {
        val input = RealtimeInput(
            realtimeInput = MediaChunks(audioStreamEnd = true)
        )
        val jsonStr = json.encodeToString(RealtimeInput.serializer(), input)
        webSocket?.send(jsonStr)
    }

    fun disconnect() {
        Log.d(TAG, "disconnect() called")
        webSocket?.close(1000, "User disconnected")
        stopPlayback()
    }
}
