package com.example.nestyourdailyemotionalcompanion.domain.repository

import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse

interface NestRepository {
    suspend fun sendMessage(conversationId: String, message: String): Result<NestMessageResponse>
    suspend fun organizeBrainDump(sourceText: String): Result<BrainDumpResponse>
}
