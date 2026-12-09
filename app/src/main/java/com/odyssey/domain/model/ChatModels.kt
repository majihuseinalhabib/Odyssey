package com.odyssey.domain.model

enum class Role { SYSTEM, USER, ASSISTANT }

data class ChatMessage(
    val role: Role,
    val content: String
)

data class GenerationParams(
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val topP: Float = 1.0f
)

data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val params: GenerationParams = GenerationParams()
)

sealed interface ChatChunk {
    data class Delta(val text: String) : ChatChunk
    data object Done : ChatChunk
    data class Failure(val message: String) : ChatChunk
}
