package com.ai.talktobotar.core.data.api

import com.ai.talktobotar.core.data.api.dto.ResponsesRequest
import com.ai.talktobotar.core.data.api.dto.ResponsesResponse
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

interface OpenAIService {
    @Headers("Content-Type: application/json")
    @POST("v1/responses")
    suspend fun responses(@Body body: ResponsesRequest): ResponsesResponse
}