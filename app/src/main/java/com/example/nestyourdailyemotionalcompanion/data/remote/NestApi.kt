package com.example.nestyourdailyemotionalcompanion.data.remote

import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.http.POST

interface NestApi {
    @GET("api/v1/health")
    suspend fun getHealth(): HealthResponse

    @GET("api/v1/hello")
    suspend fun getHello(): HelloResponse

    @POST("api/v1/nest/message")
    suspend fun sendNestMessage(@Body request: NestMessageRequest): NestMessageResponse

    @POST("api/v1/nest/brain-dump")
    suspend fun organizeBrainDump(@Body request: BrainDumpRequest): BrainDumpResponse

    companion object {
        const val BASE_URL_EMULATOR = "http://10.0.2.2:8000/"
        const val BASE_URL_LOCAL = "http://192.168.1.100:8000/" // Example LAN IP
    }
}
