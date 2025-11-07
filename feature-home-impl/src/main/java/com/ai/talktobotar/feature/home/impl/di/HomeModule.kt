package com.ai.talktobotar.feature.home.impl.di

import com.ai.talktobotar.feature.home.impl.data.HomeRepository
import com.ai.talktobotar.feature.home.impl.data.HomeRepositoryImpl
import com.ai.talktobotar.feature.home.impl.navigation.HomeFeatureEntry
import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeModule {
    @Binds @Singleton
    internal abstract fun bindRepository(impl: HomeRepositoryImpl): HomeRepository

    // Đưa entry vào Set<FeatureEntry> để App tự gom và registerGraph
    @Binds @IntoSet
    abstract fun bindHomeEntry(entry: HomeFeatureEntry): FeatureEntry
}