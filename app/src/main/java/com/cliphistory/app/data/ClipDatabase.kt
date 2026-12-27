package com.cliphistory.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 应用私有的 SQLite 数据库，只保存文本、时间和来源包名。 */
class ClipDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE clips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                text_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                source_pkg TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_clips_created ON clips(created_at DESC, id DESC)")
        db.execSQL("CREATE INDEX idx_clips_hash ON clips(text_hash)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 第一版，没有历史迁移。
    }

    companion object {
        const val NAME = "clips.db"
        const val VERSION = 1
    }
}
