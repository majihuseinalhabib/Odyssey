package com.odyssey.data.remote

import android.util.Base64
import com.odyssey.domain.model.ApiStyle
import com.odyssey.domain.model.AttachmentKind
import com.odyssey.domain.model.ChatAttachment
import com.odyssey.domain.model.ChatChunk
import com.odyssey.domain.model.ChatMessage
import com.odyssey.domain.model.ChatRequest
import com.odyssey.domain.model.ProviderId
import com.odyssey.domain.model.ProviderInfo
import com.odyssey.domain.model.Role
import com.odyssey.engine.LlmProvider
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private sealed interface Parsed {
    data class Text(val text: String) : Parsed
    data object Finish : Parsed
    data class Error(val message: String) : Parsed
    data object Skip : Parsed
}

/**
 * Penyedia AI cloud dengan kunci API milik pengguna. Satu kelas melayani semua penyedia;
 * perbedaan bentuk permintaan dan respons ditentukan oleh [ProviderInfo.style].
 * Respons dibaca sebagai stream (Server-Sent Events) dan dikirim potongan demi potongan.
 */
class CloudLlmProvider(
    private val info: ProviderInfo,
    private val apiKey: String,
    private val client: OkHttpClient
) : LlmProvider {

    override val id: String = info.id

    override suspend fun isAvailable(): Boolean = apiKey.isNotBlank()

    override fun streamChat(request: ChatRequest): Flow<ChatChunk> = channelFlow {
        val call = client.newCall(buildHttpRequest(request))
        // Bila pengumpul berhenti (misalnya tombol Batal), sambungan ke penyedia ikut diputus.
        val handle = coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val body = try { response.body?.string().orEmpty() } catch (e: IOException) { "" }
                    send(ChatChunk.Failure(describeHttpError(response.code, body)))
                    return@channelFlow
                }
                val source = response.body?.source()
                if (source == null) {
                    send(ChatChunk.Failure("Respons kosong dari ${info.name}."))
                    return@channelFlow
                }
                var finished = false
                while (!finished) {
                    ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    when (val parsed = parse(data)) {
                        is Parsed.Text -> if (parsed.text.isNotEmpty()) send(ChatChunk.Delta(parsed.text))
                        Parsed.Finish -> finished = true
                        is Parsed.Error -> {
                            send(ChatChunk.Failure(scrub(parsed.message)))
                            return@channelFlow
                        }
                        Parsed.Skip -> Unit
                    }
                }
            }
            send(ChatChunk.Done)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (isActive) {
                val pesan = if (e is SocketTimeoutException) {
                    "Waktu tunggu ke ${info.name} habis. Periksa koneksi internet."
                } else {
                    "Tidak bisa terhubung ke ${info.name}. Periksa koneksi internet."
                }
                send(ChatChunk.Failure(pesan))
            }
        } finally {
            handle?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    // ---------- Permintaan ----------

    /** Model Groq yang bisa membaca gambar; model teks Groq menolak pesan berisi gambar. */
    private fun canSend(a: ChatAttachment, model: String): Boolean = when {
        a.kind == AttachmentKind.IMAGE ->
            info.id != ProviderId.GROQ ||
                Regex("vision|llama-4|scout|maverick", RegexOption.IGNORE_CASE).containsMatchIn(model)
        else -> supported(a)
    }

    /** Lampiran yang tidak bisa dikirim ke model ini dipindah menjadi catatan di teks pesan. */
    private fun prepare(req: ChatRequest): ChatRequest = req.copy(
        messages = req.messages.map { m ->
            val (ok, no) = m.attachments.partition { canSend(it, req.model) }
            if (no.isEmpty()) m else {
                val notes = no.joinToString("\n") {
                    "[Lampiran \"${it.name}\" tidak dikirim karena model ${req.model} di ${info.name} belum mendukung ${label(it)}.]"
                }
                m.copy(
                    content = listOf(m.content, notes).filter { t -> t.isNotBlank() }.joinToString("\n\n"),
                    attachments = ok
                )
            }
        }
    )

    private fun buildHttpRequest(original: ChatRequest): Request {
        val req = prepare(original)
        val json = "application/json; charset=utf-8".toMediaType()
        val builder = Request.Builder().header("Accept", "text/event-stream")
        return when (info.style) {
            ApiStyle.OPENAI_COMPATIBLE -> builder
                .url("${info.baseUrl}/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("X-Title", "Odyssey")
                .post(openAiBody(req).toString().toRequestBody(json))
                .build()

            ApiStyle.ANTHROPIC -> builder
                .url("${info.baseUrl}/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .post(anthropicBody(req).toString().toRequestBody(json))
                .build()

            ApiStyle.GEMINI -> builder
                .url("${info.baseUrl}/models/${req.model.removePrefix("models/")}:streamGenerateContent?alt=sse")
                .header("x-goog-api-key", apiKey)
                .post(geminiBody(req).toString().toRequestBody(json))
                .build()
        }
    }

    private fun openAiBody(req: ChatRequest): JSONObject {
        val messages = JSONArray()
        val system = systemText(req.messages)
        if (system.isNotEmpty()) messages.put(turn("system", system))
        mergedTurns(req.messages).forEach { messages.put(openAiTurn(it)) }

        return JSONObject().apply {
            put("model", req.model)
            put("messages", messages)
            put("stream", true)
            put("temperature", req.params.temperature)
            if (req.params.topP < 1f) put("top_p", req.params.topP)
            // OpenAI memakai nama parameter baru; penyedia lain masih memakai max_tokens.
            put(if (info.id == ProviderId.OPENAI) "max_completion_tokens" else "max_tokens", req.params.maxTokens)
        }
    }

    private fun anthropicBody(req: ChatRequest): JSONObject {
        val messages = JSONArray()
        mergedTurns(req.messages).forEach { messages.put(anthropicTurn(it)) }
        val system = systemText(req.messages)

        return JSONObject().apply {
            put("model", req.model)
            put("max_tokens", req.params.maxTokens)
            put("stream", true)
            if (system.isNotEmpty()) put("system", system)
            put("messages", messages)
            // Anthropic membatasi temperature 0..1 dan tidak menerima temperature bersama top_p di model baru.
            put("temperature", req.params.temperature.coerceIn(0f, 1f))
        }
    }

    private fun geminiBody(req: ChatRequest): JSONObject {
        val contents = JSONArray()
        mergedTurns(req.messages).forEach { contents.put(geminiTurn(it)) }
        val config = JSONObject().apply {
            put("temperature", req.params.temperature)
            put("maxOutputTokens", req.params.maxTokens)
            if (req.params.topP < 1f) put("topP", req.params.topP)
        }
        val body = JSONObject().put("contents", contents).put("generationConfig", config)
        val system = systemText(req.messages)
        if (system.isNotEmpty()) {
            body.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
            )
        }
        return body
    }

    private fun turn(role: String, content: String): JSONObject =
        JSONObject().put("role", role).put("content", content)

    // ---------- Lampiran ----------

    private fun supported(a: ChatAttachment): Boolean = when {
        a.kind == AttachmentKind.IMAGE -> true
        a.kind == AttachmentKind.AUDIO -> info.supportsAudio
        a.mimeType == "application/pdf" -> info.supportsPdf
        else -> false
    }

    private fun label(a: ChatAttachment): String = when {
        a.kind == AttachmentKind.IMAGE -> "gambar"
        a.kind == AttachmentKind.AUDIO -> "suara"
        else -> "PDF"
    }

    /** Teks pesan ditambah catatan untuk lampiran yang tidak bisa dikirim ke penyedia ini. */
    private fun textWithNotes(m: ChatMessage): String {
        val notes = m.attachments.filterNot(::supported).joinToString("\n") {
            "[Lampiran \"${it.name}\" tidak dikirim karena ${info.name} belum mendukung ${label(it)}.]"
        }
        return listOf(m.content, notes).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private fun b64(a: ChatAttachment): String = Base64.encodeToString(a.bytes, Base64.NO_WRAP)

    private fun dataUri(a: ChatAttachment): String = "data:${a.mimeType};base64,${b64(a)}"

    private fun openAiTurn(m: ChatMessage): JSONObject {
        val role = if (m.role == Role.USER) "user" else "assistant"
        val media = if (m.role == Role.USER) m.attachments.filter(::supported) else emptyList()
        val text = textWithNotes(m)
        if (media.isEmpty()) return turn(role, text)
        val parts = JSONArray()
        if (text.isNotBlank()) parts.put(JSONObject().put("type", "text").put("text", text))
        media.forEach { a ->
            if (a.kind == AttachmentKind.IMAGE) {
                parts.put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", dataUri(a)))
                )
            } else {
                parts.put(
                    JSONObject().put("type", "file").put(
                        "file",
                        JSONObject().put("filename", a.name).put("file_data", dataUri(a))
                    )
                )
            }
        }
        return JSONObject().put("role", role).put("content", parts)
    }

    private fun anthropicTurn(m: ChatMessage): JSONObject {
        val role = if (m.role == Role.USER) "user" else "assistant"
        val media = if (m.role == Role.USER) m.attachments.filter(::supported) else emptyList()
        val text = textWithNotes(m)
        if (media.isEmpty()) return turn(role, text)
        val parts = JSONArray()
        media.forEach { a ->
            val source = JSONObject().put("type", "base64").put("media_type", a.mimeType).put("data", b64(a))
            val type = if (a.kind == AttachmentKind.IMAGE) "image" else "document"
            parts.put(JSONObject().put("type", type).put("source", source))
        }
        if (text.isNotBlank()) parts.put(JSONObject().put("type", "text").put("text", text))
        return JSONObject().put("role", role).put("content", parts)
    }

    private fun geminiTurn(m: ChatMessage): JSONObject {
        val parts = JSONArray()
        val media = if (m.role == Role.USER) m.attachments.filter(::supported) else emptyList()
        media.forEach { a ->
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject().put("mimeType", a.mimeType).put("data", b64(a))
                )
            )
        }
        val text = textWithNotes(m)
        if (text.isNotBlank() || parts.length() == 0) parts.put(JSONObject().put("text", text))
        return JSONObject().put("role", if (m.role == Role.USER) "user" else "model").put("parts", parts)
    }

    private fun systemText(messages: List<ChatMessage>): String =
        messages.filter { it.role == Role.SYSTEM }.joinToString("\n\n") { it.content }.trim()

    /** Giliran berurutan dari peran yang sama digabung, dan percakapan selalu diawali pengguna (syarat Anthropic dan Gemini). */
    private fun mergedTurns(messages: List<ChatMessage>): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        for (m in messages) {
            if (m.role == Role.SYSTEM || (m.content.isBlank() && m.attachments.isEmpty())) continue
            val last = out.lastOrNull()
            if (last != null && last.role == m.role) {
                out[out.lastIndex] = last.copy(
                    content = listOf(last.content, m.content).filter { it.isNotBlank() }.joinToString("\n\n"),
                    attachments = last.attachments + m.attachments
                )
            } else {
                out.add(m)
            }
        }
        while (out.firstOrNull()?.role == Role.ASSISTANT) out.removeAt(0)
        return out
    }

    // ---------- Respons ----------

    private fun parse(data: String): Parsed = try {
        when (info.style) {
            ApiStyle.OPENAI_COMPATIBLE -> parseOpenAi(data)
            ApiStyle.ANTHROPIC -> parseAnthropic(data)
            ApiStyle.GEMINI -> parseGemini(data)
        }
    } catch (e: JSONException) {
        Parsed.Skip
    }

    private fun parseOpenAi(data: String): Parsed {
        if (data == "[DONE]") return Parsed.Finish
        val json = JSONObject(data)
        json.optJSONObject("error")?.let {
            return Parsed.Error(it.optString("message", "Kesalahan dari ${info.name}."))
        }
        val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
            ?: return Parsed.Skip
        if (delta.isNull("content")) return Parsed.Skip
        return Parsed.Text(delta.optString("content", ""))
    }

    private fun parseAnthropic(data: String): Parsed {
        val json = JSONObject(data)
        return when (json.optString("type")) {
            "content_block_delta" -> {
                val delta = json.optJSONObject("delta") ?: return Parsed.Skip
                if (delta.optString("type") == "text_delta") Parsed.Text(delta.optString("text", "")) else Parsed.Skip
            }
            "message_stop" -> Parsed.Finish
            "error" -> Parsed.Error(
                json.optJSONObject("error")?.optString("message") ?: "Kesalahan dari ${info.name}."
            )
            else -> Parsed.Skip
        }
    }

    private fun parseGemini(data: String): Parsed {
        val json = JSONObject(data)
        json.optJSONObject("error")?.let {
            return Parsed.Error(it.optString("message", "Kesalahan dari ${info.name}."))
        }
        val blocked = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        if (blocked.isNotEmpty()) return Parsed.Error("Permintaan diblokir oleh ${info.name} ($blocked).")

        val parts = json.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return Parsed.Skip
        val text = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue // ringkasan proses berpikir tidak ditampilkan
            text.append(part.optString("text", ""))
        }
        return Parsed.Text(text.toString())
    }

    // ---------- Kesalahan ----------

    private fun describeHttpError(code: Int, body: String): String {
        val detail = extractErrorMessage(body)
        val dasar = when (code) {
            400 -> "Permintaan ditolak oleh ${info.name}."
            401, 403 -> "Kunci API ditolak oleh ${info.name}. Periksa kunci dan izin akunnya."
            404 -> "Model tidak ditemukan di ${info.name}. Periksa nama model."
            429 -> "Batas pemakaian atau kuota ${info.name} habis. Coba lagi nanti."
            in 500..599 -> "Server ${info.name} sedang bermasalah (kode $code). Coba lagi nanti."
            else -> "${info.name} menjawab dengan kode $code."
        }
        return scrub(if (detail.isNotBlank()) "$dasar $detail" else dasar)
    }

    private fun extractErrorMessage(body: String): String {
        val text = body.trim()
        if (text.isEmpty()) return ""
        return try {
            val json = if (text.startsWith("[")) JSONArray(text).optJSONObject(0) else JSONObject(text)
            val error = json?.opt("error")
            val message = when (error) {
                is JSONObject -> error.optString("message")
                is String -> error
                else -> json?.optString("message").orEmpty()
            }
            message.take(240)
        } catch (e: JSONException) {
            ""
        }
    }

    /** Jaga-jaga bila penyedia mengulang kunci di pesan kesalahan: kunci tidak boleh tampil di layar. */
    private fun scrub(text: String): String =
        if (apiKey.length >= 8) text.replace(apiKey, "***") else text
}
