package com.cliphistory.app.util

import android.content.Context

/** 把复制来源的包名解析成应用名称，结果缓存在内存里。 */
class AppLabels(context: Context) {

    private val appContext = context.applicationContext
    private val cache = HashMap<String, String>()

    fun label(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        if (packageName == appContext.packageName) return null
        return cache.getOrPut(packageName) {
            runCatching {
                val info = appContext.packageManager.getApplicationInfo(packageName, 0)
                appContext.packageManager.getApplicationLabel(info).toString()
            }.getOrNull() ?: packageName
        }
    }
}
