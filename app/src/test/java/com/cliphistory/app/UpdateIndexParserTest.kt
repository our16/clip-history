package com.cliphistory.app

import com.cliphistory.app.update.UpdateIndexParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateIndexParserTest {

    private val sha = "a".repeat(64)

    @Test
    fun `parses latest version notes and mirror urls`() {
        val json = """
            {
              "schema": 1,
              "latest": {
                "versionCode": 3,
                "versionName": "1.2.0",
                "minSdk": 26,
                "publishedAt": "2026-12-27",
                "notes": ["修复连续点击复制", "新增内置更新检查"],
                "apk": {
                  "name": "ClipHistory-v1.2.0.apk",
                  "size": 6600000,
                  "sha256": "$sha",
                  "urls": [
                    "https://ghfast.top/https://github.com/our16/clip-history/releases/download/v1.2.0/ClipHistory-v1.2.0.apk",
                    "https://github.com/our16/clip-history/releases/download/v1.2.0/ClipHistory-v1.2.0.apk"
                  ]
                }
              }
            }
        """.trimIndent()

        val info = UpdateIndexParser.parse(json)
        assertEquals(3L, info.versionCode)
        assertEquals("1.2.0", info.versionName)
        assertEquals(26, info.minSdk)
        assertEquals("2026-12-27", info.publishedAt)
        assertEquals(listOf("修复连续点击复制", "新增内置更新检查"), info.notes)
        assertEquals("ClipHistory-v1.2.0.apk", info.apkName)
        assertEquals(6_600_000L, info.size)
        assertEquals(sha, info.sha256)
        assertEquals(2, info.urls.size)
        assertEquals(true, info.urls.first().startsWith("https://"))
    }

    @Test
    fun `apk name falls back to version name`() {
        val json = """
            {
              "versionCode": 9,
              "versionName": "2.0.0",
              "apk": { "sha256": "$sha", "urls": ["https://example.com/app.apk"] }
            }
        """.trimIndent()
        val info = UpdateIndexParser.parse(json)
        assertEquals("ClipHistory-v2.0.0.apk", info.apkName)
        assertEquals(9L, info.versionCode)
        assertEquals(0, info.minSdk)
    }

    @Test
    fun `rejects malformed indexes`() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdateIndexParser.parse("""{"latest":{"versionCode":3,"versionName":"1","apk":{"sha256":"$sha","urls":[]}}}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateIndexParser.parse("""{"latest":{"versionCode":3,"versionName":"1","apk":{"sha256":"xyz","urls":["https://a"]}}}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateIndexParser.parse("""{"latest":{"versionCode":0,"versionName":"1","apk":{"sha256":"$sha","urls":["https://a"]}}}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateIndexParser.parse("""{"latest":{"versionCode":3,"versionName":"1"}}""")
        }
    }
}
