package io.xswl.mssforce

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.xswl.mssforce.ui.MssApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { MssApp() }
    }

    override fun onResume() {
        super.onResume()
        // 用户可能刚在 LSPosed 管理器里手动改过作用域
        Repo.refreshScope()
    }
}
