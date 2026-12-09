package com.odyssey.ui.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.DiscussionEntity
import com.odyssey.data.repository.AgentRepository
import com.odyssey.data.repository.DiscussionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class WorkspaceViewModel @Inject constructor(
    private val repo: DiscussionRepository,
    agentRepo: AgentRepository
) : ViewModel() {

    /** Null selama data pertama belum dimuat, supaya layar tidak sempat menampilkan "kosong". */
    val discussions: StateFlow<List<DiscussionEntity>?> = repo.observeDiscussions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val agents: StateFlow<List<AgentEntity>> = agentRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Jawaban yang tertinggal "sedang menulis" karena aplikasi tertutup paksa ditandai gagal.
        viewModelScope.launch { repo.recoverInterrupted() }
    }

    fun create(agentId: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            onCreated(repo.create(DiscussionRepository.DEFAULT_TITLE, listOf(agentId)))
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.delete(id) }
    }
}
