package com.ai.talktobotar.core.data.db.dto

data class MessageLite(
    val id: Long,
    val role: String,
    val text: String,
    val inputMode: String?,
    val asrProcessMs: Long?,
    val clipPath: String?,
    val clipDurationMs: Long?,
    /** Khóa sort theo turn (cùng giá trị với baseSortKey dùng khi ghi DB). */
    val baseSortKey: Long? = null
)