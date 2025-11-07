package com.ai.talktobotar.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class Spacing(
    val x0: Dp = 0.dp,
    val x1: Dp = 4.dp,
    val x2: Dp = 8.dp,
    val x3: Dp = 12.dp,
    val x4: Dp = 16.dp,
    val x6: Dp = 24.dp,
    val x8: Dp = 32.dp,
    val screenGutter: Dp = 16.dp
)
val LocalSpacing = staticCompositionLocalOf { Spacing() }