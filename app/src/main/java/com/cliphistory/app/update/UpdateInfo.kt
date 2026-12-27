package com.cliphistory.app.update

import org.json.JSONObject

/** 从项目根目录 `index.json` 解析出的最新版本信息。 */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val minSdk: Int,
    val publishedAt: String,
    val notes: List<String>,
    val apkName: String,
    val size: Long,
    val sha256: String,
    val urls: List<String>,
)

/**
 * `index.json` 格式：
 * {
 *   "schema": 1,
 *   "latest": {
 *     "versionCode": 3, "versionName": "1.2.0", "minSdk": 26, "publishedAt": "2026-12-27",
 *     "notes": ["..."],
 *     "apk": {
 *       "name": "ClipHistory-v1.2.0.apk", "size": 1234567, "sha256": "64位十六进制",
 *       "urls": ["https://github.com/.../ClipHistory-v1.2.0.apk", "https://ghfast.top/https://github.com/..."]
 *     }
 *   }
 * }
 */
object UpdateIndexParser {

    fun parse(json: String): UpdateInfo {
        val root = JSONObject(json)
        val latest = root.optJSONObject("latest") ?: root
        val apk = latest.optJSONObject("apk") ?: throw IllegalArgumentException("缺少 apk 字段")

        val versionCode = latest.optLong("versionCode", 0L)
        require(versionCode > 0L) { "versionCode 无效" }
        val versionName = latest.optString("versionName").trim()
        require(versionName.isNotEmpty()) { "versionName 无效" }
        val sha256 = apk.optString("sha256").trim().lowercase()
        require(sha256.matches(Regex("[0-9a-f]{64}"))) { "sha256 无效" }
        val apkName = apk.optString("name").trim().ifEmpty { "ClipHistory-v$versionName.apk" }
        require(apkName.matches(Regex("[A-Za-z0-9._-]+"))) { "apk 文件名无效" }

        val notes = latest.optJSONArray("notes")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).trim().takeIf { it.isNotEmpty() }
            }
        } ?: emptyList()
        val urls = apk.optJSONArray("urls")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).trim().takeIf { it.isNotEmpty() }
            }
        } ?: emptyList()
        require(urls.isNotEmpty()) { "缺少下载地址" }

        return UpdateInfo(
            versionCode = versionCode,
            versionName = versionName,
            minSdk = latest.optInt("minSdk", 0),
            publishedAt = latest.optString("publishedAt").trim(),
            notes = notes,
            apkName = apkName,
            size = apk.optLong("size", 0L).coerceAtLeast(0L),
            sha256 = sha256,
            urls = urls,
        )
    }
}
