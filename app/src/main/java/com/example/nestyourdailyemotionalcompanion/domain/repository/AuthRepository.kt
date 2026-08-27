package com.example.nestyourdailyemotionalcompanion.domain.repository

import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUserUid: String?
    val currentDisplayName: String? get() = null
    val currentEmail: String? get() = null
    val currentUserCreatedAt: Long? get() = null
    val authState: Flow<String?>
    suspend fun login(email: String, password: String): Result<Unit>
    suspend fun register(email: String, password: String): Result<Unit>
    suspend fun logout()
}
