package com.odyssey.ui.chat

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.data.repository.AgentRepository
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
    private val providers: ProviderRepository,
    agentRepo: AgentRepository
) : ViewModel() {

    private val discussionId: String = checkNotNull(savedStateHandle["discussionId"])

    val title: StateFlow<String> = discussions.observeDiscussion(discussionId)
        .map { it?.title.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val messages: StateFlow<List<MessageWithAttachments>> = discussions.observeMessages(discussionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Peserta diskusi ini, berurutan. */
    val agents: StateFlow<List<AgentEntity>> = discussions.observeAgents(discussionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Semua agen yang ada; dipakai untuk nama pesan lama dan daftar pilihan peserta. */
    val allAgents: StateFlow<List<AgentEntity>> = agentRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private var job: Job? = null

    /** Menjalankan satu giliran (bisa beberapa agen berurutan); hanya satu giliran berjalan sekali waktu. */
    private fun launchTurn(block: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _generating.value = true
            try {
                block()
            } finally {
                _generating.value = false
            }
        }
    }

    /**
     * Mengirim pesan pengguna. Agen yang dipanggil dengan @Nama menjawab sesuai urutan sebutan;
     * @semua atau tanpa sebutan membuat semua peserta menjawab bergantian.
     */
    fun send(text: String) {
        val clean = text.trim()
        val peserta = agents.value
        if (clean.isEmpty() || peserta.isEmpty()) return
        launchTurn {
            discussions.addUserMessage(discussionId, clean)
            discussions.autoTitle(discussionId, clean)
            for (agent in pickTargets(clean, peserta)) respond(agent, peserta)
        }
    }

    /** Semua peserta menjawab lagi bergantian tanpa pesan baru, supaya agen bisa saling menanggapi. */
    fun nextRound() {
        val peserta = agents.value
        if (peserta.isEmpty() || messages.value.isEmpty()) return
        launchTurn {
            for (agent in peserta) respond(agent, peserta)
        }
    }

    /** Menghapus jawaban yang gagal lalu meminta agen yang sama menjawab lagi dari riwayat yang sama. */
    fun retry(messageId: String) {
        val peserta = agents.value
        val pemilik = messages.value.firstOrNull { it.message.id == messageId }?.message?.agentId
        val agent = peserta.firstOrNull { it.id == pemilik } ?: peserta.firstOrNull() ?: return
        launchTurn {
            discussions.deleteMessage(messageId)
            respond(agent, peserta)
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch { discussions.deleteMessage(messageId) }
    }

    fun setParticipants(agentIds: List<String>) {
        if (agentIds.isEmpty()) return
        viewModelScope.launch { discussions.setAgents(discussionId, agentIds) }
    }

    // ---------- Pemilihan target ----------

    private fun pickTargets(text: String, peserta: List<AgentEntity>): List<AgentEntity> {
        if (peserta.size <= 1) return peserta
        if (Regex("@(semua|all)(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            return peserta
        }
        val ditemukan = peserta.mapNotNull { agent ->
            val cocok = Regex(
                "@" + Regex.escape(agent.name) + "(?![\\p{L}\\p{N}_])",
                RegexOption.IGNORE_CASE
            ).find(text)
            cocok?.let { it.range to agent }
        }
        // Bila "@Ali" dan "@Ali Baba" sama-sama cocok pada posisi yang sama, yang lebih panjang menang.
        val tanpaTumpang = ditemukan.filter { (r, _) ->
            ditemukan.none { (o, _) ->
                o != r && o.first <= r.first && o.last >= r.last
            }
        }
        val urut = tanpaTumpang.sortedBy { it.first.first }.map { it.second }
        return urut.ifEmpty { peserta }
    }

    // ---------- Satu jawaban agen ----------

    private suspend fun respond(agent: AgentEntity, peserta: List<AgentEntity>) {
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
            messages = buildHistory(agent, peserta, messageId),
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

    /**
     * Riwayat dari sudut pandang [agent]: jawabannya sendiri menjadi ASSISTANT, sedangkan pengguna
     * dan agen lain menjadi USER dengan awalan [Nama] bila diskusi punya lebih dari satu peserta.
     */
    private suspend fun buildHistory(
        agent: AgentEntity,
        peserta: List<AgentEntity>,
        excludeId: String
    ): List<ChatMessage> {
        val grup = peserta.size > 1
        val nama = allAgents.value.associate { it.id to it.name }
        val out = mutableListOf<ChatMessage>()

        val sistem = buildString {
            append(agent.systemPrompt.trim())
            if (grup) {
                if (isNotEmpty()) append("\n\n")
                append(konteksGrup(agent, peserta))
            }
        }
        if (sistem.isNotBlank()) out.add(ChatMessage(Role.SYSTEM, sistem))

        for (item in discussions.history(discussionId)) {
            val m = item.message
            if (m.id == excludeId || m.status != MessageStatus.DONE || m.content.isBlank()) continue
            when (m.authorType) {
                AuthorType.USER ->
                    out.add(ChatMessage(Role.USER, if (grup) "[Pengguna] ${m.content}" else m.content))
                AuthorType.AGENT ->
                    if (m.agentId == agent.id) {
                        out.add(ChatMessage(Role.ASSISTANT, m.content))
                    } else {
                        val pengirim = nama[m.agentId] ?: "Agen lain"
                        out.add(ChatMessage(Role.USER, "[$pengirim] ${m.content}"))
                    }
                AuthorType.SYSTEM -> Unit
            }
        }

        // Beberapa penyedia menolak riwayat yang berakhir dengan jawaban asisten sendiri.
        if (out.lastOrNull()?.role == Role.ASSISTANT) {
            out.add(ChatMessage(Role.USER, "(Lanjutkan diskusi.)"))
        }
        return out
    }

    private fun konteksGrup(agent: AgentEntity, peserta: List<AgentEntity>): String {
        val lain = peserta.filter { it.id != agent.id }.joinToString(", ") { it.name }
        return "Kamu adalah ${agent.name}, salah satu peserta dalam diskusi grup bersama pengguna dan agen lain: $lain. " +
            "Pesan dari pengguna dan peserta lain ditulis dengan awalan [Nama]. " +
            "Jawablah hanya sebagai dirimu sendiri, tanpa menuliskan awalan namamu, " +
            "dan gunakan bahasa yang sama dengan pengguna."
    }

    private companion object {
        const val WRITE_INTERVAL_MS = 300L
    }
}
