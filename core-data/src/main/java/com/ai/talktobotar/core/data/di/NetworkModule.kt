package com.ai.talktobotar.core.data.di

import com.ai.talktobotar.core.data.api.OpenAIService
import com.ai.talktobotar.core.data.config.Config
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AuthClient
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class WsClient
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RealtimeScope
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides @Singleton
    fun authInterceptor(): Interceptor = Interceptor { chain ->
        val req = chain.request().newBuilder()
            .addHeader("Authorization", "Bearer ${Config.OPENAI_API_KEY}")
            .build()
        chain.proceed(req)
    }

    @Provides @Singleton @AuthClient
    fun okHttpAuth(auth: Interceptor): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(auth)
            .build()

    @Provides @Singleton @WsClient
    fun okHttpWs(): OkHttpClient =
        OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .build()

    @Provides @Singleton
    fun retrofit(@AuthClient ok: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(Config.OPENAI_BASE_URL)
            .client(ok)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
    @Provides
    @Singleton
    @RealtimeScope
    fun provideRealtimeScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Provides @Singleton
    fun openAIService(rt: Retrofit): OpenAIService =
        rt.create(OpenAIService::class.java)
}
