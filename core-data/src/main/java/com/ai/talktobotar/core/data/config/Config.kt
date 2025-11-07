package com.ai.talktobotar.core.data.config

object Config {
    // ⚠️ DEMO: KHÔNG DÙNG production
    const val OPENAI_API_KEY = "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"
    const val OPENAI_BASE_URL = "https://api.openai.com/"
    const val RESPONSES_MODEL = "gpt-4o-mini"   // text+vision
    const val REALTIME_WS_URL = "wss://api.openai.com/v1/realtime?model=gpt-4o-realtime-preview"
}