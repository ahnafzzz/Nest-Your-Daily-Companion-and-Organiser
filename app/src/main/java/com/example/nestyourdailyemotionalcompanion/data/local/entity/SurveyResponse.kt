package com.example.nestyourdailyemotionalcompanion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "survey_responses")
data class SurveyResponse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val questionId: String,
    val response: String,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String
)
