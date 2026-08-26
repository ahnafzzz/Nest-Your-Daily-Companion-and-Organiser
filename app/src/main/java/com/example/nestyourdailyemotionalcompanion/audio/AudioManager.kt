package com.example.nestyourdailyemotionalcompanion.audio

import android.annotation.SuppressLint
import android.media.*
import android.util.Base64
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*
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
    private var recordingFile: RandomAccessFile? = null
    private var turnRecordingFile: RandomAccessFile? = null
    private var recordedBytes = 0L
    private var turnRecordedBytes = 0L
    private val recordingFileLock = Any()
    
    @Volatile
    private var isRecording = false
    private var recordingJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @SuppressLint("MissingPermission")
    fun startRecording(outputFile: File? = null, turnOutputFile: File? = null): Boolean {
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

        if (outputFile != null && recordingFile == null) {
            try {
                outputFile.parentFile?.mkdirs()
                recordingFile = RandomAccessFile(outputFile, "rw").apply {
                    setLength(0)
                    write(ByteArray(WAV_HEADER_SIZE))
                }
                recordedBytes = 0L
            } catch (e: Exception) {
                audioRecord?.release()
                audioRecord = null
                recordingFile = null
                return false
            }
        }
        if (turnOutputFile != null) {
            try {
                turnOutputFile.parentFile?.mkdirs()
                turnRecordingFile = RandomAccessFile(turnOutputFile, "rw").apply {
                    setLength(0); write(ByteArray(WAV_HEADER_SIZE))
                }
                turnRecordedBytes = 0L
            } catch (e: Exception) {
                audioRecord?.release(); audioRecord = null; closeTurnRecordingFile(); return false
            }
        }

        try {
            audioRecord?.startRecording()
        } catch (e: Exception) {
            audioRecord?.release()
            audioRecord = null
            closeRecordingFile()
            return false
        }
        isRecording = true

        recordingJob = scope.launch {
            val buffer = ByteArray(BUFFER_SIZE_IN)
            while (isRecording) {
                val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    isRecording = false
                    break
                }
                if (read > 0) {
                    val chunk = buffer.copyOf(read)
                    appendPcmToRecording(chunk)
                    val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                    onAudioChunkCaptured(base64)
                    
                    // Calculate RMS for visualization
                    calculateRms(chunk)
                }
            }
        }
        return true
    }

    fun stopRecording(finalizeFile: Boolean = false) {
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
            recordingJob?.cancel()
            recordingJob = null
            if (finalizeFile) closeRecordingFile()
            closeTurnRecordingFile()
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
        stopRecording(finalizeFile = true)
        scope.cancel()
    }

    fun finishRecording() {
        stopRecording(finalizeFile = true)
    }

    /** Adds Gemini's 24 kHz PCM16 response to the 16 kHz mono session WAV. */
    fun appendAssistantAudio(pcm24Khz: ByteArray) {
        if (pcm24Khz.size < 2 || recordingFile == null) return
        val sourceSamples = pcm24Khz.size / 2
        val targetSamples = sourceSamples * SAMPLE_RATE / ASSISTANT_SAMPLE_RATE
        val pcm16Khz = ByteArray(targetSamples * 2)
        repeat(targetSamples) { targetIndex ->
            val sourceIndex = targetIndex * ASSISTANT_SAMPLE_RATE / SAMPLE_RATE
            val sourceOffset = sourceIndex * 2
            val targetOffset = targetIndex * 2
            pcm16Khz[targetOffset] = pcm24Khz[sourceOffset]
            pcm16Khz[targetOffset + 1] = pcm24Khz[sourceOffset + 1]
        }
        appendPcmToRecording(pcm16Khz)
    }

    /** Appends PCM data from a synthesized WAV into the persistent 16 kHz session archive. */
    fun appendAssistantWav(wav: ByteArray) {
        if (wav.size <= WAV_HEADER_SIZE || recordingFile == null) return
        val sourceRate = (0..3).fold(0) { value, index -> value or ((wav[24 + index].toInt() and 0xff) shl (8 * index)) }
        val source = wav.copyOfRange(WAV_HEADER_SIZE, wav.size)
        if (sourceRate <= 0 || sourceRate == SAMPLE_RATE) {
            appendPcmToRecording(source); return
        }
        val sourceSamples = source.size / 2
        val targetSamples = sourceSamples * SAMPLE_RATE / sourceRate
        val resampled = ByteArray(targetSamples * 2)
        repeat(targetSamples) { target ->
            val sourceOffset = (target * sourceRate / SAMPLE_RATE).coerceAtMost(sourceSamples - 1) * 2
            resampled[target * 2] = source[sourceOffset]
            resampled[target * 2 + 1] = source[sourceOffset + 1]
        }
        appendPcmToRecording(resampled)
    }

    private fun appendPcmToRecording(pcm: ByteArray) = synchronized(recordingFileLock) {
        try {
            recordingFile?.write(pcm)
            if (recordingFile != null) recordedBytes += pcm.size
            turnRecordingFile?.write(pcm)
            if (turnRecordingFile != null) turnRecordedBytes += pcm.size
        } catch (_: Exception) {
            // Keep the live conversation running if local recording fails mid-session.
        }
    }

    private fun closeTurnRecordingFile() = synchronized(recordingFileLock) {
        val file = turnRecordingFile ?: return@synchronized
        turnRecordingFile = null
        try { file.seek(0); file.write(createWavHeader(turnRecordedBytes, SAMPLE_RATE, 1, 16)) }
        finally { try { file.close() } catch (_: Exception) {} }
    }

    private fun closeRecordingFile() = synchronized(recordingFileLock) {
        val file = recordingFile ?: return@synchronized
        recordingFile = null
        try {
            file.seek(0)
            file.write(createWavHeader(recordedBytes, SAMPLE_RATE, 1, 16))
        } catch (_: Exception) {
            // A failed header update leaves an unusable recording but must not crash teardown.
        } finally {
            try {
                file.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun createWavHeader(
        pcmBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        return ByteArray(WAV_HEADER_SIZE).also { header ->
            fun putAscii(offset: Int, value: String) {
                value.forEachIndexed { index, char -> header[offset + index] = char.code.toByte() }
            }
            fun putIntLe(offset: Int, value: Long) {
                repeat(4) { index -> header[offset + index] = (value shr (8 * index)).toByte() }
            }
            fun putShortLe(offset: Int, value: Int) {
                repeat(2) { index -> header[offset + index] = (value shr (8 * index)).toByte() }
            }

            putAscii(0, "RIFF")
            putIntLe(4, pcmBytes + 36)
            putAscii(8, "WAVE")
            putAscii(12, "fmt ")
            putIntLe(16, 16)
            putShortLe(20, 1)
            putShortLe(22, channels)
            putIntLe(24, sampleRate.toLong())
            putIntLe(28, byteRate.toLong())
            putShortLe(32, blockAlign)
            putShortLe(34, bitsPerSample)
            putAscii(36, "data")
            putIntLe(40, pcmBytes)
        }
    }

    private companion object {
        const val WAV_HEADER_SIZE = 44
        const val ASSISTANT_SAMPLE_RATE = 24000
    }
}
