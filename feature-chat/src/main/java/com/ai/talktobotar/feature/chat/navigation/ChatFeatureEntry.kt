package com.ai.talktobotar.feature.chat.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import com.ai.talktobotar.feature.chat.ui.ChatScreen
import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import com.ai.talktobotar.featureapi.navigation.Route
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatFeatureEntry @Inject constructor() : FeatureEntry {
    override val graphRoute: String = "chat"
    override val deepLinks = listOf(navDeepLink { uriPattern = "talktobot://chat" })

    override fun registerGraph(b: NavGraphBuilder, nav: NavHostController) {
        b.composable(graphRoute, deepLinks = deepLinks) {
            ChatScreen(openDetail = { id -> nav.navigate(Route.ChatDetail(id).value) },1)
        }

    }
}