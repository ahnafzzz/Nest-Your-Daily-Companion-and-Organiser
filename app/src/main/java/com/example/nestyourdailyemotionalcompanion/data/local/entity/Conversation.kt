package com.example.nestyourdailyemotionalcompanion.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

object ConversationType {
    const val TEXT = "TEXT"
    const val VOICE = "VOICE"
}

@Entity(tableName = "conversations")
data class Conversation(
    @PrimaryKey
    @ColumnInfo(name = "sessionId")
    val id: String,
    val userId: String,
    val title: String = "New Conversation",
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val duration: Long = 0,
    val type: String = ConversationType.TEXT,
    val audioUri: String? = null,
    val summary: String? = null
)
