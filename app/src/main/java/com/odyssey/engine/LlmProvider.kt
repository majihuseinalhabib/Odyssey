package com.odyssey.engine

import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatRequest
import kotlinx.coroutines.flow.Flow

/**
 * Satu antarmuka untuk semua sumber AI (cloud BYOK maupun on-device),
 * sehingga ruang diskusi tidak perlu tahu model berasal dari mana.
 * Implementasi dibuat di Tahap 3 (cloud) dan Tahap 9 (lokal).
 */
interface LlmProvider {
    val id: String
    suspend fun isAvailable(): Boolean
    fun streamChat(request: ChatRequest): Flow<ChatChunk>
}
