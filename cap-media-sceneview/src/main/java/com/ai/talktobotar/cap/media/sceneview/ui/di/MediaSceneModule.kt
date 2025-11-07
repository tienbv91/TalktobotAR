package com.ai.talktobotar.cap.media.sceneview.ui.di

import com.ai.talktobotar.cap.media.sceneview.ui.SceneHostUiPortImpl
import com.ai.talktobotar.featureapi.home.SceneHostUiPort
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaSceneModule {
    @Binds @Singleton
    abstract fun bindSceneHostUiPort(impl: SceneHostUiPortImpl): SceneHostUiPort
}