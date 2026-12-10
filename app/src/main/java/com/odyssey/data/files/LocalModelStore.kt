package com.odyssey.data.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

data class LocalModel(val name: String, val path: String, val sizeBytes: Long)

/** Kemajuan unduhan atau penyalinan; [total] bernilai -1 bila ukurannya belum diketahui. */
data class ModelTransfer(
    val name: String,
    val done: Long,
    val total: Long,
    val error: String? = null,
    val finished: Boolean = false
)

/**
 * Menyimpan model AI lokal (berkas .litertlm) di penyimpanan privat aplikasi.
 * Unduhan bisa dilanjutkan bila terputus, dan berjalan di luar layar sehingga tidak berhenti
 * saat pengguna berpindah halaman.
 */
@Singleton
class LocalModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    client: OkHttpClient
) {
    private val http = client.newBuilder()
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val dir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val _models = MutableStateFlow(scan())
    val models: StateFlow<List<LocalModel>> = _models.asStateFlow()

    private val _transfer = MutableStateFlow<ModelTransfer?>(null)
    val transfer: StateFlow<ModelTransfer?> = _transfer.asStateFlow()

    fun hasModels(): Boolean = _models.value.isNotEmpty()

    fun path(name: String): String? = _models.value.firstOrNull { it.name == name }?.path

    private fun scan(): List<LocalModel> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(EXT) }
            ?.sortedBy { it.name }
            ?.map { LocalModel(it.name, it.absolutePath, it.length()) }
            .orEmpty()

    private fun refresh() {
        _models.value = scan()
    }

    fun delete(name: String) {
        File(dir, name).takeIf { it.parentFile == dir }?.delete()
        refresh()
    }

    fun dismissTransfer() {
        if (job?.isActive != true) _transfer.value = null
    }

    fun cancelTransfer() {
        job?.cancel()
        // Berkas .part sengaja dibiarkan agar unduhan bisa dilanjutkan nanti.
        _transfer.value = null
    }

    private fun cleanName(raw: String): String? {
        val n = raw.substringAfterLast('/').substringBefore('?').filter {
            it.isLetterOrDigit() || it == '.' || it == '_' || it == '-'
        }
        return n.takeIf { it.endsWith(EXT) && it.length > EXT.length }
    }

    /** Mengunduh model dari [url] (dilanjutkan dari bagian yang sudah ada bila memungkinkan). */
    fun download(url: String) {
        if (job?.isActive == true) return
        val trimmed = url.trim()
        val name = cleanName(trimmed)
        if (!trimmed.startsWith("https://") || name == null) {
            _transfer.value = ModelTransfer(
                trimmed.substringAfterLast('/'), 0, -1,
                error = "Alamat harus diawali https:// dan menuju berkas berakhiran $EXT."
            )
            return
        }
        _transfer.value = ModelTransfer(name, 0, -1)
        job = scope.launch {
            val part = File(dir, "$name.part")
            try {
                val have = if (part.exists()) part.length() else 0L
                val req = Request.Builder().url(trimmed).apply {
                    if (have > 0) header("Range", "bytes=$have-")
                }.build()
                http.newCall(req).execute().use { resp ->
                    if (resp.code == 416) { // bagian lama tidak cocok lagi: mulai dari awal
                        part.delete()
                        throw IOException("Unduhan sebelumnya tidak cocok. Coba unduh lagi.")
                    }
                    if (!resp.isSuccessful) {
                        throw IOException(
                            when (resp.code) {
                                401, 403 -> "Model ini butuh login atau persetujuan di situs asalnya (kode ${resp.code})."
                                404 -> "Berkas tidak ditemukan (404). Periksa alamatnya."
                                else -> "Server menjawab kode ${resp.code}."
                            }
                        )
                    }
                    val resumed = resp.code == 206 && have > 0
                    val body = resp.body ?: throw IOException("Respons kosong.")
                    val total = if (body.contentLength() > 0) body.contentLength() + (if (resumed) have else 0) else -1L
                    if (total > 0 && dir.usableSpace < total - (if (resumed) have else 0) + 200_000_000L) {
                        throw IOException("Ruang penyimpanan HP tidak cukup untuk model ini.")
                    }
                    var done = if (resumed) have else 0L
                    var lastReport = 0L
                    java.io.FileOutputStream(part, resumed).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val now = System.currentTimeMillis()
                                if (now - lastReport > 300) {
                                    lastReport = now
                                    _transfer.value = ModelTransfer(name, done, total)
                                }
                            }
                        }
                    }
                    if (total > 0 && done < total) throw IOException("Unduhan terputus. Ketuk Unduh lagi untuk melanjutkan.")
                }
                val target = File(dir, name)
                target.delete()
                if (!part.renameTo(target)) throw IOException("Gagal menyimpan model.")
                refresh()
                _transfer.value = ModelTransfer(name, target.length(), target.length(), finished = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _transfer.value = ModelTransfer(
                    name, part.takeIf { it.exists() }?.length() ?: 0, -1,
                    error = e.message ?: "Unduhan gagal. Periksa koneksi internet."
                )
            }
        }
    }

    /** Menyalin berkas .litertlm pilihan pengguna ke penyimpanan aplikasi. */
    fun import(uri: Uri) {
        if (job?.isActive == true) return
        var display = "model"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.let { display = it }
            }
        }
        val name = cleanName(display)
        if (name == null) {
            _transfer.value = ModelTransfer(display, 0, -1, error = "Pilih berkas berakhiran $EXT.")
            return
        }
        _transfer.value = ModelTransfer(name, 0, -1)
        job = scope.launch {
            val part = File(dir, "$name.part")
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Berkas tidak bisa dibuka.")
                var done = 0L
                var lastReport = 0L
                input.use { src ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            ensureActive()
                            val n = src.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport > 300) {
                                lastReport = now
                                _transfer.value = ModelTransfer(name, done, -1)
                            }
                        }
                    }
                }
                val target = File(dir, name)
                target.delete()
                if (!part.renameTo(target)) throw IOException("Gagal menyimpan model.")
                refresh()
                _transfer.value = ModelTransfer(name, target.length(), target.length(), finished = true)
            } catch (e: CancellationException) {
                part.delete()
                throw e
            } catch (e: Exception) {
                part.delete()
                _transfer.value = ModelTransfer(name, 0, -1, error = e.message ?: "Gagal menyalin model.")
            }
        }
    }

    companion object {
        const val EXT = ".litertlm"
        const val GEMMA_URL =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
    }
}
