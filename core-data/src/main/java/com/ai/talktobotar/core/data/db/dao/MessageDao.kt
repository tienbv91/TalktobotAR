package com.ai.talktobotar.core.data.db.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.ai.talktobotar.core.data.db.dto.MessageLite
import com.ai.talktobotar.core.data.db.entity.MessageEntity

@Dao
interface MessageDao {

    /* --------------------------- Insert / Update --------------------------- */

    @Insert
    suspend fun insert(entity: MessageEntity): Long

    @Update
    suspend fun update(entity: MessageEntity)

    /**
     * Tạo draft để stream (role=user/assistant).
     * sortKey nên do caller tính trước để “cặp” với message trước đó (nếu cần).
     * NEW: truyền kèm clientTurnId & utteranceLocalId để neo theo lượt/utterance.
     */
    @Transaction
    suspend fun beginDraft(
        threadId: Long,
        role: String,
        sortKey: Long = System.currentTimeMillis() * 1000,
        responseId: String? = null,
        serverOrder: Long? = null,
        inputMode: String = "text",
        clientTurnId: Long? = null,          // NEW
        utteranceLocalId: String? = null     // NEW
    ): Long {
        val now = System.currentTimeMillis()
        val draft = MessageEntity(
            threadId = threadId,
            role = role,
            text = "",
            status = "draft",
            sortKey = sortKey,
            serverOrder = serverOrder,
            responseId = responseId,
            createdAt = now,
            updatedAt = now,
            inputMode = inputMode,
            asrProcessMs = 0,
            clientTurnId = clientTurnId,         // NEW
            utteranceLocalId = utteranceLocalId  // NEW
        )
        return insert(draft)
    }

    /* --------------------------- Streaming updates --------------------------- */

    // Nối delta vào text của draft — KHÔNG đổi sortKey để giữ vị trí ổn định.
    @Query(
        """
        UPDATE messages
        SET text = text || :delta,
            updatedAt = strftime('%s','now')*1000
        WHERE id = :draftId AND status = 'draft'
        """
    )
    suspend fun appendDelta(draftId: Long, delta: String)

    // Hoàn tất draft → final — KHÔNG đổi sortKey.
    @Query(
        """
        UPDATE messages
        SET status = 'final',
            updatedAt = strftime('%s','now')*1000
        WHERE id = :draftId AND status = 'draft'
        """
    )
    suspend fun finalizeDraft(draftId: Long)

    // Tuỳ chọn: trong trường hợp bạn thật sự muốn “đẩy vị trí” (hiếm)
    @Query(
        """
        UPDATE messages
        SET sortKey = :newSortKey,
            updatedAt = strftime('%s','now')*1000
        WHERE id = :messageId
        """
    )
    suspend fun bumpSortKey(messageId: Long, newSortKey: Long)

    /* --------------------------- Clip metadata --------------------------- */

    @Query(
        """
        UPDATE messages
        SET clipPath = :clipPath,
            clipDurationMs = :clipDurationMs,
            updatedAt = strftime('%s','now')*1000
        WHERE id = :messageId
        """
    )
    suspend fun updateClipById(messageId: Long, clipPath: String, clipDurationMs: Long)

    @Query(
        """
        UPDATE messages
        SET clipPath = :clipPath,
            clipDurationMs = :clipDurationMs,
            updatedAt = strftime('%s','now')*1000
        WHERE id = (
            SELECT id FROM messages
            WHERE threadId = :threadId AND role = 'user'
            ORDER BY sortKey DESC, id DESC
            LIMIT 1
        )
        """
    )
    suspend fun updateLastUserClipInThread(threadId: Long, clipPath: String, clipDurationMs: Long)

    /* --------------------------- Paging cho UI --------------------------- */

    // Lịch sử FINAL (nhẹ): sortKey ASC, id ASC để ổn định tuyệt đối
    // THÊM baseSortKey để map vào MessageLite (UI dùng để khử trùng tail)
    @Query(
        """
        SELECT 
            id, 
            role, 
            text, 
            inputMode, 
            asrProcessMs,
            clipPath,
            clipDurationMs,
            sortKey AS baseSortKey
        FROM messages
        WHERE threadId = :threadId
          AND status = 'final'
        ORDER BY sortKey ASC, id ASC
        """
    )
    fun pagingLiteByThreadAsc(threadId: Long): PagingSource<Int, MessageLite>

    // Full entity (nếu cần)
    @Query(
        """
        SELECT * FROM messages
        WHERE threadId = :threadId
        ORDER BY sortKey ASC, id ASC
        """
    )
    fun pagingByThread(threadId: Long): PagingSource<Int, MessageEntity>

    /* --------------------------- Tìm kiếm FTS --------------------------- */

    @Query(
        """
        SELECT m.*
        FROM messages_fts f
        JOIN messages m ON m.id = f.rowid
        WHERE messages_fts MATCH :query
          AND m.threadId = :threadId
        ORDER BY m.sortKey ASC, m.id ASC
        """
    )
    fun searchInThread(threadId: Long, query: String): PagingSource<Int, MessageEntity>
}