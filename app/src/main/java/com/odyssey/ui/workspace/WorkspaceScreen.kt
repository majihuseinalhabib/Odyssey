package com.odyssey.ui.workspace

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.odyssey.data.local.entity.DiscussionEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    onOpenSettings: () -> Unit,
    onOpenAgents: () -> Unit,
    onOpenChat: (String) -> Unit,
    vm: WorkspaceViewModel = hiltViewModel()
) {
    val discussions by vm.discussions.collectAsStateWithLifecycle()
    val agents by vm.agents.collectAsStateWithLifecycle()
    var dialogBaru by remember { mutableStateOf(false) }
    var hapus by remember { mutableStateOf<DiscussionEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Odyssey") },
                actions = {
                    IconButton(onClick = onOpenAgents) {
                        Icon(Icons.Filled.SmartToy, contentDescription = "Agen")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Pengaturan")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dialogBaru = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Diskusi baru") }
            )
        }
    ) { padding ->
        val daftar = discussions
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
                    "Belum ada diskusi. Buat agen lebih dulu (ikon robot di atas) lalu ketuk Diskusi baru.",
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
                items(daftar, key = { it.id }) { d ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(d.id) }
                    ) {
                        Row(
                            Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    d.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    DateUtils.getRelativeTimeSpanString(
                                        d.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                                    ).toString(),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(onClick = { hapus = d }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus diskusi")
                            }
                        }
                    }
                }
            }
        }
    }

    if (dialogBaru) {
        DialogDiskusiBaru(
            agents = agents.map { it.id to "${it.name} · ${it.modelId}" },
            onDismiss = { dialogBaru = false },
            onOpenAgents = {
                dialogBaru = false
                onOpenAgents()
            },
            onMulai = { ids ->
                dialogBaru = false
                vm.create(ids, onOpenChat)
            }
        )
    }

    hapus?.let { d ->
        AlertDialog(
            onDismissRequest = { hapus = null },
            title = { Text("Hapus diskusi?") },
            text = { Text("\"${d.title}\" beserta seluruh pesannya akan dihapus dari HP ini.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(d.id); hapus = null }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { hapus = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun DialogDiskusiBaru(
    agents: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onOpenAgents: () -> Unit,
    onMulai: (List<String>) -> Unit
) {
    var terpilih by remember { mutableStateOf(setOfNotNull(agents.firstOrNull()?.first)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Diskusi baru") },
        text = {
            if (agents.isEmpty()) {
                Text("Belum ada agen. Buat agen dulu: pilih penyedia, model, dan perannya.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Pilih satu agen, atau beberapa agen untuk berdiskusi bersama:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    agents.forEach { (id, label) ->
                        val aktif = id in terpilih
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { terpilih = if (aktif) terpilih - id else terpilih + id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = aktif,
                                onCheckedChange = { terpilih = if (aktif) terpilih - id else terpilih + id }
                            )
                            Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (agents.isEmpty()) {
                TextButton(onClick = onOpenAgents) { Text("Buat agen") }
            } else {
                TextButton(
                    onClick = { onMulai(agents.map { it.first }.filter { it in terpilih }) },
                    enabled = terpilih.isNotEmpty()
                ) { Text("Mulai") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
