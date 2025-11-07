package com.ai.talktobotar.featureapi.navigation

sealed interface Route {
    val value: String

    data class Simple(override val value: String): Route

    data class ChatDetail(val threadId: String): Route {
        override val value: String = "chat/detail/$threadId"
        companion object { const val pattern = "chat/detail/{threadId}" }
    }
}
