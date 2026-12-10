package com.odyssey.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.AttachmentEntity
import com.odyssey.data.local.entity.DiscussionAgentCrossRef
import com.odyssey.data.local.entity.DiscussionEntity
import com.odyssey.data.local.entity.GeneratedAssetEntity
import com.odyssey.data.local.entity.MessageEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentDao {
    @Query("SELECT * FROM agents ORDER BY createdAt")
    fun observeAll(): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agents WHERE id = :id")
    suspend fun getById(id: String): AgentEntity?

    @Upsert
    suspend fun upsert(agent: AgentEntity)

    @Query("DELETE FROM agents WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DiscussionDao {
    @Query("SELECT * FROM discussions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DiscussionEntity>>

    @Query("SELECT * FROM discussions WHERE id = :id")
    suspend fun getById(id: String): DiscussionEntity?

    @Query("SELECT * FROM discussions WHERE id = :id")
    fun observeById(id: String): Flow<DiscussionEntity?>

    @Upsert
    suspend fun upsert(discussion: DiscussionEntity)

    @Query("UPDATE discussions SET title = :title WHERE id = :id")
    suspend fun rename(id: String, title: String)

    @Query("UPDATE discussions SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: String, time: Long)

    @Query("DELETE FROM discussions WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgentRefs(refs: List<DiscussionAgentCrossRef>)

    @Query("DELETE FROM discussion_agents WHERE discussionId = :id")
    suspend fun clearAgents(id: String)

    @Query(
        "SELECT a.* FROM agents a " +
            "INNER JOIN discussion_agents d ON a.id = d.agentId " +
            "WHERE d.discussionId = :id ORDER BY d.position"
    )
    fun observeAgents(id: String): Flow<List<AgentEntity>>
}

@Dao
interface MessageDao {
    @Transaction
    @Query("SELECT * FROM messages WHERE discussionId = :discussionId ORDER BY createdAt, id")
    fun observeByDiscussion(discussionId: String): Flow<List<MessageWithAttachments>>

    @Transaction
    @Query("SELECT * FROM messages WHERE discussionId = :discussionId ORDER BY createdAt, id")
    suspend fun getByDiscussion(discussionId: String): List<MessageWithAttachments>

    @Insert
    suspend fun insert(message: MessageEntity)

    @Insert
    suspend fun insertAttachments(items: List<AttachmentEntity>)

    @Query("SELECT * FROM attachments WHERE messageId = :messageId")
    suspend fun attachmentsOfMessage(messageId: String): List<AttachmentEntity>

    @Query(
        "SELECT a.* FROM attachments a INNER JOIN messages m ON a.messageId = m.id " +
            "WHERE m.discussionId = :discussionId"
    )
    suspend fun attachmentsOfDiscussion(discussionId: String): List<AttachmentEntity>

    @Query("UPDATE messages SET content = :content, status = :status, error = :error WHERE id = :id")
    suspend fun update(id: String, content: String, status: MessageStatus, error: String?)

    // Dipakai saat aplikasi dibuka: pesan yang tertinggal STREAMING (aplikasi tertutup paksa) ditandai gagal.
    @Query("UPDATE messages SET status = :to, error = :error WHERE status = :from")
    suspend fun replaceStatus(from: MessageStatus, to: MessageStatus, error: String?)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface AssetDao {
    @Query("SELECT * FROM generated_assets ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<GeneratedAssetEntity>>

    @Insert
    suspend fun insert(asset: GeneratedAssetEntity)

    @Query("DELETE FROM generated_assets WHERE id = :id")
    suspend fun delete(id: String)
}
