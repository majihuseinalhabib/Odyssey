package com.odyssey.domain.model

/** Gaya API penyedia: menentukan bentuk permintaan dan cara membaca respons streaming. */
enum class ApiStyle { OPENAI_COMPATIBLE, ANTHROPIC, GEMINI }

data class ProviderInfo(
    val id: String,
    val name: String,
    val style: ApiStyle,
    val baseUrl: String,
    /** Hanya saran awal. Nama model sering berubah, jadi selalu bisa diubah pengguna. */
    val defaultModel: String,
    val keyUrl: String,
    /** Penyedia menerima berkas PDF langsung. */
    val supportsPdf: Boolean = false,
    /** Penyedia menerima rekaman suara langsung. */
    val supportsAudio: Boolean = false
)

object ProviderCatalog {
    val cloud: List<ProviderInfo> = listOf(
        ProviderInfo(
            id = ProviderId.GEMINI,
            name = "Google Gemini",
            style = ApiStyle.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            defaultModel = "gemini-2.5-flash",
            keyUrl = "aistudio.google.com/apikey",
            supportsPdf = true,
            supportsAudio = true
        ),
        ProviderInfo(
            id = ProviderId.OPENAI,
            name = "OpenAI",
            style = ApiStyle.OPENAI_COMPATIBLE,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
            keyUrl = "platform.openai.com/api-keys",
            supportsPdf = true
        ),
        ProviderInfo(
            id = ProviderId.ANTHROPIC,
            name = "Anthropic Claude",
            style = ApiStyle.ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            defaultModel = "claude-haiku-5-5",
            keyUrl = "console.anthropic.com/settings/keys",
            supportsPdf = true
        ),
        ProviderInfo(
            id = ProviderId.GROQ,
            name = "Groq",
            style = ApiStyle.OPENAI_COMPATIBLE,
            baseUrl = "https://api.groq.com/openai/v1",
            defaultModel = "llama-3.3-70b-versatile",
            keyUrl = "console.groq.com/keys"
        ),
        ProviderInfo(
            id = ProviderId.OPENROUTER,
            name = "OpenRouter",
            style = ApiStyle.OPENAI_COMPATIBLE,
            baseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "openrouter/auto",
            keyUrl = "openrouter.ai/keys",
            supportsPdf = true
        )
    )

    /** Model yang berjalan di HP sendiri; tanpa kunci API dan tanpa internet. */
    val local = ProviderInfo(
        id = ProviderId.LOCAL,
        name = "Di HP (lokal)",
        style = ApiStyle.OPENAI_COMPATIBLE,
        baseUrl = "",
        defaultModel = "",
        keyUrl = ""
    )

    val all: List<ProviderInfo> = cloud + local

    fun byId(id: String): ProviderInfo? = all.firstOrNull { it.id == id }
}
