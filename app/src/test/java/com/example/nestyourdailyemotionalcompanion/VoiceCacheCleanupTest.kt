package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.cleanupStaleVoiceCache
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCacheCleanupTest {
    @Test
    fun removesOnlyStaleVoiceTemporaryFiles() {
        val root = Files.createTempDirectory("nest-voice-cache").toFile()
        try {
            val now = 2 * 24 * 60 * 60 * 1_000L
            val stale = File(root, "voice-turns/stale.wav").apply {
                parentFile!!.mkdirs(); writeText("stale"); setLastModified(0)
            }
            val current = File(root, "voice-replies/current.wav").apply {
                parentFile!!.mkdirs(); writeText("current"); setLastModified(now)
            }
            val unrelated = File(root, "other/keep.wav").apply {
                parentFile!!.mkdirs(); writeText("keep")
            }

            cleanupStaleVoiceCache(root, now)

            assertFalse(stale.exists())
            assertTrue(current.exists())
            assertTrue(unrelated.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
