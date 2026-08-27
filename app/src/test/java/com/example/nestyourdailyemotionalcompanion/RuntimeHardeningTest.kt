package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.remote.BackendUrlValidator
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendTimeoutException
import com.example.nestyourdailyemotionalcompanion.domain.repository.BackendUnavailableException
import com.example.nestyourdailyemotionalcompanion.domain.repository.InvalidModelOutputException
import com.example.nestyourdailyemotionalcompanion.domain.repository.ModelUnavailableException
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.BrainDumpErrorMapper
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.TextSendRetry
import com.example.nestyourdailyemotionalcompanion.data.repository.RuntimeHealthMapper
import com.example.nestyourdailyemotionalcompanion.data.remote.HealthResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.Availability
import org.junit.Assert.*
import org.junit.Test

class RuntimeHardeningTest {
    @Test fun emulatorUrlIsTheDefaultAndValid() {
        assertEquals("http://10.0.2.2:8000/", BackendUrlValidator.EMULATOR_DEFAULT)
        assertEquals(BackendUrlValidator.EMULATOR_DEFAULT, BackendUrlValidator.normalize(BackendUrlValidator.EMULATOR_DEFAULT).getOrThrow())
    }

    @Test fun privateLanUrlIsNormalized() {
        assertEquals("http://192.168.1.20:8000/", BackendUrlValidator.normalize(" http://192.168.1.20:8000 ").getOrThrow())
    }

    @Test fun malformedAndPublicCleartextUrlsAreRejected() {
        assertTrue(BackendUrlValidator.normalize("not a url").isFailure)
        assertTrue(BackendUrlValidator.normalize("http://example.com:8000/").isFailure)
        assertTrue(BackendUrlValidator.normalize("http://192.168.1.20:8000/api").isFailure)
    }

    @Test fun retryReusesRequestAndDoesNotPersistUserAgain() {
        val retry = TextSendRetry()
        val first = retry.begin("Hello")
        val second = retry.retry()!!
        assertTrue(first.persistLocalUser)
        assertFalse(second.persistLocalUser)
        assertEquals(first.payload, second.payload)
        retry.complete()
        assertNull(retry.retry())
    }

    @Test fun healthKeepsBackendAndModelsSeparate() {
        val health = RuntimeHealthMapper.from(HealthResponse(
            status = "ok",
            service = "Nest Backend",
            core = "unavailable",
            voice = "available"
        ))
        assertEquals(Availability.AVAILABLE, health.backend)
        assertEquals(Availability.UNAVAILABLE, health.companion)
        assertEquals(Availability.UNAVAILABLE, health.organizer)
        assertEquals(Availability.AVAILABLE, health.voice)
    }

    @Test fun brainDumpFailuresRemainDistinct() {
        assertTrue(BrainDumpErrorMapper.message(BackendUnavailableException()).contains("Cannot reach FastAPI"))
        assertTrue(BrainDumpErrorMapper.message(BackendTimeoutException()).contains("timed out"))
        assertTrue(BrainDumpErrorMapper.message(ModelUnavailableException("organizer")).contains("Organizer model is unavailable"))
        assertTrue(BrainDumpErrorMapper.message(InvalidModelOutputException()).contains("invalid data"))
    }
}
