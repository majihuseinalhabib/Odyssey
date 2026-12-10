package com.odyssey.ui.chat

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.files.AttachmentException
import com.odyssey.data.files.AttachmentStorage
import com.odyssey.data.files.VoiceRecorder
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.data.repository.AgentRepository
import com.odyssey.data.repository.DiscussionRepository
import com.odyssey.data.repository.NewAttachment
import com.odyssey.data.repository.ProviderRepository
import com.odyssey.domain.model.AttachmentKind
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.ChatAttachment
import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatMessage
import com.odyssey.domain.model.ChatRequest
import com.odyssey.domain.model.GenerationParams
import com.odyssey.domain.model.MessageStatus
import com.odyssey.domain.model.ProviderCatalog
import com.odyssey.domain.model.Role
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lampiran yang sudah disalin ke penyimpanan aplikasi tetapi belum dikirim. */
data class PendingAttachment(
    val id: String,
    val kind: AttachmentKind,
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val discussions: DiscussionRepository,
    private val providers: ProviderRepository,
    private val storage: AttachmentStorage,
    private val voice: VoiceRecorder,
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

    // ---------- Lampiran dan rekaman suara ----------

    private val _pending = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pending: StateFlow<List<PendingAttachment>> = _pending.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** Detik rekaman yang sedang berjalan; null bila tidak merekam. */
    private val _recordingSeconds = MutableStateFlow<Int?>(null)
    val recordingSeconds: StateFlow<Int?> = _recordingSeconds.asStateFlow()

    private var recordFile: java.io.File? = null
    private var recordJob: Job? = null

    /** Menulis [isi] ke berkas pilihan pengguna (lewat pemilih berkas Android). */
    fun saveText(uri: Uri, isi: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    storage.writeText(uri, isi)
                    true
                } catch (e: java.io.IOException) {
                    false
                }
            }
            _notice.value = if (ok) "Berkas disimpan." else "Gagal menyimpan berkas."
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun postNotice(message: String) {
        _notice.value = message
    }

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            for (uri in uris) {
                if (_pending.value.size >= MAX_PENDING) {
                    _notice.value = "Paling banyak $MAX_PENDING lampiran per pesan."
                    break
                }
                try {
                    val stored = storage.import(uri)
                    _pending.update {
                        it + PendingAttachment(
                            UUID.randomUUID().toString(), stored.kind, stored.path,
                            stored.name, stored.mimeType, stored.sizeBytes
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AttachmentException) {
                    _notice.value = e.message
                } catch (e: Exception) {
                    _notice.value = "Lampiran tidak bisa dibaca."
                }
            }
        }
    }

    fun removePending(id: String) {
        val item = _pending.value.firstOrNull { it.id == id } ?: return
        _pending.update { list -> list.filterNot { it.id == id } }
        storage.delete(item.path)
    }

    fun startRecording() {
        if (_recordingSeconds.value != null || _generating.value) return
        if (_pending.value.size >= MAX_PENDING) {
            _notice.value = "Paling banyak $MAX_PENDING lampiran per pesan."
            return
        }
        val file = storage.newFile("aac")
        try {
            voice.start(file)
        } catch (e: Exception) {
            storage.delete(file.absolutePath)
            _notice.value = "Perekam suara tidak bisa dimulai. Pastikan mikrofon tidak dipakai aplikasi lain."
            return
        }
        recordFile = file
        _recordingSeconds.value = 0
        recordJob = viewModelScope.launch {
            while (true) {
                delay(1_000)
                val next = (_recordingSeconds.value ?: break) + 1
                _recordingSeconds.value = next
                if (next >= MAX_RECORD_SECONDS) {
                    stopRecording()
                    break
                }
            }
        }
    }

    fun stopRecording() {
        val file = recordFile ?: return
        val seconds = _recordingSeconds.value ?: 0
        recordJob?.cancel()
        recordJob = null
        recordFile = null
        _recordingSeconds.value = null
        val ok = voice.stop()
        if (!ok || !file.exists() || file.length() == 0L) {
            storage.delete(file.absolutePath)
            _notice.value = "Rekaman terlalu singkat."
            return
        }
        val menit = seconds / 60
        val detik = seconds % 60
        _pending.update {
            it + PendingAttachment(
                UUID.randomUUID().toString(), AttachmentKind.AUDIO, file.absolutePath,
                "Rekaman suara $menit:${detik.toString().padStart(2, '0')}", "audio/aac", file.length()
            )
        }
    }

    fun cancelRecording() {
        val file = recordFile ?: return
        recordJob?.cancel()
        recordJob = null
        recordFile = null
        _recordingSeconds.value = null
        voice.stop()
        storage.delete(file.absolutePath)
    }

    override fun onCleared() {
        recordJob?.cancel()
        recordFile?.let {
            voice.stop()
            storage.delete(it.absolutePath)
        }
        // Lampiran yang belum terkirim tidak punya pemilik lagi.
        _pending.value.forEach { storage.delete(it.path) }
        super.onCleared()
    }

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
        val lampiran = _pending.value
        if ((clean.isEmpty() && lampiran.isEmpty()) || peserta.isEmpty()) return
        if (_recordingSeconds.value != null || job?.isActive == true) return
        launchTurn {
            val baru = lampiran.map { NewAttachment(it.kind, it.path, it.name, it.mimeType, it.sizeBytes) }
            discussions.addUserMessage(discussionId, clean, baru)
            // Berkas kini dimiliki pesan; sisa daftar tunggu dikosongkan tanpa menghapus berkas.
            _pending.value = emptyList()
            discussions.autoTitle(discussionId, clean.ifEmpty { lampiran.first().name })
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
                if (agent.providerId == "local") {
                    "Belum ada model di HP. Buka Pengaturan, bagian Model di HP, lalu unduh atau impor model."
                } else {
                    "Kunci API $nama belum diisi. Buka Pengaturan, isi kunci, lalu coba lagi."
                }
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

        val riwayat = withContext(Dispatchers.IO) { discussions.history(discussionId) }
        // Hanya beberapa pesan pengguna terakhir yang membawa berkas biner; sisanya diganti keterangan.
        val idMedia = riwayat
            .filter { it.message.authorType == AuthorType.USER && it.attachments.any(::isBinary) }
            .takeLast(MAX_MEDIA_MESSAGES)
            .map { it.message.id }
            .toSet()

        for (item in riwayat) {
            val m = item.message
            if (m.id == excludeId || m.status != MessageStatus.DONE) continue
            if (m.content.isBlank() && item.attachments.isEmpty()) continue
            when (m.authorType) {
                AuthorType.USER -> {
                    val awalan = if (grup) "[Pengguna] " else ""
                    val (teks, media) = withContext(Dispatchers.IO) {
                        composeUser(m.content, item.attachments, m.id in idMedia)
                    }
                    out.add(ChatMessage(Role.USER, awalan + teks, media))
                }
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

    private fun isBinary(a: com.odyssey.data.local.entity.AttachmentEntity): Boolean =
        a.kind == AttachmentKind.IMAGE || a.kind == AttachmentKind.AUDIO || a.mimeType == "application/pdf"

    /** Teks pesan pengguna ditambah isi berkas teks/kode; gambar, PDF, dan suara dikembalikan sebagai lampiran biner. */
    private fun composeUser(
        content: String,
        lampiran: List<com.odyssey.data.local.entity.AttachmentEntity>,
        sertakanMedia: Boolean
    ): Pair<String, List<ChatAttachment>> {
        val teks = StringBuilder(content)
        val media = mutableListOf<ChatAttachment>()
        for (a in lampiran) {
            if (isBinary(a)) {
                if (!sertakanMedia) {
                    teks.append("\n\n[Lampiran \"${a.displayName}\" sudah tidak disertakan lagi karena percakapan sudah panjang.]")
                    continue
                }
                try {
                    media.add(ChatAttachment(a.kind, a.mimeType, a.displayName, storage.readBytes(a.uri)))
                } catch (e: java.io.IOException) {
                    teks.append("\n\n[Lampiran \"${a.displayName}\" tidak ditemukan.]")
                }
            } else {
                try {
                    val (isi, terpotong) = storage.readText(a.uri, MAX_TEXT_CHARS)
                    teks.append("\n\n").append(blokBerkas(a.displayName, isi, terpotong))
                } catch (e: java.io.IOException) {
                    teks.append("\n\n[Lampiran \"${a.displayName}\" tidak ditemukan.]")
                }
            }
        }
        return teks.toString().trim() to media
    }

    /** Pagar kode dibuat lebih panjang daripada deret backtick terpanjang di dalam isi berkas. */
    private fun blokBerkas(nama: String, isi: String, terpotong: Boolean): String {
        val terpanjang = Regex("`+").findAll(isi).maxOfOrNull { it.value.length } ?: 0
        val pagar = "`".repeat(maxOf(3, terpanjang + 1))
        val catatan = if (terpotong) "\n[Isi berkas dipotong karena terlalu panjang.]" else ""
        return "Berkas \"$nama\":\n$pagar\n$isi\n$pagar$catatan"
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
        const val MAX_PENDING = 6
        const val MAX_RECORD_SECONDS = 300
        const val MAX_MEDIA_MESSAGES = 4
        const val MAX_TEXT_CHARS = 200_000
    }
}
