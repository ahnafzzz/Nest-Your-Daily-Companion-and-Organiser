package com.example.nestyourdailyemotionalcompanion.data.remote

import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import okhttp3.RequestBody
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.Response

interface NestApi {
    @GET
    suspend fun getHealth(@Url url: String): HealthResponse

    @POST
    suspend fun sendNestMessage(@Url url: String, @Body request: NestMessageRequest): NestMessageResponse

    @POST
    suspend fun organizeBrainDump(@Url url: String, @Body request: BrainDumpRequest): BrainDumpResponse

    @Multipart
    @POST
    suspend fun transcribeVoice(@Url url: String, @Part audio: MultipartBody.Part): TranscriptionResponse

    @POST
    suspend fun synthesizeVoice(@Url url: String, @Body request: SynthesisRequest): ResponseBody

    @Multipart
    @POST
    suspend fun sendVoiceTurn(
        @Url url: String,
        @Part("conversation_id") conversationId: RequestBody,
        @Part("client_request_id") clientRequestId: RequestBody,
        @Part("transcript") transcript: RequestBody?,
        @Part audio: MultipartBody.Part?
    ): Response<VoiceTurnResponse>

    @POST
    suspend fun startVoiceSession(@Url url: String): VoiceSessionResponse

    @POST
    suspend fun endVoiceSession(@Url url: String): VoiceSessionResponse

    @POST
    suspend fun analyzeConversation(
        @Url url: String,
        @Body request: SessionAnalysisRequest
    ): SessionAnalysisTriggerResponse

    @GET
    suspend fun getSessionCandidates(@Url url: String): List<SessionCandidateDto>

    @POST
    suspend fun updateSessionCandidate(
        @Url url: String,
        @Body request: SessionCandidateStateRequest
    ): SessionCandidateDto

    @GET
    suspend fun getSessionInsights(@Url url: String): ConversationInsightsResponse

    @GET
    suspend fun getFeed(@Url url: String): FeedResponse

}
