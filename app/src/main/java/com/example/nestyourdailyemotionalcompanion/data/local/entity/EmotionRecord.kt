package com.example.nestyourdailyemotionalcompanion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "emotion_records")
data class EmotionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val stress: Int,
    val anxiety: Int,
    val mood: Int,
    val hope: Int,
    val confidence: Int,
    val energy: Int,
    val productivity: Int,
    val sleep: Int,
    val social: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String
)
