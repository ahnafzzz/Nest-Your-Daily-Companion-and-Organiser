package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.audio.resamplePcm16Wav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavPcmResamplerTest {
    @Test fun longPiperReplyUsesOverflowSafeSampleArithmetic() {
        val sourceSamples = 406_000
        val wav = ByteArray(44 + sourceSamples * 2)
        val rate = 22_050
        repeat(4) { index -> wav[24 + index] = (rate shr (8 * index)).toByte() }
        val result = resamplePcm16Wav(wav, 16_000)
        assertEquals((sourceSamples.toLong() * 16_000 / rate * 2).toInt(), result.size)
    }

    @Test fun missingOrEmptyAudioReturnsSafely() {
        assertTrue(resamplePcm16Wav(ByteArray(44), 16_000).isEmpty())
    }
}
