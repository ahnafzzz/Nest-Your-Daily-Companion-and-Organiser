package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.VoiceStage
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.VoiceTurnStateMachine
import org.junit.Assert.*
import org.junit.Test

class VoiceTurnStateMachineTest {
    @Test fun greetingCompletesBeforeAutomaticListeningStarts() {
        val machine = VoiceTurnStateMachine()
        assertTrue(machine.transition(VoiceStage.SPEAKING))
        assertTrue(machine.transition(VoiceStage.IDLE))
        assertTrue(machine.transition(VoiceStage.RECORDING))
    }

    @Test fun successfulTurnUsesDeterministicStages() {
        val machine = VoiceTurnStateMachine()
        listOf(VoiceStage.RECORDING, VoiceStage.TRANSCRIBING, VoiceStage.SENDING,
            VoiceStage.THINKING, VoiceStage.SPEAKING, VoiceStage.IDLE).forEach {
            assertTrue(machine.transition(it))
        }
        assertEquals(VoiceStage.IDLE, machine.current)
    }

    @Test fun overlappingRecordingAndSendAreRejected() {
        val machine = VoiceTurnStateMachine()
        assertTrue(machine.transition(VoiceStage.RECORDING))
        assertFalse(machine.transition(VoiceStage.RECORDING))
        assertFalse(machine.transition(VoiceStage.SENDING))
        assertEquals(VoiceStage.RECORDING, machine.current)
    }

    @Test fun cancellationFromEveryActiveStageReturnsIdle() {
        VoiceStage.entries.filter { it != VoiceStage.IDLE }.forEach { target ->
            val machine = VoiceTurnStateMachine()
            when (target) {
                VoiceStage.CONNECTING -> machine.transition(target)
                VoiceStage.RECORDING -> machine.transition(target)
                VoiceStage.TRANSCRIBING -> { machine.transition(VoiceStage.RECORDING); machine.transition(target) }
                VoiceStage.SENDING -> machine.transition(target)
                VoiceStage.THINKING -> machine.transition(target)
                VoiceStage.SPEAKING -> { machine.transition(VoiceStage.THINKING); machine.transition(target) }
                VoiceStage.IDLE -> Unit
            }
            assertTrue(machine.transition(VoiceStage.IDLE))
        }
    }

    @Test fun failedSttOrTtsCanReturnIdleWithoutSkippingIntoAnotherTurn() {
        val stt = VoiceTurnStateMachine()
        stt.transition(VoiceStage.RECORDING); stt.transition(VoiceStage.TRANSCRIBING)
        assertTrue(stt.transition(VoiceStage.IDLE))
        val tts = VoiceTurnStateMachine()
        tts.transition(VoiceStage.THINKING)
        assertTrue(tts.transition(VoiceStage.IDLE))
    }
}
