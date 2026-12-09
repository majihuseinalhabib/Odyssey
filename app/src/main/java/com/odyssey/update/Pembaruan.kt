package com.odyssey.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.odyssey.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

object KonfigurasiUpdate {
    const val PEMILIK = "majihuseinalhabib"
    const val REPO = "Odyssey"

    // Rilis tempat aplikasi mencari pembaruan (diterbitkan otomatis oleh GitHub Actions).
    // Beta: setiap build dari main. Stabil: hanya bila build dijalankan manual dengan opsi stabil.
    // Alpha: setiap build dari cabang selain main (eksperimental).
    const val TAG_ALPHA = "alpha-terbaru"
    const val TAG_BETA = "beta-terbaru"
    const val TAG_STABIL = "stabil-terbaru"
}

enum class Saluran(val kunci: String, val tag: String, val nama: String, val keterangan: String) {
    STABIL("stabil", KonfigurasiUpdate.TAG_STABIL, "Stabil", "Sudah diuji, paling aman"),
    BETA("beta", KonfigurasiUpdate.TAG_BETA, "Beta", "Fitur baru, masih bisa ada bug"),
    ALPHA("alpha", KonfigurasiUpdate.TAG_ALPHA, "Alpha", "Eksperimental, buat cadangan dulu");

    companion object {
        fun dariKunci(kunci: String?): Saluran? = values().firstOrNull { it.kunci == kunci }
    }
}

class InfoRilis(
    val build: Long,
    val idAset: Long,
    val ukuran: Long,
    val versi: String,
    val catatan: String
)

object Pembaruan {
    private const val API = "https://api.github.com/repos"
    private const val PREF = "pembaruan"

    private fun buka(alamat: String, terima: String): HttpURLConnection {
        val k = URL(alamat).openConnection() as HttpURLConnection
        k.instanceFollowRedirects = false
        k.connectTimeout = 15000
        k.readTimeout = 30000
        k.setRequestProperty("Accept", terima)
        k.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return k
    }

    // Jalur tempat APK ini diterbitkan (ditanam saat build oleh GitHub Actions).
    fun saluranBawaan(): Saluran = Saluran.dariKunci(BuildConfig.SALURAN_BUILD) ?: Saluran.STABIL

    // Pilihan terakhir pengguna; bila belum pernah memilih, jalur asal APK ini.
    fun saluranDipilih(context: Context): Saluran =
        Saluran.dariKunci(
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("saluran", null)
        ) ?: saluranBawaan()

    fun simpanSaluran(context: Context, saluran: Saluran) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString("saluran", saluran.kunci).apply()
    }

    fun buildTerpasang(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0)
        )

    fun namaVersi(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "-"

    // Nomor build otomatis dari GitHub Actions (versionCode dikurangi 1000).
    fun nomorBuild(kode: Long): String = if (kode >= 1000) (kode - 1000).toString() else "-"

    // Null bila rilis di jalur itu belum ada atau tidak bisa diakses.
    fun cekTerbaru(saluran: Saluran): InfoRilis? {
        val alamat =
            "$API/${KonfigurasiUpdate.PEMILIK}/${KonfigurasiUpdate.REPO}/releases/tags/${saluran.tag}"
        val k = buka(alamat, "application/vnd.github+json")
        try {
            val kode = k.responseCode
            if (kode == 404 || kode == 401 || kode == 403) return null
            if (kode != 200) throw IOException("GitHub menjawab kode $kode")
            val json = JSONObject(k.inputStream.bufferedReader().use { it.readText() })
            val aset = json.getJSONArray("assets")
            for (i in 0 until aset.length()) {
                val a = aset.getJSONObject(i)
                val m = Regex("odyssey-(?:alpha|beta|stabil)-(\\d+)\\.apk")
                    .matchEntire(a.getString("name")) ?: continue
                val versi = Regex("v([0-9][0-9.]*)").find(json.optString("name"))
                    ?.groupValues?.get(1) ?: ""
                return InfoRilis(
                    m.groupValues[1].toLong() + 1000, a.getLong("id"), a.getLong("size"),
                    versi, json.optString("body")
                )
            }
            return null
        } finally {
            k.disconnect()
        }
    }

    // Catatan rilis (markdown sederhana) diubah menjadi teks biasa untuk ditampilkan.
    fun rapikanCatatan(teks: String): String =
        teks.lines()
            .map { it.trim() }
            .filterNot { it.startsWith("Build otomatis nomor") || it.startsWith("Arsip build ini") }
            .joinToString("\n") { baris ->
                when {
                    baris.startsWith("## ") -> baris.removePrefix("## ")
                    baris.startsWith("- ") -> "• " + baris.removePrefix("- ")
                    else -> baris
                }
            }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    fun unduh(context: Context, info: InfoRilis, batal: () -> Boolean, onProgres: (Int) -> Unit): File {
        val folder = File(context.cacheDir, "update")
        folder.mkdirs()
        folder.listFiles()?.forEach { it.delete() }
        val tujuan = File(folder, "odyssey-pembaruan.apk")

        val awal = buka(
            "$API/${KonfigurasiUpdate.PEMILIK}/${KonfigurasiUpdate.REPO}/releases/assets/${info.idAset}",
            "application/octet-stream"
        )
        var koneksi = awal
        var selesai = false
        try {
            val kode = awal.responseCode
            if (kode in 300..399) {
                val lokasi = awal.getHeaderField("Location")
                    ?: throw IOException("Alamat unduhan tidak ditemukan")
                koneksi = buka(lokasi, "application/octet-stream")
                koneksi.instanceFollowRedirects = true
            } else if (kode != 200) {
                throw IOException("Unduhan ditolak, kode $kode")
            }
            if (koneksi.responseCode != 200) {
                throw IOException("Unduhan gagal, kode ${koneksi.responseCode}")
            }
            val total = if (info.ukuran > 0) info.ukuran else koneksi.contentLengthLong
            var terbaca = 0L
            var terakhir = -1
            koneksi.inputStream.use { masuk ->
                tujuan.outputStream().use { keluar ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        if (batal()) throw CancellationException("Unduhan dibatalkan")
                        val n = masuk.read(buf)
                        if (n < 0) break
                        keluar.write(buf, 0, n)
                        terbaca += n
                        if (total > 0) {
                            val persen = (terbaca * 100 / total).toInt()
                            if (persen != terakhir) {
                                terakhir = persen
                                onProgres(persen)
                            }
                        }
                    }
                }
            }
            selesai = true
            return tujuan
        } finally {
            if (!selesai) tujuan.delete()
            if (koneksi !== awal) koneksi.disconnect()
            awal.disconnect()
        }
    }

    // Bila "Sumber tidak dikenal" belum aktif, pengguna diarahkan ke halaman izinnya.
    fun bolehPasang(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun bukaIzinPasang(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun pasang(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, "application/vnd.android.package-archive")
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
