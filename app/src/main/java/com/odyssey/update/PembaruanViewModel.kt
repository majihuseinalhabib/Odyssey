package com.odyssey.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface StatusUpdate {
    data object Diam : StatusUpdate
    data object Memeriksa : StatusUpdate
    data object Terbaru : StatusUpdate
    data class Tersedia(val info: InfoRilis) : StatusUpdate
    data class Mengunduh(val persen: Int) : StatusUpdate
    data class Gagal(val pesan: String) : StatusUpdate
}

@HiltViewModel
class PembaruanViewModel @Inject constructor(
    @ApplicationContext private val app: Context
) : ViewModel() {

    private val _saluran = MutableStateFlow(Pembaruan.saluranDipilih(app))
    val saluran: StateFlow<Saluran> = _saluran.asStateFlow()

    private val _status = MutableStateFlow<StatusUpdate>(StatusUpdate.Diam)
    val status: StateFlow<StatusUpdate> = _status.asStateFlow()

    private var tugas: Job? = null

    val versiTerpasang: String = Pembaruan.namaVersi(app)
    val nomorBuild: String = Pembaruan.nomorBuild(Pembaruan.buildTerpasang(app))

    fun pilih(saluran: Saluran) {
        tugas?.cancel()
        Pembaruan.simpanSaluran(app, saluran)
        _saluran.value = saluran
        _status.value = StatusUpdate.Diam
    }

    fun periksa() {
        tugas?.cancel()
        tugas = viewModelScope.launch {
            _status.value = StatusUpdate.Memeriksa
            try {
                val info = withContext(Dispatchers.IO) { Pembaruan.cekTerbaru(_saluran.value) }
                _status.value = when {
                    info == null -> StatusUpdate.Gagal("Belum ada rilis di jalur ini.")
                    info.build > Pembaruan.buildTerpasang(app) -> StatusUpdate.Tersedia(info)
                    else -> StatusUpdate.Terbaru
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = StatusUpdate.Gagal(e.message ?: "Tidak bisa memeriksa pembaruan.")
            }
        }
    }

    fun unduhDanPasang(info: InfoRilis) {
        if (!Pembaruan.bolehPasang(app)) {
            Pembaruan.bukaIzinPasang(app)
            _status.value = StatusUpdate.Gagal(
                "Izinkan Odyssey memasang aplikasi di halaman yang terbuka, lalu coba lagi."
            )
            return
        }
        tugas?.cancel()
        tugas = viewModelScope.launch {
            _status.value = StatusUpdate.Mengunduh(0)
            try {
                val apk = withContext(Dispatchers.IO) {
                    Pembaruan.unduh(
                        app, info,
                        batal = { !isActive },
                        onProgres = { _status.value = StatusUpdate.Mengunduh(it) }
                    )
                }
                Pembaruan.pasang(app, apk)
                _status.value = StatusUpdate.Tersedia(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = StatusUpdate.Gagal(e.message ?: "Unduhan gagal.")
            }
        }
    }
}
