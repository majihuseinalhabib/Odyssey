package com.odyssey.data.repository

import com.odyssey.data.local.dao.AgentDao
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.domain.model.GenerationParams
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class AgentRepository @Inject constructor(
    private val dao: AgentDao
) {
    fun observeAll(): Flow<List<AgentEntity>> = dao.observeAll()

    suspend fun get(id: String): AgentEntity? = dao.getById(id)

    suspend fun create(
        name: String,
        providerId: String,
        modelId: String,
        systemPrompt: String = "",
        params: GenerationParams = GenerationParams()
    ): AgentEntity {
        val agent = AgentEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            providerId = providerId,
            modelId = modelId,
            systemPrompt = systemPrompt,
            temperature = params.temperature,
            maxTokens = params.maxTokens,
            topP = params.topP,
            createdAt = System.currentTimeMillis()
        )
        dao.upsert(agent)
        return agent
    }

    suspend fun save(agent: AgentEntity) = dao.upsert(agent)

    suspend fun delete(id: String) = dao.delete(id)
}
