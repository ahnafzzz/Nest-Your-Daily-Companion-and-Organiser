package com.example.nestyourdailyemotionalcompanion.data.remote

import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.http.Multipart
import retrofit2.http.Part

interface NestApi {
    @GET
    suspend fun getHealth(@Url url: String): HealthResponse

    @GET("api/v1/hello")
    suspend fun getHello(): HelloResponse

    @POST
    suspend fun sendNestMessage(@Url url: String, @Body request: NestMessageRequest): NestMessageResponse

    @POST
    suspend fun organizeBrainDump(@Url url: String, @Body request: BrainDumpRequest): BrainDumpResponse

    @Multipart
    @POST
    suspend fun transcribeVoice(@Url url: String, @Part audio: MultipartBody.Part): TranscriptionResponse

    @POST
    suspend fun synthesizeVoice(@Url url: String, @Body request: SynthesisRequest): ResponseBody

    companion object {
        const val BASE_URL_EMULATOR = "http://10.0.2.2:8000/"
    }
}
