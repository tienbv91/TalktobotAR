package com.ai.talktobotar.featureapi.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.ai.talktobotar.core.contracts.media.Anchor
import com.ai.talktobotar.core.contracts.media.SceneModelControllerPort
import com.ai.talktobotar.featureapi.LocalServices


interface SceneHostUiPort {
    @Composable
    fun SceneHost(
        glbPath: String,
        userScale: Float = 0.8f,
        onAnchorChanged: ((Anchor) -> Unit)? = null,
        onReady: (() -> Unit)? = null,
        onControllerReady: ((SceneModelControllerPort) -> Unit)? = null,
        modifier: Modifier = Modifier
    )
}


/** Wrapper để feature gọi thẳng `SceneHost(...)` như bạn đang dùng */
@Composable
fun SceneHost(
    glbPath: String,
    modifier: Modifier = Modifier,
    userScale: Float = 0.8f,
    onReady: (() -> Unit)? = null,
    onControllerReady: ((SceneModelControllerPort) -> Unit)? = null,
    onAnchorChanged: ((xPx: Int, yPx: Int, scale: Float) -> Unit)? = null
) {
    val services = LocalServices.current
    // Lấy port typesafe từ ServiceLocator
    val port = services.get<SceneHostUiPort>()
    with(port) {
        SceneHost(
            glbPath = glbPath,
            userScale = userScale,
            onAnchorChanged = onAnchorChanged?.let { cb ->
                { a -> cb(a.xPx, a.yPx, a.scale) }
            },
            onReady = onReady,
            onControllerReady = onControllerReady,
            modifier = modifier
        )
    }
}