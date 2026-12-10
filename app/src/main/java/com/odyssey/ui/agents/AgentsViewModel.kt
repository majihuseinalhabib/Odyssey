package com.odyssey.ui.agents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.odyssey.data.files.LocalModel
import com.odyssey.data.files.LocalModelStore
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.repository.AgentRepository
import com.odyssey.data.repository.ProviderRepository
import com.odyssey.domain.model.GenerationParams
import com.odyssey.domain.model.ProviderCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AgentUi(
    val agent: AgentEntity,
    val providerName: String,
    val hasKey: Boolean
)

@HiltViewModel
class AgentsViewModel @Inject constructor(
    private val repo: AgentRepository,
    private val providers: ProviderRepository,
    localStore: LocalModelStore
) : ViewModel() {

    val localModels: StateFlow<List<LocalModel>> = localStore.models

    val agents: StateFlow<List<AgentUi>?> = repo.observeAll()
        .map { list ->
            list.map {
                AgentUi(
                    agent = it,
                    providerName = ProviderCatalog.byId(it.providerId)?.name ?: it.providerId,
                    hasKey = providers.hasKey(it.providerId)
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun defaultModel(providerId: String): String = providers.model(providerId)

    /** [id] null berarti agen baru. */
    fun save(
        id: String?,
        name: String,
        providerId: String,
        model: String,
        systemPrompt: String,
        params: GenerationParams
    ) {
        viewModelScope.launch {
            if (id == null) {
                repo.create(name.trim(), providerId, model.trim(), systemPrompt.trim(), params)
            } else {
                repo.get(id)?.let {
                    repo.save(
                        it.copy(
                            name = name.trim(),
                            providerId = providerId,
                            modelId = model.trim(),
                            systemPrompt = systemPrompt.trim(),
                            temperature = params.temperature,
                            maxTokens = params.maxTokens,
                            topP = params.topP
                        )
                    )
                }
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.delete(id) }
    }
}
