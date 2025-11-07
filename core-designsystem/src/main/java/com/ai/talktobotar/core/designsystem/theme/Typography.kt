package com.ai.talktobotar.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// TODO: nếu muốn dùng font custom, tạo res/font/*.ttf và thay FontFamily.Default
val AppFont = FontFamily.Default

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 48.sp),
    headlineMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = AppFont, fontWeight = FontWeight.Medium, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = AppFont, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = AppFont, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = AppFont, fontSize = 11.sp)
)