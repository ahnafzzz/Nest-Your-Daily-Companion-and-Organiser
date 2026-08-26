package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import java.util.UUID

data class PendingTextSend(val text: String, val requestId: String)
data class TextSendAttempt(val payload: PendingTextSend, val persistLocalUser: Boolean)

class TextSendRetry {
    var pending: PendingTextSend? = null
        private set

    fun begin(text: String): TextSendAttempt {
        val payload = PendingTextSend(text, UUID.randomUUID().toString())
        pending = payload
        return TextSendAttempt(payload, persistLocalUser = true)
    }

    fun retry(): TextSendAttempt? = pending?.let { TextSendAttempt(it, persistLocalUser = false) }
    fun complete() { pending = null }
}
