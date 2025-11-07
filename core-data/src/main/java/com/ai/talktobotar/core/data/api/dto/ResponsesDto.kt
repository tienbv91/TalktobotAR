package com.ai.talktobotar.core.data.api.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Yêu cầu gửi tới endpoint /v1/responses
 */
@JsonClass(generateAdapter = true)
data class ResponsesRequest(
    val model: String,
    val input: List<InputItem>,
    val stream: Boolean = false
)

/**
 * Mỗi lượt chat gồm vai trò (user/assistant/system) + danh sách nội dung.
 */
@JsonClass(generateAdapter = true)
data class InputItem(
    val role: String,                      // "user" | "assistant"
    val content: List<ContentPart>
)

/**
 * Phần nội dung (text hoặc image)
 * Có thể mở rộng thêm kiểu mới (input_audio, input_video...)
 */
@JsonClass(generateAdapter = true)
data class ContentPart(
    val type: String,                      // "input_text" | "input_image"
    val text: String? = null,
    @Json(name = "image_url")
    val imageUrl: String? = null
)

/**
 * Kết quả phản hồi từ API /v1/responses
 */
@JsonClass(generateAdapter = true)
data class ResponsesResponse(
    @Json(name = "output_text")
    val outputText: String? = null,

    /** Dữ liệu chi tiết (tuỳ model trả về) */
    val output: List<OutputItem>? = null
)

/**
 * Mô tả từng phần tử trong mảng output.
 * Bạn có thể mở rộng thêm nếu server trả nhiều loại dữ liệu (text, audio, image...)
 */
@JsonClass(generateAdapter = true)
data class OutputItem(
    val type: String? = null,              // e.g. "output_text"
    val text: String? = null,
    @Json(name = "image_url")
    val imageUrl: String? = null
)
