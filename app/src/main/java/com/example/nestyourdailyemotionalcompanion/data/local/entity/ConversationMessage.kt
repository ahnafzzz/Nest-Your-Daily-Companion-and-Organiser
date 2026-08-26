package com.example.nestyourdailyemotionalcompanion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

object ConversationRole {
    const val USER = "USER"
    const val ASSISTANT = "ASSISTANT"
}

@Entity(tableName = "chat_logs")
data class ConversationMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)
