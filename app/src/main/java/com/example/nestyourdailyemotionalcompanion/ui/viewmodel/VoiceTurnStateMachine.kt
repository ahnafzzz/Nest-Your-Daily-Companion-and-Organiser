package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

class VoiceTurnStateMachine {
    var current: VoiceStage = VoiceStage.IDLE
        private set

    fun transition(next: VoiceStage): Boolean {
        val allowed = next == VoiceStage.IDLE || when (current) {
            VoiceStage.IDLE -> next in setOf(VoiceStage.RECORDING, VoiceStage.SENDING, VoiceStage.THINKING)
            VoiceStage.RECORDING -> next == VoiceStage.TRANSCRIBING
            VoiceStage.TRANSCRIBING -> next == VoiceStage.SENDING
            VoiceStage.SENDING -> next == VoiceStage.THINKING
            VoiceStage.THINKING -> next == VoiceStage.SPEAKING
            VoiceStage.SPEAKING -> false
        }
        if (allowed) current = next
        return allowed
    }
}
