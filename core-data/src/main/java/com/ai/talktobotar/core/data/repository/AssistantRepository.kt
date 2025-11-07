package com.ai.talktobotar.core.data.repository


import com.ai.talktobotar.core.data.api.OpenAIService
import com.ai.talktobotar.core.data.api.dto.ContentPart
import com.ai.talktobotar.core.data.api.dto.InputItem
import com.ai.talktobotar.core.data.api.dto.ResponsesRequest
import com.ai.talktobotar.core.data.config.Config
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AssistantRepository @Inject constructor(
    private val openAI: OpenAIService
) {
    suspend fun askTextImages(text: String?, images: List<String>): String {
        val content = buildList {
            if (!text.isNullOrBlank()) add(ContentPart(type = "input_text", text = text))
            images.forEach { add(ContentPart(type = "input_image", imageUrl = it)) }
        }
        val req = ResponsesRequest(
            model = Config.RESPONSES_MODEL,
            input = listOf(InputItem(role = "user", content = content)),
            stream = false
        )
        val res = openAI.responses(req)
        return res.outputText.orEmpty()
    }
}