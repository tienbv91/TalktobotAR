package com.ai.talktobotar.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.ai.talktobotar.core.designsystem.theme.AppShapes
import com.ai.talktobotar.core.designsystem.theme.AppTypography
import com.ai.talktobotar.core.designsystem.theme.Elevations
import com.ai.talktobotar.core.designsystem.theme.LocalElevations
import com.ai.talktobotar.core.designsystem.theme.LocalMotion
import com.ai.talktobotar.core.designsystem.theme.LocalSpacing
import com.ai.talktobotar.core.designsystem.theme.Motion
import com.ai.talktobotar.core.designsystem.theme.Spacing
import com.ai.talktobotar.core.designsystem.theme.ThemeManager

@Composable
fun AppTheme(
    themeType: AppThemeType = AppThemeType.LIGHT,
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // bật nếu muốn Material You (Android 12+)
    content: @Composable () -> Unit
) {
    val ctx = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        else -> ThemeManager.colorsOf(themeType, darkTheme)
    }

    CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalElevations provides Elevations(),
        LocalMotion provides Motion()
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

/** Shorthand tiện dùng trong UI */
object DS {
    val colors @Composable get() = MaterialTheme.colorScheme
    val typo   @Composable get() = MaterialTheme.typography
    val shapes @Composable get() = MaterialTheme.shapes
    val spacing @Composable get() = LocalSpacing.current
    val elevations @Composable get() = LocalElevations.current
    val motion @Composable get() = LocalMotion.current
}
