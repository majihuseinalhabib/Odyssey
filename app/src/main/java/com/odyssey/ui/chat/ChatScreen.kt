package com.odyssey.ui.chat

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.MessageStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, vm: ChatViewModel = hiltViewModel()) {
    val title by vm.title.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val agents by vm.agents.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val agent = agents.firstOrNull()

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
                        if (agent != null) {
                            Text(
                                "${agent.name} · ${agent.modelId}",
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
                }
            )
        },
        bottomBar = {
            BarisInput(
                input = input,
                onInput = { input = it },
                generating = generating,
                enabled = agent != null,
                onSend = {
                    vm.send(input)
                    input = ""
                },
                onStop = vm::stop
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
                    if (agent != null) "Mulai dengan menulis pesan di bawah."
                    else "Agen untuk diskusi ini sudah dihapus. Buat diskusi baru dengan agen lain.",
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
                    Gelembung(
                        item = item,
                        namaAgen = agents.firstOrNull { it.id == item.message.agentId }?.name ?: "Agen",
                        bisaCobaLagi = index == 0 && !generating,
                        onRetry = { vm.retry(item.message.id) },
                        onDelete = { vm.deleteMessage(item.message.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BarisInput(
    input: String,
    onInput: (String) -> Unit,
    generating: Boolean,
    enabled: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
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

@Composable
private fun Gelembung(
    item: MessageWithAttachments,
    namaAgen: String,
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
            color = if (dariPengguna) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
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
