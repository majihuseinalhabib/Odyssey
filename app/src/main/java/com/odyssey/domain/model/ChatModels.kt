package com.odyssey.domain.model

enum class Role { SYSTEM, USER, ASSISTANT }

/** Lampiran yang dikirim apa adanya ke penyedia: gambar, PDF, atau rekaman suara. */
class ChatAttachment(
    val kind: AttachmentKind,
    val mimeType: String,
    val name: String,
    val bytes: ByteArray
)

data class ChatMessage(
    val role: Role,
    val content: String,
    val attachments: List<ChatAttachment> = emptyList()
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
