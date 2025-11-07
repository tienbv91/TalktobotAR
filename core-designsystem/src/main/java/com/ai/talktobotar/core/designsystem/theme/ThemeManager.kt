package com.ai.talktobotar.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import com.ai.talktobotar.core.designsystem.AppThemeType

object ThemeManager {
    fun colorsOf(theme: AppThemeType, dark: Boolean): ColorScheme {
        return when (theme) {
            AppThemeType.LIGHT   -> LightColors
            AppThemeType.DARK    -> if (dark) DarkColors else LightColors
            AppThemeType.AMOLED  -> AmoledColors
            AppThemeType.BRAND_B -> if (dark) DarkColors else BrandBColors
            AppThemeType.FESTIVAL-> FestivalColors
        }
    }
}