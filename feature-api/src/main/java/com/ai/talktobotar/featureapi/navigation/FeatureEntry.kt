package com.ai.talktobotar.featureapi.navigation

import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController

/**
 * Mỗi feature cài 1 FeatureEntry và @IntoSet để app tự thu thập.
 */
interface FeatureEntry {
    /** Route gốc của feature (graph route), vd: "chat". */
    val graphRoute: String

    /** Deep links (nếu có). */
    val deepLinks: List<NavDeepLink> get() = emptyList()

    /** Đăng ký toàn bộ destinations/graph của feature. */
    fun registerGraph(builder: NavGraphBuilder, nav: NavHostController)
}
