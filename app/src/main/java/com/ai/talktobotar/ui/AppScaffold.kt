package com.ai.talktobotar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(
    title: String,
    topBar: (@Composable () -> Unit)? = null,
    content: @Composable (AppState) -> Unit
) {
    val state = rememberAppState()

    Scaffold(
        // loại bỏ window insets mặc định để content full màn
        contentWindowInsets = WindowInsets(0),
        topBar = {
            topBar?.invoke() ?: CenterAlignedTopAppBar(
                title = { Text(title) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(state.snackbar) }
    ) { padding ->
        // ⚠️ Bỏ top padding (để topBar đè lên content)
        val ld = LocalLayoutDirection.current
        val start = padding.calculateStartPadding(ld)
        val end = padding.calculateEndPadding(ld)
        val bottom = padding.calculateBottomPadding()

        Box(
            Modifier
                .padding(start = start, end = end, bottom = bottom)
                .consumeWindowInsets(padding)
                .fillMaxSize()
        ) {
            content(state)
        }
    }
}

