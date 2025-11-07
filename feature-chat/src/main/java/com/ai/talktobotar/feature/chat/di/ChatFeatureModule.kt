package com.ai.talktobotar.feature.chat.di

import com.ai.talktobotar.feature.chat.navigation.ChatFeatureEntry
import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface ChatFeatureModule {
    @Binds
    @IntoSet
    @Singleton
    fun bindChatEntry(impl: ChatFeatureEntry): FeatureEntry
}