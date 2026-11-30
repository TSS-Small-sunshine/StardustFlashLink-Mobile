package top.tssplus.stardustflashlink.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // TODO：先读配置开关，只有开启「自动保持在线」才启动服务
        KeepAliveService.start(context)
    }
}
