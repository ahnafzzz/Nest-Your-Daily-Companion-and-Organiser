package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

class VoiceTurnStateMachine {
    var current: VoiceStage = VoiceStage.IDLE
        private set

    fun transition(next: VoiceStage): Boolean {
        val allowed = next == VoiceStage.IDLE || when (current) {
            VoiceStage.IDLE -> next in setOf(VoiceStage.CONNECTING, VoiceStage.RECORDING, VoiceStage.TRANSCRIBING, VoiceStage.SENDING, VoiceStage.THINKING, VoiceStage.SPEAKING)
            VoiceStage.CONNECTING -> next == VoiceStage.RECORDING
            VoiceStage.RECORDING -> next in setOf(VoiceStage.TRANSCRIBING, VoiceStage.THINKING)
            VoiceStage.TRANSCRIBING -> next == VoiceStage.SENDING
            VoiceStage.SENDING -> next == VoiceStage.THINKING
            VoiceStage.THINKING -> next == VoiceStage.SPEAKING
            VoiceStage.SPEAKING -> false
        }
        if (allowed) current = next
        return allowed
    }
}
