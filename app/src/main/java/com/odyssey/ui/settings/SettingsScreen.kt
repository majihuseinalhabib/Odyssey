package com.odyssey.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.update.Pembaruan
import com.odyssey.update.PembaruanViewModel
import com.odyssey.update.Saluran
import com.odyssey.update.StatusUpdate

// Konfigurasi BYOK dan parameter model dibangun di Tahap 3 dan 7.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pengaturan") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PanelPembaruan()
            Text(
                "Pengaturan model dan API key segera hadir",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun PanelPembaruan(vm: PembaruanViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val saluran by vm.saluran.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pembaruan aplikasi", style = MaterialTheme.typography.titleMedium)
            Text(
                "Terpasang: v${vm.versiTerpasang} (build ${vm.nomorBuild})",
                style = MaterialTheme.typography.bodyMedium
            )

            Saluran.values().forEach { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.pilih(s) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = s == saluran, onClick = { vm.pilih(s) })
                    Column {
                        Text(s.nama, style = MaterialTheme.typography.bodyLarge)
                        Text(s.keterangan, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Button(
                onClick = { vm.periksa() },
                enabled = status !is StatusUpdate.Memeriksa && status !is StatusUpdate.Mengunduh
            ) {
                Text("Periksa pembaruan")
            }

            when (val s = status) {
                StatusUpdate.Diam -> Unit
                StatusUpdate.Memeriksa -> Text("Memeriksa...")
                StatusUpdate.Terbaru -> Text("Sudah versi terbaru di jalur ${saluran.nama}.")
                is StatusUpdate.Gagal -> Text(s.pesan, color = MaterialTheme.colorScheme.error)
                is StatusUpdate.Mengunduh -> {
                    Text("Mengunduh ${s.persen}%")
                    LinearProgressIndicator(
                        progress = { s.persen / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is StatusUpdate.Tersedia -> {
                    val i = s.info
                    Text(
                        "Tersedia v${i.versi} (build ${Pembaruan.nomorBuild(i.build)}), " +
                            Formatter.formatShortFileSize(context, i.ukuran),
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (i.catatan.isNotBlank()) {
                        Text(
                            Pembaruan.rapikanCatatan(i.catatan),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(onClick = { vm.unduhDanPasang(i) }) { Text("Unduh dan pasang") }
                }
            }
        }
    }
}
