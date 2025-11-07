package com.ai.talktobotar.core.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
      CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts4(
        text, content='messages'
      )
    """.trimIndent())
        db.execSQL("INSERT INTO messages_fts(rowid, text) SELECT id, text FROM messages;")
    }
}