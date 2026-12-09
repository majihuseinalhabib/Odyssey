package com.odyssey.domain.model

/** Siapa yang menulis sebuah pesan di ruang diskusi. */
enum class AuthorType { USER, AGENT, SYSTEM }

/** STREAMING: AI masih menulis. FAILED: gagal atau terputus. */
enum class MessageStatus { DONE, STREAMING, FAILED }

enum class AttachmentKind { IMAGE, DOCUMENT, CODE, AUDIO }

enum class AssetKind { IMAGE, DOCUMENT, CODE }

/** Penyedia model. Dipakai sebagai kunci di database dan di lapisan jaringan (Tahap 3). */
object ProviderId {
    const val GEMINI = "gemini"
    const val OPENAI = "openai"
    const val ANTHROPIC = "anthropic"
    const val GROQ = "groq"
    const val OPENROUTER = "openrouter"
    const val LOCAL = "local"
}
