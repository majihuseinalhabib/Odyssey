package com.odyssey.engine

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.odyssey.data.files.LocalModelStore
import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatMessage
import com.odyssey.domain.model.ChatRequest
import com.odyssey.domain.model.Role
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Memegang satu mesin LiteRT-LM yang dimuat dari berkas model. Memuat model memakan RAM besar
 * (beberapa GB), jadi mesin dilepas otomatis setelah beberapa menit tidak dipakai.
 */
@Singleton
class LocalEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: Engine? = null
    private var loadedPath: String? = null
    private var idleJob: Job? = null

    suspend fun <T> use(path: String, block: suspend (Engine) -> T): T {
        idleJob?.cancel()
        try {
            return mutex.withLock {
                val e = withContext(Dispatchers.Default) { ensure(path) }
                block(e)
            }
        } finally {
            idleJob = scope.launch {
                delay(IDLE_MS)
                release()
            }
        }
    }

    private fun ensure(path: String): Engine {
        val current = engine
        if (current != null && loadedPath == path) return current
        closeEngine()
        val config = EngineConfig(
            modelPath = path,
            backend = Backend.CPU(),
            cacheDir = context.cacheDir.path
        )
        val fresh = Engine(config)
        fresh.initialize()
        engine = fresh
        loadedPath = path
        return fresh
    }

    suspend fun release() {
        mutex.withLock { closeEngine() }
    }

    private fun closeEngine() {
        runCatching { engine?.close() }
        engine = null
        loadedPath = null
    }

    private companion object {
        const val IDLE_MS = 5 * 60_000L
    }
}

/** Menjalankan model langsung di HP lewat LiteRT-LM. Tanpa internet dan tanpa kunci API. */
@Singleton
class LocalLlmProvider @Inject constructor(
    private val store: LocalModelStore,
    private val engine: LocalEngine
) : LlmProvider {

    override val id: String = "local"

    override suspend fun isAvailable(): Boolean = store.hasModels()

    override fun streamChat(request: ChatRequest): Flow<ChatChunk> = channelFlow {
        val path = store.path(request.model)
        if (path == null) {
            send(ChatChunk.Failure("Model \"${request.model}\" tidak ada di HP. Unduh atau impor di Pengaturan."))
            return@channelFlow
        }

        val system = request.messages.filter { it.role == Role.SYSTEM }
            .joinToString("\n\n") { it.content }.trim()
        val turns = merged(request.messages)
        val last = turns.lastOrNull()
        if (last == null || last.role != Role.USER) {
            send(ChatChunk.Failure("Tidak ada pesan untuk dijawab."))
            return@channelFlow
        }
        val history = turns.dropLast(1).map {
            if (it.role == Role.USER) Message.user(it.content) else Message.model(it.content)
        }
        val params = request.params

        try {
            engine.use(path) { e ->
                val config = ConversationConfig(
                    systemInstruction = Contents.of(system.ifBlank { "Kamu adalah asisten yang membantu." }),
                    initialMessages = history,
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = params.topP.toDouble(),
                        temperature = params.temperature.toDouble()
                    )
                )
                e.createConversation(config).use { conversation ->
                    var failure: String? = null
                    conversation.sendMessageAsync(last.content)
                        .catch { failure = it.message ?: "Model lokal gagal menjawab." }
                        .collect { send(ChatChunk.Delta(it.toString())) }
                    if (failure != null) send(ChatChunk.Failure(failure!!)) else send(ChatChunk.Done)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            send(ChatChunk.Failure("RAM HP tidak cukup untuk model ini. Tutup aplikasi lain atau pakai model lebih kecil."))
        } catch (e: Throwable) {
            send(ChatChunk.Failure("Model lokal gagal dimuat: ${e.message ?: e.javaClass.simpleName}"))
        }
    }.flowOn(Dispatchers.Default)

    /** Giliran sejenis digabung, lampiran diganti catatan (model lokal hanya membaca teks), dan diawali pengguna. */
    private fun merged(messages: List<ChatMessage>): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        for (m in messages) {
            if (m.role == Role.SYSTEM) continue
            val notes = m.attachments.joinToString("\n") {
                "[Lampiran \"${it.name}\" tidak dikirim: model lokal hanya membaca teks.]"
            }
            val text = listOf(m.content, notes).filter { it.isNotBlank() }.joinToString("\n\n")
            if (text.isBlank()) continue
            val last = out.lastOrNull()
            if (last != null && last.role == m.role) {
                out[out.lastIndex] = last.copy(content = last.content + "\n\n" + text, attachments = emptyList())
            } else {
                out.add(m.copy(content = text, attachments = emptyList()))
            }
        }
        while (out.firstOrNull()?.role == Role.ASSISTANT) out.removeAt(0)
        return out
    }
}
