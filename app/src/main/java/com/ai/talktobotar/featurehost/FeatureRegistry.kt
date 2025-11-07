package com.ai.talktobotar.featurehost

import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FeatureRegistry @Inject constructor(
    private val entries: Set<@JvmSuppressWildcards FeatureEntry>
) {
    fun all(): Set<FeatureEntry> = entries
}
