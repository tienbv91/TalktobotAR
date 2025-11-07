package com.ai.talktobotar.core.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Thiết kế để:
 * - sortKey ổn định (định vị tuyệt đối) trong suốt vòng đời message (draft → final).
 * - id chỉ là tie-breaker.
 * - responseId/serverOrder giúp debug/sắp theo server nếu cần.
 * - NEW: clientTurnId/utteranceLocalId để neo theo lượt & utterance (tránh update nhầm).
 */
@Entity(
    tableName = "messages",
    indices = [
        Index("threadId"),
        Index("sortKey"),
        Index(value = ["threadId", "sortKey", "id"]),
        Index(value = ["threadId", "status", "sortKey", "id"]),
        Index("responseId"),
        Index("clientTurnId"),        // NEW
        Index("utteranceLocalId")     // NEW
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,

    val threadId: Long,

    /** "user" | "assistant" | "system" */
    val role: String,

    /** Nội dung (streaming sẽ nối dần) */
    val text: String = "",

    /** "draft" (đang stream) | "final" (xong) */
    val status: String = "final",

    /**
     * Khoá sắp xếp tuyệt đối: mặc định = now * 1000
     * Gợi ý: khi tạo 2 message liên tiếp (user → assistant), bạn có thể
     * dùng cùng base (now*1000) + subSeq 0/1 để chắc chắn thứ tự.
     */
    val sortKey: Long = System.currentTimeMillis() * 1000,

    /** Thứ tự server (nếu có) */
    val serverOrder: Long? = null,

    /** ID response của server (nếu muốn trace) */
    val responseId: String? = null,

    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),

    /** "text" | "voice" | "image" ... */
    val inputMode: String? = "text",

    /** ASR ms (nếu có) */
    val asrProcessMs: Long? = 0,

    /** Thông tin clip thoại của user (nếu có) */
    val clipPath: String? = null,
    val clipDurationMs: Long? = null,

    /** NEW: ID lượt do client sinh ra — duy nhất cho 1 turn (text/mic) */
    val clientTurnId: Long? = null,

    /** NEW: ID cục bộ của utterance (mic) để truy vết clip/PCM */
    val utteranceLocalId: String? = null
)
