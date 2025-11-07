package com.ai.talktobotar.feature.home.impl.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.ai.talktobotar.core.contracts.media.SceneModelControllerPort
import com.ai.talktobotar.feature.home.impl.ui.HomeScreen
import com.ai.talktobotar.featureapi.home.SceneHostUiPort
import com.ai.talktobotar.featureapi.navigation.FeatureEntry
import javax.inject.Inject
import javax.inject.Singleton

object HomeDestinations { const val ROUTE = "home" }

@Singleton
class HomeFeatureEntry @Inject constructor(
    private val sceneHostUi: SceneHostUiPort
) : FeatureEntry {

    override val graphRoute: String = HomeDestinations.ROUTE

    override fun registerGraph(builder: NavGraphBuilder, nav: NavHostController) {
        builder.composable(graphRoute) { Content(builder=builder, nav = nav) }
    }

    @Composable
    fun Content(modifier: Modifier = Modifier,builder: NavGraphBuilder, nav: NavHostController) {
        var controller by remember { mutableStateOf<SceneModelControllerPort?>(null) }
        with(sceneHostUi) {
            HomeScreen(onOpenRoute = {route -> nav.navigate(route)},  routesPreview = emptyList())
        }
    }
}
