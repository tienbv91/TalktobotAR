package com.ai.talktobotar.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ai.talktobotar.core.data.db.dao.MessageDao
import com.ai.talktobotar.core.data.db.dao.ThreadDao
import com.ai.talktobotar.core.data.db.entity.MessageEntity
import com.ai.talktobotar.core.data.db.entity.MessageFts
import com.ai.talktobotar.core.data.db.entity.ThreadEntity

@Database(
    entities = [
        ThreadEntity::class,
        MessageEntity::class,
        MessageFts::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun threadDao(): ThreadDao
    abstract fun messageDao(): MessageDao

    companion object {
        fun build(context: Context): AppDb =
            Room.databaseBuilder(context, AppDb::class.java, "app.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
