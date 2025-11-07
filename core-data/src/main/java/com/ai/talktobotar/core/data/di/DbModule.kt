package com.ai.talktobotar.core.data.di

import android.content.Context
import androidx.room.Room
import com.ai.talktobotar.core.data.db.AppDb
import com.ai.talktobotar.core.data.db.dao.MessageDao
import com.ai.talktobotar.core.data.db.dao.ThreadDao
import com.ai.talktobotar.core.data.db.MIGRATION_1_2
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DbModule {

    @Provides
    @Singleton
    fun provideDb(@ApplicationContext ctx: Context): AppDb =
        Room.databaseBuilder(ctx, AppDb::class.java, "talktobot.db")
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_1_2) // Nếu fresh install, có thể bỏ; giữ để upgrade sau này
            .build()

    @Provides
    fun provideThreadDao(db: AppDb): ThreadDao = db.threadDao()

    @Provides
    fun provideMessageDao(db: AppDb): MessageDao = db.messageDao()
}
