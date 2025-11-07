package com.ai.talktobotar.cap.media.sceneview.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ai.talktobotar.core.contracts.media.Anchor
import com.ai.talktobotar.core.contracts.media.SceneModelControllerPort
import com.ai.talktobotar.featureapi.home.SceneHostUiPort
import javax.inject.Inject
import javax.inject.Singleton

private class ControllerAdapter(private val c: SceneModelController) : SceneModelControllerPort {
    override fun swap(path: String) = c.swap(path)
    override fun rotateY(deg: Float) = c.rotateY(deg)
    override fun lookAt(x: Float, y: Float, z: Float) = c.lookAt(x, y, z)
    override fun goTo(x: Float, y: Float, z: Float, ms: Long) = c.goTo(x, y, z, ms)
    override fun jump(h: Float, ms: Long) = c.jump(h, ms)
    override fun dodge(d: Float, ms: Long, left: Boolean) = c.dodge(d, ms, left)
}

@Singleton
class SceneHostUiPortImpl @Inject constructor() : SceneHostUiPort {
    @Composable
    override fun SceneHost(
        glbPath: String,
        userScale: Float,
        onAnchorChanged: ((Anchor) -> Unit)?,
        onReady: (() -> Unit)?,
        onControllerReady: ((SceneModelControllerPort) -> Unit)?,
        modifier: Modifier
    ) {
        SceneModelViewer(
            glbPath = glbPath,
            userScale = userScale,
            onReady = onReady,
            onControllerReady = { impl -> onControllerReady?.invoke(ControllerAdapter(impl)) },
            onAnchorChanged = { x, y, s -> onAnchorChanged?.invoke(Anchor(x, y, s)) },
            modifier = modifier
        )
    }
}