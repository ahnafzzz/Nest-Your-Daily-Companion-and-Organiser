package com.example.nestyourdailyemotionalcompanion.audio

import android.media.MediaPlayer
import java.io.File

class LocalSpeechPlayer {
    private var player: MediaPlayer? = null

    fun play(file: File, onComplete: () -> Unit, onError: () -> Unit): Boolean {
        stop()
        return try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stop(); onComplete() }
                setOnErrorListener { _, _, _ -> stop(); onError(); true }
                prepare()
                start()
            }
            true
        } catch (_: Exception) {
            stop(); false
        }
    }

    fun stop() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
    }
}
