package com.ai.talktobotar.core.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.ai.talktobotar.core.data.db.entity.ThreadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadDao {
    @Insert
    suspend fun insert(t: ThreadEntity): Long

    @Query("SELECT * FROM threads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ThreadEntity>>
}