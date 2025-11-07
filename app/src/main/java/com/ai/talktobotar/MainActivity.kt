package com.ai.talktobotar

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import com.ai.talktobotar.core.designsystem.toolbar.FlexibleToolbar
import com.ai.talktobotar.featureapi.LocalServices
import com.ai.talktobotar.featureapi.ServiceLocator
import com.ai.talktobotar.featureapi.toolbar.ToolbarController
import com.ai.talktobotar.featurehost.FeatureRegistry
import com.ai.talktobotar.navigation.Navigator
import com.ai.talktobotar.navigation.NavigatorImpl
import com.ai.talktobotar.ui.AppScaffold
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity: ComponentActivity() {
    @Inject lateinit var registry: FeatureRegistry
    @Inject lateinit var services: ServiceLocator
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1) Bật edge-to-edge “đúng chuẩn” (tự xử lý status/nav icon theo theme)
        enableEdgeToEdge()

        // 2) Cho phép vẽ tràn dưới system bars (Compose sẽ tự thêm padding nếu bạn dùng statusBarsPadding/nav/imePadding)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 3) Hỗ trợ tai thỏ/cutout full chiều ngang
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // 4) Làm status/nav trong suốt để nền tràn; KHÔNG ép show/hide bars để tránh xung đột IME
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        // 5) Chỉ đặt kiểu icon cho bars (không gọi show/hide)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            // tuỳ theme nền của bạn, đổi true/false cho dễ nhìn
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
            // Không ép systemBarsBehavior; để mặc định là đủ.
        }

        // 6) Đảm bảo IME “resize” (phòng khi OEM ignore manifest)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent {
            CompositionLocalProvider(LocalServices provides services) {
                val toolbarController = services.get<ToolbarController>()
                val spec by toolbarController.spec.collectAsStateWithLifecycle()
                AppScaffold(
                    title = "TalkToBotAR",
                    topBar = {
                        FlexibleToolbar(
                            spec = spec,
                            gradientBackground = false,
                            translucent = 0f
                        )
                    }
                ) { appState ->
                    val navigator: Navigator = NavigatorImpl(appState.nav)
                    val features = registry.all()

                    NavHost(
                        navController = appState.nav,
                        startDestination = "home"
                    ) {
//                        composable("home") {
//                            HomeScreen(
//                                onOpenRoute = { navigator.goRaw(it) },
//                                routesPreview = features.map { it.graphRoute }
//                            )
//                        }

                        // Đăng ký các feature khác
                        features.forEach { entry ->
                            entry.registerGraph(this, appState.nav)
                        }
                    }
                }
            }
            }

        }


}