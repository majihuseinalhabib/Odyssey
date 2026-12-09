package com.odyssey.data.repository

import android.content.Context
import com.odyssey.data.remote.CloudLlmProvider
import com.odyssey.data.secure.ApiKeyStore
import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatMessage
import com.odyssey.domain.model.ChatRequest
import com.odyssey.domain.model.GenerationParams
import com.odyssey.domain.model.ProviderCatalog
import com.odyssey.domain.model.Role
import com.odyssey.engine.LlmProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

sealed interface ProviderTestResult {
    data object Ok : ProviderTestResult
    data class Gagal(val pesan: String) : ProviderTestResult
}

/** Satu pintu untuk kunci API, model bawaan, dan pembuatan [LlmProvider] per penyedia. */
@Singleton
class ProviderRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val keys: ApiKeyStore,
    private val client: OkHttpClient
) {
    private val prefs = context.getSharedPreferences("odyssey_provider", Context.MODE_PRIVATE)

    fun hasKey(providerId: String): Boolean = keys.has(providerId)

    fun saveKey(providerId: String, key: String) = keys.put(providerId, key.trim())

    fun deleteKey(providerId: String) = keys.remove(providerId)

    fun model(providerId: String): String =
        prefs.getString("model_$providerId", null)?.takeIf { it.isNotBlank() }
            ?: ProviderCatalog.byId(providerId)?.defaultModel.orEmpty()

    fun setModel(providerId: String, model: String) {
        prefs.edit().putString("model_$providerId", model.trim()).apply()
    }

    /** Null bila penyedia tidak dikenal atau kunci belum diisi. */
    fun provider(providerId: String): LlmProvider? {
        val info = ProviderCatalog.byId(providerId) ?: return null
        val key = keys.get(providerId) ?: return null
        return CloudLlmProvider(info, key, client)
    }

    /** Mengirim satu permintaan sangat kecil untuk memastikan kunci dan nama model benar. */
    suspend fun test(providerId: String): ProviderTestResult = withContext(Dispatchers.IO) {
        val provider = provider(providerId)
            ?: return@withContext ProviderTestResult.Gagal("Kunci API belum diisi.")
        val request = ChatRequest(
            model = model(providerId),
            messages = listOf(ChatMessage(Role.USER, "Balas hanya dengan kata: OK")),
            params = GenerationParams(temperature = 1.0f, maxTokens = 32)
        )
        val chunks = provider.streamChat(request).toList()
        val gagal = chunks.filterIsInstance<ChatChunk.Failure>().firstOrNull()
        if (gagal != null) ProviderTestResult.Gagal(gagal.message) else ProviderTestResult.Ok
    }
}
