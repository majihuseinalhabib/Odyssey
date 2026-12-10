package com.odyssey.data.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.odyssey.domain.model.AttachmentKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kesalahan yang pesannya aman ditampilkan langsung ke pengguna. */
class AttachmentException(message: String) : Exception(message)

class StoredAttachment(
    val kind: AttachmentKind,
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

/**
 * Menyalin lampiran pilihan pengguna ke penyimpanan privat aplikasi, supaya tetap bisa dibaca
 * walau izin akses berkas aslinya sudah hilang. Gambar dikecilkan agar hemat kuota token.
 */
@Singleton
class AttachmentStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File
        get() = File(context.filesDir, "attachments").apply { mkdirs() }

    fun newFile(ext: String): File = File(dir, "${UUID.randomUUID()}.${safeExt(ext)}")

    /** Hanya berkas di dalam folder lampiran yang boleh dihapus. */
    fun delete(path: String) {
        runCatching {
            val file = File(path)
            if (file.exists() && file.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
                file.delete()
            }
        }
    }

    /** Menulis teks ke lokasi yang dipilih pengguna lewat pemilih berkas. */
    fun writeText(uri: Uri, text: String) {
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw java.io.IOException("Tidak bisa menulis berkas.")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    fun readBytes(path: String): ByteArray = File(path).readBytes()

    /** Membaca teks paling banyak [maxChars] karakter; pasangan kedua true bila isinya dipotong. */
    fun readText(path: String, maxChars: Int): Pair<String, Boolean> {
        File(path).inputStream().reader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(maxChars + 1)
            var total = 0
            while (total < buf.size) {
                val n = reader.read(buf, total, buf.size - total)
                if (n < 0) break
                total += n
            }
            return if (total > maxChars) String(buf, 0, maxChars) to true else String(buf, 0, total) to false
        }
    }

    suspend fun import(uri: Uri): StoredAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "berkas"
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        val declared = resolver.getType(uri)?.lowercase()
        val mime = if (declared == null || declared == "application/octet-stream") {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: declared ?: "application/octet-stream"
        } else {
            declared
        }

        when {
            mime.startsWith("image/") -> importImage(uri, name)
            mime == "application/pdf" || ext == "pdf" ->
                copyIn(uri, name, "pdf", "application/pdf", AttachmentKind.DOCUMENT, MAX_PDF_BYTES)
            mime.startsWith("audio/") ->
                copyIn(uri, name, ext.ifEmpty { "audio" }, mime, AttachmentKind.AUDIO, MAX_AUDIO_BYTES)
            isTextLike(mime, ext) -> copyIn(
                uri, name, ext.ifEmpty { "txt" },
                if (mime.startsWith("text/")) mime else "text/plain",
                if (ext in CODE_EXT) AttachmentKind.CODE else AttachmentKind.DOCUMENT,
                MAX_TEXT_BYTES
            )
            else -> throw AttachmentException(
                "Jenis berkas \"$name\" belum didukung. Gunakan gambar, PDF, teks, kode, atau audio."
            )
        }
    }

    private fun copyIn(
        uri: Uri,
        name: String,
        ext: String,
        mime: String,
        kind: AttachmentKind,
        maxBytes: Long
    ): StoredAttachment {
        val out = newFile(ext)
        var total = 0L
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw AttachmentException("Tidak bisa membuka \"$name\".")
            input.use { src ->
                out.outputStream().use { dst ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) {
                            throw AttachmentException(
                                "\"$name\" terlalu besar (maksimal ${maxBytes / 1_000_000} MB)."
                            )
                        }
                        dst.write(buf, 0, n)
                    }
                }
            }
        } catch (e: Exception) {
            out.delete()
            throw e
        }
        return StoredAttachment(kind, out.absolutePath, name, mime, total)
    }

    private fun importImage(uri: Uri, name: String): StoredAttachment {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // decodeStream dengan inJustDecodeBounds selalu mengembalikan null; yang dicek adalah streamnya.
        val stream = resolver.openInputStream(uri)
            ?: throw AttachmentException("Tidak bisa membuka \"$name\".")
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw AttachmentException("\"$name\" bukan gambar yang valid.")
        }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2

        val out = newFile("jpg")
        try {
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: throw AttachmentException("Tidak bisa membaca gambar \"$name\".")

            val orientation = runCatching {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            }
            val longSide = max(decoded.width, decoded.height)
            if (longSide > MAX_IMAGE_SIDE) {
                val scale = MAX_IMAGE_SIDE.toFloat() / longSide
                matrix.postScale(scale, scale)
            }
            val bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

            val punyaAlfa = bitmap.hasAlpha()
            out.outputStream().use {
                if (punyaAlfa) bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
            }
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()

            val finalFile = if (punyaAlfa) File(out.parentFile, out.nameWithoutExtension + ".png").also { out.renameTo(it) } else out
            return StoredAttachment(
                AttachmentKind.IMAGE,
                finalFile.absolutePath,
                name,
                if (punyaAlfa) "image/png" else "image/jpeg",
                finalFile.length()
            )
        } catch (e: OutOfMemoryError) {
            out.delete()
            throw AttachmentException("Gambar \"$name\" terlalu besar untuk diproses di HP ini.")
        } catch (e: Exception) {
            out.delete()
            throw e
        }
    }

    private fun isTextLike(mime: String, ext: String): Boolean =
        mime.startsWith("text/") || mime in TEXT_MIMES || ext in CODE_EXT || ext in TEXT_EXT

    private fun safeExt(ext: String): String =
        ext.filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }

    private companion object {
        const val MAX_IMAGE_SIDE = 1568
        const val JPEG_QUALITY = 85
        const val MAX_PDF_BYTES = 10_000_000L
        const val MAX_AUDIO_BYTES = 8_000_000L
        const val MAX_TEXT_BYTES = 1_000_000L

        val TEXT_MIMES = setOf(
            "application/json", "application/xml", "application/javascript",
            "application/x-sh", "application/x-yaml", "application/yaml", "application/sql"
        )
        val CODE_EXT = setOf(
            "kt", "kts", "java", "js", "jsx", "ts", "tsx", "py", "c", "h", "cpp", "hpp", "cc", "cs",
            "go", "rs", "rb", "php", "swift", "sh", "bash", "sql", "gradle", "lua", "dart", "r",
            "scala", "pl", "bat", "ps1", "vue", "svelte"
        )
        val TEXT_EXT = setOf(
            "txt", "md", "markdown", "csv", "tsv", "json", "xml", "html", "htm", "css", "yml",
            "yaml", "toml", "ini", "cfg", "conf", "properties", "log", "env", "srt"
        )
    }
}

/** Memuat gambar kecil untuk pratinjau; null bila berkas tidak ada atau bukan gambar. */
fun decodeThumbnail(path: String, maxSide: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: IOException) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}
