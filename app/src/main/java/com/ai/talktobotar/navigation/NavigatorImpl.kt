package com.ai.talktobotar.navigation

import androidx.navigation.NavHostController
import com.ai.talktobotar.featureapi.navigation.Route

class NavigatorImpl(private val nav: NavHostController) : Navigator {

    override fun go(route: Route) = nav.navigate(route.value)

    override fun goRaw(route: String) = nav.navigate(route)

    override fun back(): Boolean = nav.popBackStack() // <-- khớp kiểu trả về
}
