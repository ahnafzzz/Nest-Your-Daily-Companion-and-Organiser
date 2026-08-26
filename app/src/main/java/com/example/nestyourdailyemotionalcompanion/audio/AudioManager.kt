package com.example.nestyourdailyemotionalcompanion.audio

import android.annotation.SuppressLint
import android.media.*
import android.util.Base64
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

class AudioManager(
    private val onAudioChunkCaptured: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit
) {
    private val SAMPLE_RATE = 16000
    private val CHANNEL_CONFIG_IN = AudioFormat.CHANNEL_IN_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private val BUFFER_SIZE_IN = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG_IN, AUDIO_FORMAT)

    private var audioRecord: AudioRecord? = null
    
    private var isRecording = false
    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        if (isRecording) return true
        if (BUFFER_SIZE_IN <= 0) return false
        
        audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG_IN,
                AUDIO_FORMAT,
                BUFFER_SIZE_IN
            )
        } catch (e: Exception) {
            return false
        }

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord?.release()
            audioRecord = null
            return false
        }

        audioRecord?.startRecording()
        isRecording = true

        scope.launch {
            val buffer = ByteArray(BUFFER_SIZE_IN)
            while (isRecording) {
                val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    isRecording = false
                    break
                }
                if (read > 0) {
                    val chunk = buffer.copyOf(read)
                    val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                    onAudioChunkCaptured(base64)
                    
                    // Calculate RMS for visualization
                    calculateRms(chunk)
                }
            }
        }
        return true
    }

    fun stopRecording() {
        isRecording = false
        try {
            if (audioRecord?.state == AudioRecord.STATE_INITIALIZED) {
                audioRecord?.stop()
            }
        } catch (e: Exception) {
            // Ignore exception when stopping uninitialized/already stopped recorder
        } finally {
            try {
                audioRecord?.release()
            } catch (e: Exception) {
                // Ignore
            }
            audioRecord = null
        }
    }

    private fun calculateRms(audioData: ByteArray) {
        if (audioData.size < 2) return
        var sum = 0.0
        for (i in 0 until (audioData.size - 1) step 2) {
            val sample = ((audioData[i+1].toInt() shl 8) or (audioData[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
        }
        val rms = sqrt(sum / (audioData.size / 2))
        // Normalize RMS to a similar range as SpeechRecognizer [-2, 12]
        // Very rough approximation: log10(rms) * factor
        val db = if (rms > 0) 20 * log10(rms / 32768.0) + 30 else -2.0
        onRmsChanged(db.toFloat())
    }

    fun release() {
        stopRecording()
        scope.cancel()
    }
}
