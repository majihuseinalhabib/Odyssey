package com.odyssey.ui.agents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import com.odyssey.domain.model.ApiStyle
import com.odyssey.domain.model.GenerationParams
import kotlin.math.roundToInt
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.domain.model.ProviderCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen(onBack: () -> Unit, vm: AgentsViewModel = hiltViewModel()) {
    val agents by vm.agents.collectAsStateWithLifecycle()
    var editorTerbuka by remember { mutableStateOf(false) }
    var diubah by remember { mutableStateOf<AgentEntity?>(null) }
    var hapus by remember { mutableStateOf<AgentEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Agen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { diubah = null; editorTerbuka = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Agen baru") }
            )
        }
    ) { padding ->
        val daftar = agents
        when {
            daftar == null -> Box(Modifier.fillMaxSize().padding(padding))
            daftar.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Agen adalah satu AI dengan model dan perannya sendiri. " +
                        "Ketuk Agen baru untuk membuat yang pertama. Isi kunci API penyedianya di Pengaturan.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(daftar, key = { it.agent.id }) { ui ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(ui.agent.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${ui.providerName} · ${ui.agent.modelId}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "Suhu ${fmt(ui.agent.temperature)} · Top-P ${fmt(ui.agent.topP)} · Maks ${ui.agent.maxTokens} token",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (!ui.hasKey) {
                                    Text(
                                        "Kunci API belum diisi di Pengaturan",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            IconButton(onClick = { diubah = ui.agent; editorTerbuka = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Ubah agen")
                            }
                            IconButton(onClick = { hapus = ui.agent }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus agen")
                            }
                        }
                    }
                }
            }
        }
    }

    if (editorTerbuka) {
        EditorAgen(awal = diubah, vm = vm, onDismiss = { editorTerbuka = false })
    }

    hapus?.let { a ->
        AlertDialog(
            onDismissRequest = { hapus = null },
            title = { Text("Hapus agen?") },
            text = { Text("\"${a.name}\" dihapus. Diskusi lama tetap ada, tetapi tidak bisa dilanjutkan dengan agen ini.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(a.id); hapus = null }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { hapus = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun EditorAgen(awal: AgentEntity?, vm: AgentsViewModel, onDismiss: () -> Unit) {
    var nama by remember { mutableStateOf(awal?.name ?: "") }
    var providerId by remember { mutableStateOf(awal?.providerId ?: ProviderCatalog.cloud.first().id) }
    var model by remember { mutableStateOf(awal?.modelId ?: vm.defaultModel(providerId)) }
    var peran by remember { mutableStateOf(awal?.systemPrompt ?: "") }
    var menuTerbuka by remember { mutableStateOf(false) }
    val modelLokal by vm.localModels.collectAsStateWithLifecycle()
    var suhu by remember { mutableStateOf(awal?.temperature ?: 0.7f) }
    var topP by remember { mutableStateOf(awal?.topP ?: 1.0f) }
    var maksToken by remember { mutableStateOf((awal?.maxTokens ?: 1024).toString()) }

    // Anthropic hanya menerima suhu 0 sampai 1 dan tidak memakai Top-P.
    val anthropic = ProviderCatalog.byId(providerId)?.style == ApiStyle.ANTHROPIC
    val suhuMaks = if (anthropic) 1f else 2f
    val suhuEfektif = suhu.coerceAtMost(suhuMaks)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (awal == null) "Agen baru" else "Ubah agen") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nama,
                    onValueChange = { nama = it },
                    label = { Text("Nama agen") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box {
                    OutlinedButton(onClick = { menuTerbuka = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Penyedia: ${ProviderCatalog.byId(providerId)?.name ?: providerId}")
                    }
                    DropdownMenu(expanded = menuTerbuka, onDismissRequest = { menuTerbuka = false }) {
                        ProviderCatalog.all.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.name) },
                                onClick = {
                                    providerId = p.id
                                    model = vm.defaultModel(p.id)
                                    suhu = suhu.coerceAtMost(if (p.style == ApiStyle.ANTHROPIC) 1f else 2f)
                                    menuTerbuka = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(if (providerId == "local") "Berkas model" else "Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (providerId == "local") {
                    if (modelLokal.isEmpty()) {
                        Text(
                            "Belum ada model di HP. Unduh atau impor di Pengaturan, bagian Model di HP.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            modelLokal.forEach { m ->
                                FilterChip(
                                    selected = model == m.name,
                                    onClick = { model = m.name },
                                    label = { Text(m.name) }
                                )
                            }
                        }
                    }
                    Text(
                        "Model lokal berjalan tanpa internet. Batas panjang jawaban dan lampiran gambar/PDF/suara belum dipakai.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = peran,
                    onValueChange = { peran = it },
                    label = { Text("Peran / system prompt (opsional)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))
                Text("Gaya menjawab", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Presisi" to 0.2f, "Seimbang" to 0.7f, "Kreatif" to 1.1f).forEach { (label, nilai) ->
                        val v = nilai.coerceAtMost(suhuMaks)
                        FilterChip(
                            selected = (suhuEfektif - v) in -0.001f..0.001f,
                            onClick = { suhu = v },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Suhu: ${fmt(suhuEfektif)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = suhuEfektif,
                    onValueChange = { suhu = (it * 20).roundToInt() / 20f },
                    valueRange = 0f..suhuMaks,
                    steps = (suhuMaks * 20).roundToInt() - 1
                )
                Text(
                    "Rendah: jawaban konsisten dan faktual. Tinggi: lebih bervariasi dan kreatif, tetapi lebih mudah melantur." +
                        if (anthropic) " Anthropic membatasi suhu sampai 1." else "",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!anthropic) {
                    Text("Top-P: ${fmt(topP)}", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = topP,
                        onValueChange = { topP = ((it * 20).roundToInt() / 20f).coerceAtLeast(0.05f) },
                        valueRange = 0.05f..1f,
                        steps = 18
                    )
                    Text(
                        "Membatasi pilihan kata ke kelompok paling mungkin. 1,0 berarti tanpa batas; biasanya cukup atur suhu saja.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = maksToken,
                    onValueChange = { v -> maksToken = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Panjang jawaban maksimal (token)") },
                    supportingText = { Text("Sekitar 1 token = 0,75 kata. Rentang 64 sampai 32000; model tertentu punya batas sendiri.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.save(
                        awal?.id, nama, providerId, model, peran,
                        GenerationParams(
                            temperature = suhuEfektif,
                            maxTokens = (maksToken.toIntOrNull() ?: 1024).coerceIn(64, 32_000),
                            topP = if (anthropic) 1.0f else topP
                        )
                    )
                    onDismiss()
                },
                enabled = nama.isNotBlank() && model.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

private fun fmt(v: Float): String = String.format(java.util.Locale("id", "ID"), "%.2f", v).trimEnd('0').trimEnd(',').ifEmpty { "0" }
