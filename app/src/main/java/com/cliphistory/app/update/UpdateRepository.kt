package com.cliphistory.app.update

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.cliphistory.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 更新检查与下载。
 *
 * - 更新索引 `index.json` 托管在仓库 main 分支；同时查询 gh-proxy、ghfast、jsDelivr 等国内加速镜像，
 *   取 `versionCode` 最高的有效索引，避免某个 CDN 缓存旧文件导致错过更新；镜像都失败时才直连 GitHub Raw。
 * - `index.json` 里为每个 APK 列出国外/国内下载地址；下载时逐个尝试，并校验文件大小与 SHA-256。
 * - 只有更新流程会访问网络，不上传任何剪贴板历史或设备标识。
 */
object UpdateRepository {

    private const val MAX_INDEX_BYTES = 256 * 1024
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val INDEX_CONNECT_TIMEOUT_MS = 4_000
    private const val INDEX_READ_TIMEOUT_MS = 7_000

    /** 国内加速镜像：依次查询并取版本号最高者。 */
    private val MIRROR_INDEX_URLS = listOf(
        "https://gh-proxy.com/https://raw.githubusercontent.com/our16/clip-history/main/index.json",
        "https://ghfast.top/https://raw.githubusercontent.com/our16/clip-history/main/index.json",
        "https://cdn.jsdelivr.net/gh/our16/clip-history@main/index.json",
    )

    /** 所有镜像都不可用时才尝试的 GitHub Raw 直连。 */
    private val FALLBACK_INDEX_URLS = listOf(
        "https://raw.githubusercontent.com/our16/clip-history/main/index.json",
    )

    fun candidateIndexUrls(): List<String> = buildList {
        // debug 包可用模拟器宿主机上的本地索引做端到端验证；release 包该字段为空。
        if (BuildConfig.DEBUG && BuildConfig.DEBUG_UPDATE_INDEX_URL.isNotBlank()) {
            add(BuildConfig.DEBUG_UPDATE_INDEX_URL)
        }
        addAll(MIRROR_INDEX_URLS)
        addAll(FALLBACK_INDEX_URLS)
    }

    suspend fun fetchLatest(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        // debug 包存在本地 mock 索引时，以它为准，方便端到端验证。
        if (BuildConfig.DEBUG && BuildConfig.DEBUG_UPDATE_INDEX_URL.isNotBlank()) {
            val local = fetchIndex(BuildConfig.DEBUG_UPDATE_INDEX_URL)
            local.getOrNull()?.let { return@withContext Result.success(it) }
        }

        var best: UpdateInfo? = null
        var lastError: String? = null

        suspend fun collect(urls: List<String>) {
            for (url in urls) {
                currentCoroutineContext().ensureActive()
                fetchIndex(url)
                    .onSuccess { info ->
                        val current = best
                        if (current == null || info.versionCode > current.versionCode) best = info
                    }
                    .onFailure { lastError = it.message }
            }
        }

        collect(MIRROR_INDEX_URLS)
        if (best == null) collect(FALLBACK_INDEX_URLS)

        best?.let { Result.success(it) }
            ?: Result.failure(IOException(lastError ?: "无法连接更新服务器"))
    }

    private fun fetchIndex(rawUrl: String): Result<UpdateInfo> {
        val url = normalizeUrl(rawUrl) ?: return Result.failure(IOException("更新地址无效"))
        val conn = try {
            open(withCacheBust(url), INDEX_CONNECT_TIMEOUT_MS, INDEX_READ_TIMEOUT_MS)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                Result.failure(IOException("HTTP $code"))
            } else {
                val body = conn.inputStream.use { readLimited(it, MAX_INDEX_BYTES) }
                Result.success(UpdateIndexParser.parse(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun withCacheBust(url: String): String {
        if (BuildConfig.DEBUG && url == BuildConfig.DEBUG_UPDATE_INDEX_URL) return url
        return url + (if ('?' in url) "&" else "?") + "ts=" + System.currentTimeMillis()
    }

    /**
     * 依次尝试 `info.urls`，下载到 `dir/info.apkName`。
     * 每个地址都要通过大小与 SHA-256 校验；失败则换下一个镜像。
     */
    suspend fun download(
        info: UpdateInfo,
        dir: File,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) {
            return@withContext Result.failure(IOException("无法创建更新目录"))
        }
        // 清理上一次遗留的更新包/半成品，避免占用缓存。
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }

        val target = File(dir, info.apkName)
        val part = File(dir, info.apkName + ".part")
        val urls = info.urls.mapNotNull { normalizeUrl(it) }
        if (urls.isEmpty()) return@withContext Result.failure(IOException("没有可用的下载地址"))

        var lastError: String? = null
        for (url in urls) {
            currentCoroutineContext().ensureActive()
            part.delete()
            val conn = try {
                open(url)
            } catch (e: Exception) {
                lastError = e.message
                continue
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = "HTTP $code"
                    continue
                }
                val expected = if (info.size > 0L) info.size else conn.contentLengthLong.coerceAtLeast(0L)
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var lastReported = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            total += n
                            if (expected > 0L && (total - lastReported >= 64 * 1024 || total >= expected)) {
                                lastReported = total
                                onProgress((total.toFloat() / expected.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (info.size > 0L && total != info.size) {
                    lastError = "文件大小不匹配"
                    continue
                }
                if (actualHash != info.sha256) {
                    lastError = "SHA-256 校验失败"
                    continue
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    lastError = "保存安装包失败"
                    continue
                }
                onProgress(1f)
                return@withContext Result.success(target)
            } catch (e: CancellationException) {
                part.delete()
                throw e
            } catch (e: Exception) {
                lastError = e.message ?: "下载中断"
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        part.delete()
        Result.failure(IOException(lastError ?: "下载失败"))
    }

    /** 下载完成后的二次校验：包名、versionCode 必须和索引一致，且高于当前版本。 */
    fun validateApk(context: Context, file: File, info: UpdateInfo): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val archive = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull() ?: return false
        if (archive.packageName != context.packageName) return false
        val code = PackageInfoCompat.getLongVersionCode(archive)
        return code == info.versionCode && code > BuildConfig.VERSION_CODE.toLong()
    }

    private fun normalizeUrl(raw: String): String? {
        val url = raw.trim()
        val allowed = if (BuildConfig.DEBUG) {
            url.startsWith("https://") || url.startsWith("http://")
        } else {
            url.startsWith("https://")
        }
        return url.takeIf { allowed }
    }

    private fun open(
        url: String,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty(
            "User-Agent",
            "ClipHistory/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.SDK_INT})",
        )
        return conn
    }

    private fun readLimited(input: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > maxBytes) throw IOException("响应过大")
            out.write(buffer, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
