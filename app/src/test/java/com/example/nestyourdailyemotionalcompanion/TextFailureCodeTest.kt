package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendTimeoutException
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.ModelUnavailableException
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.TextFailureCode
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.textFailureCode
import org.junit.Assert.assertEquals
import org.junit.Test

class TextFailureCodeTest {
    @Test
    fun `maps failures without exposing message content`() {
        assertEquals(TextFailureCode.BACKEND_UNREACHABLE, textFailureCode(BackendUnavailableException()))
        assertEquals(TextFailureCode.MODEL_UNAVAILABLE, textFailureCode(ModelUnavailableException("companion")))
        assertEquals(TextFailureCode.REQUEST_TIMEOUT, textFailureCode(BackendTimeoutException()))
        assertEquals(TextFailureCode.UNKNOWN, textFailureCode(IllegalStateException()))
    }
}
