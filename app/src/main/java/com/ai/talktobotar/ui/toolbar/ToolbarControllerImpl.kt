package com.ai.talktobotar.ui.toolbar

import com.ai.talktobotar.featureapi.toolbar.ToolbarController
import com.ai.talktobotar.featureapi.toolbar.ToolbarSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton
import com.ai.talktobotar.core.designsystem.R
@Singleton
class ToolbarControllerImpl @Inject constructor() : ToolbarController {
    private val _spec = MutableStateFlow<ToolbarSpec>(
        ToolbarSpec.Home(              // 👈 GIÁ TRỊ MẶC ĐỊNH KHI APP VỪA MỞ
            name = "TalkToBotAR",
            progress = 0,
            avatarRes = 0,
            muted = false,
            showNavIcon = false,
            showMute = true,
            // thay icon của bạn nếu có
            muteOnRes = R.drawable.ic_volume_on,
            muteOffRes = R.drawable.ic_volume_off
        )
    )
    override val spec: StateFlow<ToolbarSpec> = _spec

    override fun set(newSpec: ToolbarSpec) {
        _spec.value = newSpec
    }

    override fun update(transform: (ToolbarSpec) -> ToolbarSpec) {
        _spec.update(transform)
    }
}