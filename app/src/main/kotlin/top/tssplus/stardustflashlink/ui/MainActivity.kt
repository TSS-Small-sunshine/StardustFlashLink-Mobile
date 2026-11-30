package top.tssplus.stardustflashlink.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import top.tssplus.stardustflashlink.service.KeepAliveService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 进程可能被系统清过、服务不会自己回来：开了常驻且配置齐全就兜底拉起。
        // 部分 OEM 会拒绝后台启动前台服务，失败不该影响界面。
        runCatching { KeepAliveService.ensureRunning(this) }
        setContent {
            StardustTheme {
                AppScaffold()
            }
        }
    }
}
