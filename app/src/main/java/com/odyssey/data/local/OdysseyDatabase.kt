package com.odyssey.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.odyssey.data.local.dao.AgentDao
import com.odyssey.data.local.dao.AssetDao
import com.odyssey.data.local.dao.DiscussionDao
import com.odyssey.data.local.dao.MessageDao
import com.odyssey.data.local.entity.AgentEntity
import com.odyssey.data.local.entity.AttachmentEntity
import com.odyssey.data.local.entity.DiscussionAgentCrossRef
import com.odyssey.data.local.entity.DiscussionEntity
import com.odyssey.data.local.entity.GeneratedAssetEntity
import com.odyssey.data.local.entity.MessageEntity

/**
 * Database lokal Odyssey. Setiap perubahan struktur WAJIB menaikkan version dan menambah
 * Migration (jangan pakai fallbackToDestructiveMigration, supaya percakapan pengguna aman).
 */
@Database(
    entities = [
        AgentEntity::class,
        DiscussionEntity::class,
        DiscussionAgentCrossRef::class,
        MessageEntity::class,
        AttachmentEntity::class,
        GeneratedAssetEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class OdysseyDatabase : RoomDatabase() {
    abstract fun agentDao(): AgentDao
    abstract fun discussionDao(): DiscussionDao
    abstract fun messageDao(): MessageDao
    abstract fun assetDao(): AssetDao
}

/** Versi 2: pesan menyimpan keterangan kesalahan bila gagal. Data lama tetap utuh. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN error TEXT")
    }
}
