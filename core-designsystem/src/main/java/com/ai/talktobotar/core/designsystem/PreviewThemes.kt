package com.ai.talktobotar.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "Light", showBackground = true)
@Composable fun PreviewLight() { AppTheme(AppThemeType.LIGHT) {} }

@Preview(name = "Dark", showBackground = true)
@Composable fun PreviewDark() { AppTheme(AppThemeType.DARK, darkTheme = true) {} }

@Preview(name = "Amoled", showBackground = true)
@Composable fun PreviewAmoled() { AppTheme(AppThemeType.AMOLED, darkTheme = true) {} }

@Preview(name = "BrandB", showBackground = true)
@Composable fun PreviewBrandB() { AppTheme(AppThemeType.BRAND_B) {} }

@Preview(name = "Festival", showBackground = true)
@Composable fun PreviewFestival() { AppTheme(AppThemeType.FESTIVAL) {} }