package com.ai.talktobotar.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Brand A
private val Blue = Color(0xFF4A6CF7)
private val Sky  = Color(0xFF4A90E2)
private val Error = Color(0xFFEF4444)

// Brand B (ví dụ tông cam)
private val BrandB_Primary   = Color(0xFFFF5722)
private val BrandB_Secondary = Color(0xFFFF9800)
private val BrandB_Background= Color(0xFFFFF3E0)
private val BrandB_OnBg      = Color(0xFF4E342E)

// Festival (ví dụ sự kiện)
private val Festival_Primary = Color(0xFFE91E63)
private val Festival_Secondary= Color(0xFFFFC107)
private val Festival_Background= Color(0xFFFFF8E1)
private val Festival_OnBg    = Color(0xFF880E4F)

val LightColors: ColorScheme = lightColorScheme(
    primary = Blue,
    secondary = Sky,
    error = Error,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF000000)
)

val DarkColors: ColorScheme = darkColorScheme(
    primary = Sky,
    secondary = Blue,
    error = Error,
    background = Color(0xFF121212),
    surface = Color(0xFF1A1A1A),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF)
)

// Màu cho AMOLED: nền tuyệt đối đen
val AmoledColors: ColorScheme = darkColorScheme(
    primary = Sky,
    secondary = Blue,
    error = Error,
    background = Color.Black,
    surface = Color.Black,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White
)

val BrandBColors: ColorScheme = lightColorScheme(
    primary = BrandB_Primary,
    secondary = BrandB_Secondary,
    error = Error,
    background = BrandB_Background,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = BrandB_OnBg,
    onSurface = Color(0xFF333333)
)

val FestivalColors: ColorScheme = lightColorScheme(
    primary = Festival_Primary,
    secondary = Festival_Secondary,
    error = Error,
    background = Festival_Background,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = Festival_OnBg,
    onSurface = Color(0xFF333333)
)