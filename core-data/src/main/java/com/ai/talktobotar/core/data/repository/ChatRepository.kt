package com.ai.talktobotar.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.ai.talktobotar.core.data.db.dao.MessageDao
import com.ai.talktobotar.core.data.db.dto.MessageLite
import com.ai.talktobotar.core.data.db.entity.MessageEntity
import com.ai.talktobotar.core.util.launchThrottled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Repository chuẩn hoá thứ tự theo turn:
 * - Mỗi turn sử dụng 1 baseSortKey = now * 1000
 * - user message: sortKey = base
 * - assistant message: sortKey = base + 1
 * -> Không đổi sortKey trong suốt vòng đời draft -> final để UI không nhảy vị trí.
 * NEW: truyền/lưu clientTurnId (+ utteranceLocalId cho mic) để neo theo lượt/utterance.
 */
class ChatRepository @Inject constructor(
    private val dao: MessageDao
) {

    /* ------------------------------ Paging ------------------------------ */

    /** Paging "nhẹ" cho UI (chỉ trường cần thiết), FINAL-only, ổn định theo sortKey ASC, id ASC */
    fun pagingLite(threadId: Long): Flow<PagingData<MessageLite>> =
        Pager(PagingConfig(pageSize = 30, enablePlaceholders = false)) {
            dao.pagingLiteByThreadAsc(threadId)
        }.flow

    /** Paging full entity nếu UI cần dữ liệu đầy đủ (cả draft & final) */
    fun pagingFull(threadId: Long): Flow<PagingData<MessageEntity>> =
        Pager(PagingConfig(pageSize = 30, enablePlaceholders = false)) {
            dao.pagingByThread(threadId)
        }.flow

    /* ----------------------- Turn helpers / sortKey ---------------------- */

    /** Tạo base sortKey cho 1 turn */
    private val lastBase = java.util.concurrent.atomic.AtomicLong(0L)

    /** Base tăng đơn điệu, chừa slot cho user(+0) & assistant(+1) */
    fun newTurnBaseSortKey(): Long {
        val now = System.currentTimeMillis() * 1000   // giữ thang *1000 nếu muốn
        while (true) {
            val prev = lastBase.get()
            // +2 để chắc chắn turn mới > turn cũ (vì mỗi turn dùng 2 slot)
            val candidate = maxOf(now, prev + 2)
            if (lastBase.compareAndSet(prev, candidate)) return candidate
        }
    }

    /** user -> base, assistant -> base + 1 */
    fun sortKeyForUser(base: Long) = base
    fun sortKeyForAssistant(base: Long) = base + 1

    /* -------------------------- USER (Text/Voice) ------------------------ */

    /**
     * One-shot thêm user message FINAL (text hoặc đã có transcript).
     * Trả về Pair<messageId, baseSortKey> để dùng cho assistant ngay sau đó.
     * NEW: nhận clientTurnId/utteranceLocalId để neo theo lượt.
     */
    suspend fun addUserFinalOneShot(
        threadId: Long,
        text: String,
        inputMode: String = "text",
        asrProcessMs: Long? = 0L,
        clipPath: String? = null,
        clipDurationMs: Long? = null,
        baseSortKey: Long = newTurnBaseSortKey(),
        clientTurnId: Long? = null,                 // NEW
        utteranceLocalId: String? = null            // NEW
    ): Pair<Long, Long> {
        val id = dao.insert(
            MessageEntity(
                threadId = threadId,
                role = "user",
                text = text,
                status = "final",
                sortKey = sortKeyForUser(baseSortKey),
                inputMode = inputMode,
                asrProcessMs = asrProcessMs,
                clipPath = clipPath,
                clipDurationMs = clipDurationMs,
                clientTurnId = clientTurnId,        // NEW
                utteranceLocalId = utteranceLocalId // NEW
            )
        )
        return id to baseSortKey
    }

    /**
     * Bắt đầu 1 user draft (ví dụ đang ghi âm/STT stream). Trả về Pair<draftId, baseSortKey>.
     * Caller sẽ append partial transcript dần và finalize sau.
     * NEW: nhận clientTurnId/utteranceLocalId.
     */
    suspend fun beginUserDraft(
        threadId: Long,
        baseSortKey: Long = newTurnBaseSortKey(),
        inputMode: String = "voice",
        clientTurnId: Long? = null,                // NEW
        utteranceLocalId: String? = null           // NEW
    ): Pair<Long, Long> {
        val id = dao.beginDraft(
            threadId = threadId,
            role = "user",
            sortKey = sortKeyForUser(baseSortKey),
            responseId = null,
            serverOrder = null,
            inputMode = inputMode,
            clientTurnId = clientTurnId,           // NEW
            utteranceLocalId = utteranceLocalId    // NEW
        )
        return id to baseSortKey
    }

    /** Append partial transcript cho user draft (không đổi sortKey) */
    fun appendUserPartialThrottled(
        scope: CoroutineScope,
        draftId: Long,
        delta: String,
        periodMs: Long = 120L
    ): Job = scope.launchThrottled(periodMs) {
        if (delta.isNotEmpty()) {
            dao.appendDelta(draftId, delta)
        }
    }

    /**
     * Finalize user draft, có thể kèm final tail transcript.
     * Có thể cập nhật luôn clip info & asrProcessMs nếu có.
     */
    suspend fun finalizeUserDraft(
        draftId: Long,
        finalTextTail: String? = null,
        clipPath: String? = null,
        clipDurationMs: Long? = null,
        asrProcessMs: Long? = null
    ) {
        if (!finalTextTail.isNullOrEmpty()) {
            dao.appendDelta(draftId, finalTextTail)
        }
        dao.finalizeDraft(draftId)
        if (clipPath != null && clipDurationMs != null) {
            dao.updateClipById(draftId, clipPath, clipDurationMs)
        }
        if (asrProcessMs != null) {
            // nếu cần, thêm query riêng để update asrProcessMs
        }
    }

    /** Nếu không giữ id, cập nhật clip cho user message CUỐI cùng trong thread */
    suspend fun updateLastUserVoiceClip(threadId: Long, clipPath: String, clipDurationMs: Long) {
        dao.updateLastUserClipInThread(threadId, clipPath, clipDurationMs)
    }

    /** Nếu giữ id user message */
    suspend fun updateUserVoiceClipById(messageId: Long, clipPath: String, clipDurationMs: Long) {
        dao.updateClipById(messageId, clipPath, clipDurationMs)
    }

    /* --------------------------- ASSISTANT (TTS) -------------------------- */

    /**
     * Bắt đầu assistant draft cho turn hiện tại.
     * Nên truyền cùng baseSortKey với user (assistant = base + 1).
     * Có thể truyền responseId/serverOrder để trace theo server.
     * NEW: truyền clientTurnId để cặp với lượt user tương ứng.
     */
    suspend fun beginAssistantDraft(
        threadId: Long,
        baseSortKey: Long,
        responseId: String? = null,
        serverOrder: Long? = null,
        clientTurnId: Long? = null              // NEW
    ): Long = dao.beginDraft(
        threadId = threadId,
        role = "assistant",
        sortKey = sortKeyForAssistant(baseSortKey),
        responseId = responseId,
        serverOrder = serverOrder,
        inputMode = "text",
        clientTurnId = clientTurnId,            // NEW
        utteranceLocalId = null
    )

    /** Append delta text cho assistant draft (throttled) */
    fun appendAssistantDeltaThrottled(
        scope: CoroutineScope,
        draftId: Long,
        delta: String,
        periodMs: Long = 240L
    ): Job = scope.launchThrottled(periodMs) {
        if (delta.isNotEmpty()) {
            dao.appendDelta(draftId, delta)
        }
    }

    /** Finalize assistant draft, có thể kèm final tail nếu server done mà text còn thiếu */
    suspend fun finalizeAssistant(draftId: Long, finalTextIfAny: String?) {
        if (!finalTextIfAny.isNullOrBlank()) {
            dao.appendDelta(draftId, finalTextIfAny)
        }
        dao.finalizeDraft(draftId)
    }
}
