package com.cliphistory.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.cliphistory.app.ui.ClipViewModel
import com.cliphistory.app.ui.HistoryApp
import com.cliphistory.app.ui.theme.ClipHistoryTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ClipViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ClipHistoryTheme {
                HistoryApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 应用窗口拿到焦点时可以直接读剪贴板：补记打开应用前刚刚复制的内容。
        // 本应用自己写入的剪贴板内容带标记，不会被再次记录。
        if (hasFocus) viewModel.captureCurrentClipboard()
    }
}
