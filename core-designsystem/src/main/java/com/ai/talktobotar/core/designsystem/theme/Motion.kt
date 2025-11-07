package com.ai.talktobotar.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf

data class Motion(
    val fast: Int = 120,
    val normal: Int = 200,
    val slow: Int = 300
)
val LocalMotion = staticCompositionLocalOf { Motion() }