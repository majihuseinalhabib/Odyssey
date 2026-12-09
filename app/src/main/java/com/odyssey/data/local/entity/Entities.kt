package com.odyssey.data.local.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.odyssey.domain.model.AssetKind
import com.odyssey.domain.model.AttachmentKind
import com.odyssey.domain.model.AuthorType
import com.odyssey.domain.model.MessageStatus

/** Satu agen AI: model, peran (system prompt), dan parameter generasinya. */
@Entity(tableName = "agents")
data class AgentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val providerId: String,
    val modelId: String,
    val systemPrompt: String = "",
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val topP: Float = 1.0f,
    val createdAt: Long
)

/** Satu ruang diskusi. */
@Entity(tableName = "discussions")
data class DiscussionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

/** Agen mana saja yang ikut dalam sebuah diskusi, berurutan. */
@Entity(
    tableName = "discussion_agents",
    primaryKeys = ["discussionId", "agentId"],
    foreignKeys = [
        ForeignKey(
            entity = DiscussionEntity::class,
            parentColumns = ["id"],
            childColumns = ["discussionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AgentEntity::class,
            parentColumns = ["id"],
            childColumns = ["agentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("agentId")]
)
data class DiscussionAgentCrossRef(
    val discussionId: String,
    val agentId: String,
    val position: Int = 0
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = DiscussionEntity::class,
            parentColumns = ["id"],
            childColumns = ["discussionId"],
            onDelete = ForeignKey.CASCADE
        ),
        // Bila agen dihapus, pesannya tetap ada tanpa pemilik.
        ForeignKey(
            entity = AgentEntity::class,
            parentColumns = ["id"],
            childColumns = ["agentId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["discussionId", "createdAt"]), Index("agentId")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val discussionId: String,
    val authorType: AuthorType,
    val agentId: String? = null,
    val content: String,
    val status: MessageStatus = MessageStatus.DONE,
    val createdAt: Long,
    /** Pesan kesalahan bila status FAILED. */
    val error: String? = null
)

/** Berkas yang dilampirkan pengguna pada sebuah pesan. */
@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("messageId")]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val kind: AttachmentKind,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

/** Aset buatan AI (gambar, dokumen, kode) yang disimpan di penyimpanan aplikasi. */
@Entity(
    tableName = "generated_assets",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("messageId")]
)
data class GeneratedAssetEntity(
    @PrimaryKey val id: String,
    val messageId: String?,
    val kind: AssetKind,
    val title: String,
    val filePath: String,
    val mimeType: String,
    val createdAt: Long
)

data class MessageWithAttachments(
    @Embedded val message: MessageEntity,
    @Relation(parentColumn = "id", entityColumn = "messageId")
    val attachments: List<AttachmentEntity>
)
