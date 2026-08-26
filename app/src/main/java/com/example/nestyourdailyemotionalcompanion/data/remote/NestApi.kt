package com.example.nestyourdailyemotionalcompanion.data.remote

import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url

interface NestApi {
    @GET
    suspend fun getHealth(@Url url: String): HealthResponse

    @GET("api/v1/hello")
    suspend fun getHello(): HelloResponse

    @POST
    suspend fun sendNestMessage(@Url url: String, @Body request: NestMessageRequest): NestMessageResponse

    @POST
    suspend fun organizeBrainDump(@Url url: String, @Body request: BrainDumpRequest): BrainDumpResponse

    companion object {
        const val BASE_URL_EMULATOR = "http://10.0.2.2:8000/"
    }
}
