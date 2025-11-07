package com.ai.talktobotar.feature.home.impl.model


enum class Action { MOVE, ROTATE, LOOK, JUMP, DODGE }

data class Character(
    val id: Int,
    val name: String,
    val image: Int,
    val progress: Int,
    val glbAssetPath: String,
    val actions: Set<Action> = emptySet(),
    val actionGlbs: Map<Action, String> = emptyMap()
)