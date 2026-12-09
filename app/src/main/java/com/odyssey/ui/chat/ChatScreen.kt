package com.odyssey.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.MessageStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, vm: ChatViewModel = hiltViewModel()) {
    val title by vm.title.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val agents by vm.agents.collectAsStateWithLifecycle()
    val semuaAgen by vm.allAgents.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var dialogPeserta by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val grup = agents.size > 1

    // Daftar dibalik (pesan terbaru di indeks 0, di dasar layar) sehingga jawaban yang tumbuh
    // tetap menempel di bawah tanpa perlu menggulir manual.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(0)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            title.ifBlank { "Diskusi" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val anak = when {
                            agents.isEmpty() -> null
                            grup -> agents.joinToString(", ") { it.name }
                            else -> "${agents[0].name} · ${agents[0].modelId}"
                        }
                        if (anak != null) {
                            Text(
                                anak,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { dialogPeserta = true }, enabled = !generating) {
                        Icon(Icons.Filled.Group, contentDescription = "Peserta diskusi")
                    }
                }
            )
        },
        bottomBar = {
            BarisInput(
                input = input,
                onInput = { input = it },
                agents = agents,
                generating = generating,
                adaPesan = messages.isNotEmpty(),
                onMention = { tag ->
                    val jeda = if (input.isEmpty() || input.endsWith(" ") || input.endsWith("\n")) "" else " "
                    input = "$input$jeda$tag "
                },
                onSend = {
                    vm.send(input)
                    input = ""
                },
                onStop = vm::stop,
                onRonde = vm::nextRound
            )
        }
    ) { padding ->
        if (messages.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        agents.isEmpty() ->
                            "Tidak ada agen di diskusi ini. Ketuk ikon peserta di atas untuk menambahkan."
                        grup ->
                            "Tulis pesan: semua agen menjawab bergantian. " +
                                "Ketik @Nama untuk memanggil agen tertentu, atau @semua."
                        else -> "Mulai dengan menulis pesan di bawah."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            val terbalik = messages.asReversed()
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(terbalik, key = { _, item -> item.message.id }) { index, item ->
                    val pemilik = semuaAgen.firstOrNull { it.id == item.message.agentId }
                    val urutan = if (pemilik == null) 0 else semuaAgen.indexOf(pemilik)
                    Gelembung(
                        item = item,
                        namaAgen = pemilik?.name ?: "Agen (dihapus)",
                        warnaAgen = warnaAgen(urutan),
                        bisaCobaLagi = index == 0 && !generating,
                        onRetry = { vm.retry(item.message.id) },
                        onDelete = { vm.deleteMessage(item.message.id) }
                    )
                }
            }
        }
    }

    if (dialogPeserta) {
        DialogPeserta(
            semua = semuaAgen,
            terpilihAwal = agents.map { it.id }.toSet(),
            onDismiss = { dialogPeserta = false },
            onSimpan = {
                vm.setParticipants(it)
                dialogPeserta = false
            }
        )
    }
}

@Composable
private fun warnaAgen(index: Int): Color = when (index % 3) {
    0 -> MaterialTheme.colorScheme.surfaceVariant
    1 -> MaterialTheme.colorScheme.secondaryContainer
    else -> MaterialTheme.colorScheme.tertiaryContainer
}

@Composable
private fun BarisInput(
    input: String,
    onInput: (String) -> Unit,
    agents: List<AgentEntity>,
    generating: Boolean,
    adaPesan: Boolean,
    onMention: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRonde: () -> Unit
) {
    val enabled = agents.isNotEmpty()
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) {
            if (agents.size > 1) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    agents.forEach { a ->
                        AssistChip(
                            onClick = { onMention("@${a.name}") },
                            label = { Text("@${a.name}") },
                            enabled = !generating
                        )
                    }
                    AssistChip(
                        onClick = { onMention("@semua") },
                        label = { Text("@semua") },
                        enabled = !generating
                    )
                    AssistChip(
                        onClick = onRonde,
                        label = { Text("Ronde lagi") },
                        enabled = !generating && adaPesan,
                        leadingIcon = {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                }
            }
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInput,
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    placeholder = { Text(if (enabled) "Tulis pesan..." else "Agen tidak tersedia") },
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                Spacer(Modifier.width(8.dp))
                if (generating) {
                    FilledIconButton(onClick = onStop) {
                        Icon(Icons.Filled.Stop, contentDescription = "Berhenti")
                    }
                } else {
                    FilledIconButton(onClick = onSend, enabled = enabled && input.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim")
                    }
                }
            }
        }
    }
}

@Composable
private fun Gelembung(
    item: MessageWithAttachments,
    namaAgen: String,
    warnaAgen: Color,
    bisaCobaLagi: Boolean,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val m = item.message
    val dariPengguna = m.authorType == AuthorType.USER

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (dariPengguna) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (dariPengguna) MaterialTheme.colorScheme.primaryContainer else warnaAgen,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!dariPengguna) {
                    Text(
                        namaAgen,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (m.content.isNotEmpty()) {
                    SelectionContainer { Text(m.content) }
                }
                if (m.status == MessageStatus.STREAMING && m.content.isEmpty()) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                if (m.status == MessageStatus.FAILED) {
                    Text(
                        m.error ?: "Gagal mendapatkan jawaban.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row {
                        if (bisaCobaLagi) TextButton(onClick = onRetry) { Text("Coba lagi") }
                        TextButton(onClick = onDelete) { Text("Hapus") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogPeserta(
    semua: List<AgentEntity>,
    terpilihAwal: Set<String>,
    onDismiss: () -> Unit,
    onSimpan: (List<String>) -> Unit
) {
    var terpilih by remember { mutableStateOf(terpilihAwal) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Peserta diskusi") },
        text = {
            if (semua.isEmpty()) {
                Text("Belum ada agen. Buat agen di layar Agen.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Pilih agen yang ikut berdiskusi. Pesan lama tetap tersimpan.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    semua.forEach { a ->
                        val aktif = a.id in terpilih
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { terpilih = if (aktif) terpilih - a.id else terpilih + a.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = aktif,
                                onCheckedChange = { terpilih = if (aktif) terpilih - a.id else terpilih + a.id }
                            )
                            Text("${a.name} · ${a.modelId}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSimpan(semua.map { it.id }.filter { it in terpilih }) },
                enabled = terpilih.isNotEmpty()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
