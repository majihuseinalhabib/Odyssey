package com.odyssey.ui.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.data.files.LocalModel
import com.odyssey.data.files.LocalModelStore
import com.odyssey.data.files.ModelTransfer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class LocalModelViewModel @Inject constructor(private val store: LocalModelStore) : ViewModel() {
    val models: StateFlow<List<LocalModel>> = store.models
    val transfer: StateFlow<ModelTransfer?> = store.transfer
    fun download(url: String) = store.download(url)
    fun import(uri: android.net.Uri) = store.import(uri)
    fun cancel() = store.cancelTransfer()
    fun dismiss() = store.dismissTransfer()
    fun delete(name: String) = store.delete(name)
}

@Composable
fun PanelModelLokal(vm: LocalModelViewModel = hiltViewModel()) {
    val models by vm.models.collectAsStateWithLifecycle()
    val transfer by vm.transfer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }
    val pilih = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }
    val sibuk = transfer != null && !transfer!!.finished && transfer!!.error == null

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Model di HP (tanpa internet)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Jalankan AI langsung di HP lewat mesin LiteRT-LM milik Google, dengan berkas berakhiran .litertlm. " +
                    "Cocok untuk HP RAM 8 GB; model sekitar 2,6 GB, jadi pastikan ruang kosong dan pakai Wi-Fi. " +
                    "Setelah terpasang, buat agen dengan penyedia \"Di HP (lokal)\".",
                style = MaterialTheme.typography.bodySmall
            )

            if (models.isEmpty()) {
                Text("Belum ada model terpasang.", style = MaterialTheme.typography.bodyMedium)
            }
            models.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            Formatter.formatShortFileSize(context, m.sizeBytes),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(onClick = { vm.delete(m.name) }, enabled = !sibuk) { Text("Hapus") }
                }
            }

            transfer?.let { t ->
                Text(
                    when {
                        t.error != null -> t.error
                        t.finished -> "Selesai: ${t.name}"
                        t.total > 0 ->
                            "Mengunduh ${t.name}: ${Formatter.formatShortFileSize(context, t.done)} dari " +
                                Formatter.formatShortFileSize(context, t.total)
                        else -> "Memproses ${t.name}: ${Formatter.formatShortFileSize(context, t.done)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (t.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                if (sibuk) {
                    if (t.total > 0) {
                        LinearProgressIndicator(progress = { t.done.toFloat() / t.total }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = vm::cancel) { Text("Batalkan (bisa dilanjutkan nanti)") }
                } else {
                    TextButton(onClick = vm::dismiss) { Text("Tutup keterangan") }
                }
            }

            Button(
                onClick = { vm.download(LocalModelStore.GEMMA_URL) },
                enabled = !sibuk,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Unduh Gemma 4 E2B (±2,6 GB)") }

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Atau alamat model lain (.litertlm)") },
                placeholder = { Text("https://huggingface.co/.../resolve/main/model.litertlm") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.download(url) }, enabled = !sibuk && url.isNotBlank()) { Text("Unduh") }
                OutlinedButton(onClick = { pilih.launch(arrayOf("*/*")) }, enabled = !sibuk) { Text("Impor berkas") }
            }
            Text(
                "Model lokal hanya membaca teks dan kode; gambar, PDF, dan suara belum didukung. " +
                    "Jawaban pertama lebih lambat karena model dimuat dulu ke RAM, lalu dilepas otomatis bila lama tidak dipakai.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
