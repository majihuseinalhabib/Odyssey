package com.odyssey.data.repository

import androidx.room.withTransaction
import com.odyssey.data.local.OdysseyDatabase
import com.odyssey.data.files.AttachmentStorage
import com.odyssey.data.local.dao.DiscussionDao
import com.odyssey.data.local.dao.MessageDao
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.AttachmentEntity
import com.odyssey.data.local.entity.DiscussionAgentCrossRef
import com.odyssey.data.local.entity.DiscussionEntity
import com.odyssey.data.local.entity.MessageEntity
import com.odyssey.data.local.entity.MessageWithAttachments
import com.odyssey.domain.model.AttachmentKind
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.MessageStatus
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Data lampiran sebelum disimpan (id dan messageId dibuat di sini). */
class NewAttachment(
    val kind: AttachmentKind,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

@Singleton
class DiscussionRepository @Inject constructor(
    private val db: OdysseyDatabase,
    private val discussionDao: DiscussionDao,
    private val messageDao: MessageDao,
    private val storage: AttachmentStorage
) {
    fun observeDiscussions(): Flow<List<DiscussionEntity>> = discussionDao.observeAll()

    fun observeDiscussion(id: String): Flow<DiscussionEntity?> = discussionDao.observeById(id)

    /** Seluruh pesan diskusi saat ini (sekali baca), untuk menyusun riwayat yang dikirim ke AI. */
    suspend fun history(discussionId: String): List<MessageWithAttachments> =
        messageDao.getByDiscussion(discussionId)

    /** Judul bawaan diganti dengan awal pesan pertama pengguna. */
    suspend fun autoTitle(discussionId: String, firstMessage: String) {
        val current = discussionDao.getById(discussionId) ?: return
        if (current.title == DEFAULT_TITLE) {
            val title = firstMessage.trim().replace(Regex("\\s+"), " ").take(40)
            if (title.isNotEmpty()) discussionDao.rename(discussionId, title)
        }
    }

    fun observeMessages(discussionId: String): Flow<List<MessageWithAttachments>> =
        messageDao.observeByDiscussion(discussionId)

    fun observeAgents(discussionId: String): Flow<List<AgentEntity>> =
        discussionDao.observeAgents(discussionId)

    suspend fun create(title: String, agentIds: List<String>): String {
        val id = newId()
        val now = System.currentTimeMillis()
        db.withTransaction {
            discussionDao.upsert(DiscussionEntity(id, title, now, now))
            discussionDao.insertAgentRefs(
                agentIds.mapIndexed { i, agentId -> DiscussionAgentCrossRef(id, agentId, i) }
            )
        }
        return id
    }

    suspend fun rename(discussionId: String, title: String) =
        discussionDao.rename(discussionId, title)

    suspend fun setAgents(discussionId: String, agentIds: List<String>) {
        db.withTransaction {
            discussionDao.clearAgents(discussionId)
            discussionDao.insertAgentRefs(
                agentIds.mapIndexed { i, agentId ->
                    DiscussionAgentCrossRef(discussionId, agentId, i)
                }
            )
        }
    }

    suspend fun addUserMessage(
        discussionId: String,
        text: String,
        attachments: List<NewAttachment> = emptyList()
    ): String {
        val id = newId()
        val now = System.currentTimeMillis()
        db.withTransaction {
            messageDao.insert(
                MessageEntity(
                    id = id,
                    discussionId = discussionId,
                    authorType = AuthorType.USER,
                    content = text,
                    createdAt = now
                )
            )
            if (attachments.isNotEmpty()) {
                messageDao.insertAttachments(
                    attachments.map {
                        AttachmentEntity(
                            id = newId(),
                            messageId = id,
                            kind = it.kind,
                            uri = it.uri,
                            displayName = it.displayName,
                            mimeType = it.mimeType,
                            sizeBytes = it.sizeBytes
                        )
                    }
                )
            }
            discussionDao.touch(discussionId, now)
        }
        return id
    }

    /** Membuat pesan kosong berstatus STREAMING untuk agen; isinya diisi saat respons selesai. */
    suspend fun startAgentMessage(discussionId: String, agentId: String): String {
        val id = newId()
        messageDao.insert(
            MessageEntity(
                id = id,
                discussionId = discussionId,
                authorType = AuthorType.AGENT,
                agentId = agentId,
                content = "",
                status = MessageStatus.STREAMING,
                createdAt = System.currentTimeMillis()
            )
        )
        return id
    }

    suspend fun updateMessage(
        messageId: String,
        content: String,
        status: MessageStatus = MessageStatus.DONE,
        error: String? = null
    ) = messageDao.update(messageId, content, status, error)

    /** Panggil sekali saat aplikasi dibuka: pesan yang tertinggal STREAMING ditandai gagal. */
    suspend fun recoverInterrupted() = messageDao.replaceStatus(
        MessageStatus.STREAMING,
        MessageStatus.FAILED,
        "Terputus karena aplikasi ditutup saat AI menjawab."
    )

    suspend fun deleteMessage(messageId: String) {
        val berkas = messageDao.attachmentsOfMessage(messageId)
        messageDao.delete(messageId)
        berkas.forEach { storage.delete(it.uri) }
    }

    suspend fun delete(discussionId: String) {
        val berkas = messageDao.attachmentsOfDiscussion(discussionId)
        discussionDao.delete(discussionId)
        berkas.forEach { storage.delete(it.uri) }
    }

    private fun newId(): String = UUID.randomUUID().toString()

    companion object {
        const val DEFAULT_TITLE = "Diskusi baru"
    }
}
