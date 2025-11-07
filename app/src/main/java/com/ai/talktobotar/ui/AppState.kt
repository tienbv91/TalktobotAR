package com.ai.talktobotar.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CoroutineScope

@Stable
class AppState(
    val nav: NavHostController,
    val snackbar: SnackbarHostState,
    val scope: CoroutineScope
)

@Composable
fun rememberAppState(
    nav: NavHostController = rememberNavController(),
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    scope: CoroutineScope = rememberCoroutineScope()
) = remember { AppState(nav, snackbar, scope) }
