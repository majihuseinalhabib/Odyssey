package com.odyssey.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PanelProviders(vm: ProviderSettingsViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Penyedia AI (kunci API sendiri)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Kunci disimpan terenkripsi di HP ini dan hanya dikirim ke penyedia yang bersangkutan. " +
                "Biaya pemakaian ditanggung akun API Anda.",
            style = MaterialTheme.typography.bodySmall
        )
        items.forEach { ui ->
            key(ui.info.id) { KartuPenyedia(ui, vm) }
        }
    }
}

@Composable
private fun KartuPenyedia(ui: ProviderUi, vm: ProviderSettingsViewModel) {
    var kunci by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(ui.model) }
    val id = ui.info.id

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(ui.info.name, style = MaterialTheme.typography.titleSmall)
            Text(
                if (ui.hasKey) "Kunci tersimpan" else "Belum ada kunci",
                style = MaterialTheme.typography.bodySmall,
                color = if (ui.hasKey) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = kunci,
                onValueChange = { kunci = it },
                label = { Text(if (ui.hasKey) "Ganti kunci API" else "Kunci API") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Model bawaan") },
                supportingText = { Text("Nama model bisa berubah; ubah di sini bila perlu.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Dapatkan kunci: ${ui.info.keyUrl}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.save(id, kunci, model); kunci = "" },
                    enabled = !ui.testing
                ) { Text("Simpan") }
                OutlinedButton(
                    onClick = { vm.save(id, kunci, model); kunci = ""; vm.test(id) },
                    enabled = !ui.testing && (ui.hasKey || kunci.isNotBlank())
                ) { Text(if (ui.testing) "Menguji..." else "Uji") }
                if (ui.hasKey) {
                    TextButton(onClick = { vm.remove(id) }, enabled = !ui.testing) { Text("Hapus") }
                }
            }
            ui.message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ui.isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
