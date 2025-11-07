package com.ai.talktobotar.featureapi

import androidx.compose.runtime.staticCompositionLocalOf
import javax.inject.Inject
import javax.inject.Provider

class ServiceLocator @Inject constructor(
    private val providers: Map<Class<*>, @JvmSuppressWildcards Provider<Any>>
) {
    @Suppress("UNCHECKED_CAST")
    fun <T: Any> getOrNull(type: Class<T>): T? = providers[type]?.get() as? T

    @Suppress("UNCHECKED_CAST")
    fun <T: Any> get(type: Class<T>): T =
        requireNotNull(getOrNull(type)) { "Service not found: ${type.name}" }

    inline fun <reified T: Any> get(): T = get(T::class.java)
    inline fun <reified T: Any> getOrNull(): T? = getOrNull(T::class.java)
}

val LocalServices = staticCompositionLocalOf<ServiceLocator> {
    error("LocalServices not provided")
}