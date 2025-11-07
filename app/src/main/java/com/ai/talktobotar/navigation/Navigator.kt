package com.ai.talktobotar.navigation

import com.ai.talktobotar.featureapi.navigation.Route


interface Navigator {
    fun go(route: Route)
    fun goRaw(route: String)
    fun back(): Boolean
}
