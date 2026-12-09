package com.odyssey.ui.chat

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.data.repository.DiscussionRepository
import com.odyssey.data.repository.ProviderRepository
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatMessage
import com.odyssey.domain.model.ChatRequest
import com.odyssey.domain.model.GenerationParams
import com.odyssey.domain.model.MessageStatus
import com.odyssey.domain.model.ProviderCatalog
import com.odyssey.domain.model.Role
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val discussions: DiscussionRepository,
    private val providers: ProviderRepository
) : ViewModel() {

    private val discussionId: String = checkNotNull(savedStateHandle["discussionId"])

    val title: StateFlow<String> = discussions.observeDiscussion(discussionId)
        .map { it?.title.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val messages: StateFlow<List<MessageWithAttachments>> = discussions.observeMessages(discussionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val agents: StateFlow<List<AgentEntity>> = discussions.observeAgents(discussionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private var job: Job? = null

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || job?.isActive == true) return
        val agent = agents.value.firstOrNull() ?: return
        job = viewModelScope.launch {
            _generating.value = true
            try {
                discussions.addUserMessage(discussionId, clean)
                discussions.autoTitle(discussionId, clean)
                respond(agent)
            } finally {
                _generating.value = false
            }
        }
    }

    /** Menghapus jawaban yang gagal lalu meminta jawaban baru dari riwayat yang sama. */
    fun retry(messageId: String) {
        if (job?.isActive == true) return
        val agent = agents.value.firstOrNull() ?: return
        job = viewModelScope.launch {
            _generating.value = true
            try {
                discussions.deleteMessage(messageId)
                respond(agent)
            } finally {
                _generating.value = false
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch { discussions.deleteMessage(messageId) }
    }

    private suspend fun respond(agent: AgentEntity) {
        val messageId = discussions.startAgentMessage(discussionId, agent.id)
        val provider = providers.provider(agent.providerId)
        if (provider == null) {
            val nama = ProviderCatalog.byId(agent.providerId)?.name ?: agent.providerId
            discussions.updateMessage(
                messageId, "", MessageStatus.FAILED,
                "Kunci API $nama belum diisi. Buka Pengaturan, isi kunci, lalu coba lagi."
            )
            return
        }

        val request = ChatRequest(
            model = agent.modelId,
            messages = buildHistory(agent, messageId),
            params = GenerationParams(agent.temperature, agent.maxTokens, agent.topP)
        )

        val text = StringBuilder()
        var error: String? = null
        var lastWrite = 0L
        try {
            provider.streamChat(request).collect { chunk ->
                when (chunk) {
                    is ChatChunk.Delta -> {
                        text.append(chunk.text)
                        // Tulis ke database paling sering tiap 0,3 detik agar layar mulus.
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastWrite >= WRITE_INTERVAL_MS) {
                            lastWrite = now
                            discussions.updateMessage(messageId, text.toString(), MessageStatus.STREAMING)
                        }
                    }
                    is ChatChunk.Failure -> error = chunk.message
                    ChatChunk.Done -> Unit
                }
            }
        } catch (e: CancellationException) {
            // Dibatalkan pengguna atau layar ditutup: simpan jawaban sebagian, atau buang bila kosong.
            withContext(NonCancellable) {
                if (text.isNotBlank()) {
                    discussions.updateMessage(messageId, text.toString(), MessageStatus.DONE)
                } else {
                    discussions.deleteMessage(messageId)
                }
            }
            throw e
        }

        val hasil = text.toString()
        when {
            error != null -> discussions.updateMessage(messageId, hasil, MessageStatus.FAILED, error)
            hasil.isBlank() -> discussions.updateMessage(
                messageId, "", MessageStatus.FAILED,
                "Penyedia tidak mengirim jawaban. Coba lagi, atau ganti model di pengaturan agen."
            )
            else -> discussions.updateMessage(messageId, hasil, MessageStatus.DONE)
        }
    }

    private suspend fun buildHistory(agent: AgentEntity, excludeId: String): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        if (agent.systemPrompt.isNotBlank()) out.add(ChatMessage(Role.SYSTEM, agent.systemPrompt))
        for (item in discussions.history(discussionId)) {
            val m = item.message
            if (m.id == excludeId || m.status != MessageStatus.DONE) continue
            when (m.authorType) {
                AuthorType.USER -> out.add(ChatMessage(Role.USER, m.content))
                AuthorType.AGENT -> out.add(ChatMessage(Role.ASSISTANT, m.content))
                AuthorType.SYSTEM -> Unit
            }
        }
        return out
    }

    private companion object {
        const val WRITE_INTERVAL_MS = 300L
    }
}
