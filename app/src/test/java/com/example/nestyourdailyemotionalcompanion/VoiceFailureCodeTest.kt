package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendTimeoutException
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.SttUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.TtsUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.VoiceModelUnavailableException
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.VoiceFailureCode
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.voiceFailureCode
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceFailureCodeTest {
    @Test
    fun mapsLocalVoiceFailuresWithoutProviderDetails() {
        assertEquals(VoiceFailureCode.STT_UNAVAILABLE, voiceFailureCode(SttUnavailableException()))
        assertEquals(VoiceFailureCode.VOICE_MODEL_UNAVAILABLE, voiceFailureCode(VoiceModelUnavailableException()))
        assertEquals(VoiceFailureCode.TTS_UNAVAILABLE, voiceFailureCode(TtsUnavailableException()))
        assertEquals(VoiceFailureCode.BACKEND_UNREACHABLE, voiceFailureCode(BackendUnavailableException()))
        assertEquals(VoiceFailureCode.TIMEOUT, voiceFailureCode(BackendTimeoutException()))
    }
}
