package com.ai.talktobotar.featureapi.toolbar

import kotlinx.coroutines.flow.StateFlow

interface ToolbarController {
    val spec: StateFlow<ToolbarSpec>
    fun set(newSpec: ToolbarSpec)
    fun update(transform: (ToolbarSpec) -> ToolbarSpec)
}