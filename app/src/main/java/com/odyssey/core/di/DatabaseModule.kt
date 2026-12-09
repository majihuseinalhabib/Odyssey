package com.odyssey.core.di

import android.content.Context
import androidx.room.Room
import com.odyssey.data.local.MIGRATION_1_2
import com.odyssey.data.local.OdysseyDatabase
import com.odyssey.data.local.dao.AgentDao
import com.odyssey.data.local.dao.AssetDao
import com.odyssey.data.local.dao.DiscussionDao
import com.odyssey.data.local.dao.MessageDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OdysseyDatabase =
        Room.databaseBuilder(context, OdysseyDatabase::class.java, "odyssey.db")
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides
    fun provideAgentDao(db: OdysseyDatabase): AgentDao = db.agentDao()

    @Provides
    fun provideDiscussionDao(db: OdysseyDatabase): DiscussionDao = db.discussionDao()

    @Provides
    fun provideMessageDao(db: OdysseyDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideAssetDao(db: OdysseyDatabase): AssetDao = db.assetDao()
}
