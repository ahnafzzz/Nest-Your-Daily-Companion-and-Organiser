package com.example.nestyourdailyemotionalcompanion.data.repository

import com.example.nestyourdailyemotionalcompanion.data.remote.NestApi
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository

class NestRepositoryImpl(private val api: NestApi) : NestRepository {
    override suspend fun sendMessage(
        conversationId: String,
        message: String
    ): Result<NestMessageResponse> = runCatching {
        api.sendNestMessage(NestMessageRequest(conversationId, message))
    }

    override suspend fun organizeBrainDump(sourceText: String): Result<BrainDumpResponse> =
        runCatching { api.organizeBrainDump(BrainDumpRequest(sourceText)) }
}
