package com.example.nestyourdailyemotionalcompanion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "events")
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val title: String,
    val description: String = "",
    val startAt: Long,
    val endAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)
