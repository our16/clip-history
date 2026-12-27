package com.cliphistory.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * 复制记录仓库。
 *
 * - 所有数据库操作都在单线程执行器里串行完成，调用方（无障碍服务、界面）不会被阻塞。
 * - 超过 3 天的记录在启动、新增、清理和界面定时检查时删除。
 * - 相同文本再次复制时只把它移到最前，不产生重复条目。
 */
object ClipRepository {

    const val MAX_ITEMS = 2000
    const val MAX_TEXT_CHARS = 500_000

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "clip-db").apply { isDaemon = true }
    }

    @Volatile
    private var initialized = false
    private lateinit var appContext: Context
    private lateinit var helper: ClipDatabase

    private val _clips = MutableStateFlow<List<ClipEntry>>(emptyList())
    val clips: StateFlow<List<ClipEntry>> = _clips.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        helper = ClipDatabase(appContext)
        initialized = true
        executor.execute {
            runCatching {
                purgeAndReloadSync(System.currentTimeMillis())
            }
        }
    }

    /** 异步新增一条记录。空白/超长文本由调用方或这里过滤。 */
    fun add(context: Context, rawText: String, sourcePackage: String?) {
        init(context)
        if (rawText.isBlank() || rawText.length > MAX_TEXT_CHARS) return
        val text = rawText
        val source = sourcePackage?.takeIf { it.isNotBlank() }
        executor.execute {
            runCatching { addSync(text, source) }
        }
    }

    /** 删除指定记录。 */
    fun delete(context: Context, ids: Set<Long>) {
        init(context)
        if (ids.isEmpty()) return
        val copy = ids.toList()
        executor.execute {
            runCatching {
                val db = helper.writableDatabase
                val placeholders = copy.joinToString(",") { "?" }
                db.delete("clips", "id IN ($placeholders)", copy.map { it.toString() }.toTypedArray())
                reloadSync(db, System.currentTimeMillis())
            }
        }
    }

    /** 清空全部记录。 */
    fun clear(context: Context) {
        init(context)
        executor.execute {
            runCatching {
                val db = helper.writableDatabase
                db.delete("clips", null, null)
                _clips.value = emptyList()
            }
        }
    }

    /** 清理过期记录并刷新列表。 */
    fun purgeExpired(context: Context) {
        init(context)
        executor.execute {
            runCatching { purgeAndReloadSync(System.currentTimeMillis()) }
        }
    }

    private fun addSync(text: String, source: String?) {
        val now = System.currentTimeMillis()
        val db = helper.writableDatabase
        val hash = sha256(text)
        db.beginTransaction()
        try {
            db.delete("clips", "created_at <= ?", arrayOf((now - Retention.DURATION_MS).toString()))

            var existingId: Long? = null
            db.query(
                "clips",
                arrayOf("id", "text"),
                "text_hash = ?",
                arrayOf(hash),
                null,
                null,
                "created_at DESC, id DESC",
                "1",
            ).use { c ->
                if (c.moveToFirst() && c.getString(1) == text) existingId = c.getLong(0)
            }

            if (existingId != null) {
                val values = ContentValues().apply {
                    put("created_at", now)
                    put("source_pkg", source)
                }
                db.update("clips", values, "id = ?", arrayOf(existingId.toString()))
            } else {
                val values = ContentValues().apply {
                    put("text", text)
                    put("text_hash", hash)
                    put("created_at", now)
                    put("source_pkg", source)
                }
                db.insertOrThrow("clips", null, values)
            }

            // 条数上限只作为超大使用量时的保险；正常情况由 3 天保留期控制。
            db.execSQL(
                "DELETE FROM clips WHERE id NOT IN " +
                    "(SELECT id FROM clips ORDER BY created_at DESC, id DESC LIMIT $MAX_ITEMS)"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        reloadSync(db, now)
    }

    private fun purgeAndReloadSync(now: Long) {
        val db = helper.writableDatabase
        db.delete("clips", "created_at <= ?", arrayOf((now - Retention.DURATION_MS).toString()))
        reloadSync(db, now)
    }

    private fun reloadSync(db: SQLiteDatabase, now: Long) {
        db.delete("clips", "created_at <= ?", arrayOf((now - Retention.DURATION_MS).toString()))
        val list = ArrayList<ClipEntry>()
        db.query(
            "clips",
            arrayOf("id", "text", "created_at", "source_pkg"),
            null,
            null,
            null,
            null,
            "created_at DESC, id DESC",
            MAX_ITEMS.toString(),
        ).use { c ->
            val idIdx = c.getColumnIndexOrThrow("id")
            val textIdx = c.getColumnIndexOrThrow("text")
            val timeIdx = c.getColumnIndexOrThrow("created_at")
            val srcIdx = c.getColumnIndexOrThrow("source_pkg")
            while (c.moveToNext()) {
                list.add(
                    ClipEntry(
                        id = c.getLong(idIdx),
                        text = c.getString(textIdx),
                        createdAt = c.getLong(timeIdx),
                        sourcePackage = if (c.isNull(srcIdx)) null else c.getString(srcIdx),
                    )
                )
            }
        }
        _clips.value = list
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) out.append("%02x".format(b))
        return out.toString()
    }
}
