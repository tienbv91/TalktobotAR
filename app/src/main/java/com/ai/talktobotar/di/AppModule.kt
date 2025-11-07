package com.ai.talktobotar.di

import com.ai.talktobotar.cap.media.sceneview.ui.SceneHostUiPortImpl
import com.ai.talktobotar.featureapi.ServiceLocator
import com.ai.talktobotar.featureapi.home.SceneHostUiPort
import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import com.ai.talktobotar.featureapi.toolbar.ToolbarController
import com.ai.talktobotar.ui.toolbar.ToolbarControllerImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY)
annotation class RealtimeScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton @RealtimeScope
    fun realtimeScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)


}
@Module
@InstallIn(SingletonComponent::class)
interface FeatureEntriesModule {
    // Khai báo 1 Set<FeatureEntry> có thể rỗng.
    @Multibinds
    fun featureEntries(): Set<FeatureEntry>
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SceneBindings {
    @Binds
    @IntoMap
    @ClassKey(SceneHostUiPort::class)
    abstract fun bindScenePort(impl: SceneHostUiPortImpl): Any
}

// ví dụ module khác: ToolbarController, NavigatorFactory, v.v.
@Module
@InstallIn(SingletonComponent::class)
abstract class ToolbarBindings {
    @Binds
    @IntoMap
    @ClassKey(ToolbarController::class)
    abstract fun bindToolbar(ctrl: ToolbarControllerImpl): Any
}
@Module @InstallIn(SingletonComponent::class)
object LocatorModule {
    @Provides @Singleton
    fun provideLocator(
        providers: Map<Class<*>, @JvmSuppressWildcards Provider<Any>>
    ): ServiceLocator = ServiceLocator(providers)
}