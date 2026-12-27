package com.cliphistory.app

import android.app.Application
import com.cliphistory.app.capture.ClipboardGuard
import com.cliphistory.app.data.ClipRepository

class ClipApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ClipboardGuard.init(this)
        ClipRepository.init(this)
    }
}
