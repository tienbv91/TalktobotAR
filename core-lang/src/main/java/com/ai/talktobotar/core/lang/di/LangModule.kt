package com.ai.talktobotar.core.lang.di
import com.ai.talktobotar.core.lang.LangDetector
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LangModule {
    @Provides @Singleton
    fun provideLangDetector(): LangDetector = LangDetector()
}